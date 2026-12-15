package com.jarvisx.ai

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Settings
import com.jarvisx.core.security.hex
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.isActive

data class InstalledModel(val file: File, val sizeMb: Long, val sha256: String?)
data class DownloadState(val id: String, val done: Long, val total: Long, val error: String? = null, val finished: Boolean = false)

object Gguf {
    /** Checks the GGUF magic and version so random or HTML files are never handed to the native loader. */
    fun looksValid(head: ByteArray): Boolean =
        head.size >= 8 && head[0] == 'G'.code.toByte() && head[1] == 'G'.code.toByte() && head[2] == 'U'.code.toByte() && head[3] == 'F'.code.toByte() &&
            (head[4].toInt() and 0xff) in 2..3 && head[5].toInt() == 0 && head[6].toInt() == 0 && head[7].toInt() == 0
}

@Singleton
class ModelManager @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val settings: Settings,
    private val log: ActivityLog,
) {
    val dir = File(ctx.filesDir, "models").apply { mkdirs() }
    private val _download = MutableStateFlow<DownloadState?>(null)
    val download: StateFlow<DownloadState?> = _download

    fun totalRamMb(): Long = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem / 1_048_576
    fun availRamMb(): Long = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.availMem / 1_048_576
    fun freeStorageMb(): Long = StatFs(ctx.filesDir.path).availableBytes / 1_048_576
    fun recommended(): ModelSpec = ModelCatalog.models.filter { it.minRamMb <= totalRamMb() }.maxByOrNull { it.minRamMb } ?: ModelCatalog.models.first()

    fun installed(): List<InstalledModel> = dir.listFiles { f -> f.name.endsWith(".gguf") }?.map {
        InstalledModel(it, it.length() / 1_048_576, File(it.path + ".sha256").takeIf { s -> s.exists() }?.readText())
    }?.sortedBy { it.file.name } ?: emptyList()

    fun fileFor(spec: ModelSpec) = File(dir, spec.id + ".gguf")

    /** HEAD request so the user sees the real size before confirming the download. */
    suspend fun remoteSize(spec: ModelSpec): Long = withContext(Dispatchers.IO) {
        val c = open(spec.url, "HEAD")
        try { c.contentLengthLong } finally { c.disconnect() }
    }

    private fun open(url: String, method: String = "GET", from: Long = 0): HttpURLConnection {
        var u = URL(url)
        repeat(6) {
            require(u.protocol == "https") { "Only HTTPS downloads are allowed" }
            require(u.host in ModelCatalog.allowedHosts || u.host.endsWith(".huggingface.co") || u.host.endsWith(".hf.co")) { "Blocked host ${u.host}" }
            val c = u.openConnection() as HttpURLConnection
            c.requestMethod = method
            c.instanceFollowRedirects = false
            c.connectTimeout = 20000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "JarvisX")
            if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
            val code = c.responseCode
            if (code in 300..399) { u = URL(u, c.getHeaderField("Location")); c.disconnect(); return@repeat }
            if (code !in 200..299) { c.disconnect(); error("Server answered HTTP $code") }
            return c
        }
        error("Too many redirects")
    }

    /** Resumable download into models/, then GGUF check and SHA-256. */
    suspend fun downloadModel(spec: ModelSpec): Result<File> = withContext(Dispatchers.IO) {
        val part = File(dir, spec.id + ".gguf.part")
        try {
            val total = remoteSize(spec)
            val need = total / 1_048_576 + 300
            if (freeStorageMb() < need) error("Need about ${need} MB free, only ${freeStorageMb()} MB available")
            val from = if (part.exists() && part.length() < total) part.length() else { part.delete(); 0L }
            val c = open(spec.url, from = from)
            val append = from > 0 && c.responseCode == 206
            var done = if (append) from else 0L
            log.log("ai", "Downloading ${spec.name} (${total / 1_048_576} MB)")
            c.inputStream.use { inp ->
                java.io.FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        if (!coroutineContext.isActive) error("Cancelled")
                        val k = inp.read(buf); if (k < 0) break
                        out.write(buf, 0, k); done += k
                        _download.value = DownloadState(spec.id, done, total)
                    }
                }
            }
            if (part.length() != total) error("Download incomplete (${part.length()} of $total bytes); tap again to resume")
            val f = fileFor(spec)
            val r = finalize(part.inputStream(), part, f)
            _download.value = DownloadState(spec.id, total, total, finished = true)
            r
        } catch (e: Exception) {
            _download.value = DownloadState(spec.id, 0, 0, e.message ?: "Download failed")
            log.log("ai", "Model download failed: ${e.message}", ok = false)
            Result.failure(e)
        }
    }

    private fun finalize(input: InputStream, src: File, dst: File): Result<File> {
        val head = ByteArray(8)
        input.use { it.read(head) }
        if (!Gguf.looksValid(head)) { src.delete(); return Result.failure(IllegalArgumentException("Not a GGUF model file")) }
        val sha = sha256(src)
        if (!src.renameTo(dst)) return Result.failure(IllegalStateException("Could not save model"))
        File(dst.path + ".sha256").writeText(sha)
        log.log("ai", "Model installed: ${dst.name} sha256=${sha.take(16)}…")
        return Result.success(dst)
    }

    /** Import a GGUF the user already has (e.g. copied from a PC). */
    suspend fun importModel(uri: Uri, name: String): Result<File> = withContext(Dispatchers.IO) {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").let { if (it.endsWith(".gguf")) it else "$it.gguf" }
        val part = File(dir, "$safe.part")
        try {
            ctx.contentResolver.openInputStream(uri)!!.use { i -> part.outputStream().use { i.copyTo(it, 256 * 1024) } }
            finalize(part.inputStream(), part, File(dir, safe))
        } catch (e: Exception) { part.delete(); Result.failure(e) }
    }

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 20); while (true) { val k = i.read(b); if (k < 0) break; md.update(b, 0, k) } }
        return md.digest().hex()
    }

    fun verify(m: InstalledModel): Boolean = m.sha256 != null && sha256(m.file) == m.sha256

    fun delete(m: InstalledModel) { m.file.delete(); File(m.file.path + ".sha256").delete(); log.log("ai", "Model deleted: ${m.file.name}") }
    fun clearPartials() = dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
}
