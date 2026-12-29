package com.jarvisx.ai

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Settings
import com.jarvisx.core.security.hex
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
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

data class InstalledModel(val file: File, val sizeMb: Long, val sha256: String?)
data class DownloadState(
    val id: String, val done: Long, val total: Long, val error: String? = null, val finished: Boolean = false,
    val speed: Long = 0, val active: Boolean = false, val stopping: Boolean = false,
)

object DownloadText {
    /** "2.5 MB/s · 3 min left"; empty until a speed has been measured. */
    fun rate(done: Long, total: Long, speed: Long): String {
        if (speed <= 0 || total <= done) return ""
        val secs = (total - done) / speed
        val left = when { secs >= 3600 -> "${secs / 3600} h ${secs % 3600 / 60} min"; secs >= 60 -> "${secs / 60} min"; else -> "$secs s" }
        return "%.1f MB/s · %s left".format(java.util.Locale.US, speed / 1_048_576.0, left)
    }
}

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
    /** One entry per model, so parallel downloads never overwrite each other's progress. */
    private val _downloads = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadState>> = _downloads
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    // Owned by this singleton so a download keeps running when the user leaves the Models screen.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun put(s: DownloadState) = _downloads.update { it + (s.id to s) }

    /** Starts (or resumes) a download. Does nothing if this model is already downloading. */
    @Synchronized fun start(spec: ModelSpec) {
        if (jobs[spec.id]?.isCompleted == false) return
        put(DownloadState(spec.id, partialBytes(spec), 0, active = true))
        jobs[spec.id] = scope.launch { downloadModel(spec) }
    }

    /** Stops the download but keeps the partial file so it can be resumed. */
    fun pause(id: String) {
        val job = jobs[id] ?: return
        if (job.isCompleted) return
        _downloads.update { m -> m[id]?.let { m + (id to it.copy(stopping = true)) } ?: m }
        job.invokeOnCompletion { _downloads.update { it - id } }
        job.cancel()
    }

    fun partialBytes(spec: ModelSpec): Long = File(dir, spec.id + ".gguf.part").length()
    fun discard(spec: ModelSpec) { if (jobs[spec.id]?.isCompleted != false) { File(dir, spec.id + ".gguf.part").delete(); _downloads.update { it - spec.id } } }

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
    private suspend fun downloadModel(spec: ModelSpec): Result<File> = withContext(Dispatchers.IO) {
        val part = File(dir, spec.id + ".gguf.part")
        try {
            val total = remoteSize(spec)
            // Space still owed to other running downloads is not really free.
            val others = _downloads.value.values.filter { it.active && it.id != spec.id }.sumOf { (it.total - it.done).coerceAtLeast(0) }
            val need = (total - part.length().coerceAtMost(total) + others) / 1_048_576 + 300
            if (freeStorageMb() < need) error("Need about ${need} MB free, only ${freeStorageMb()} MB available")
            val from = if (part.exists() && part.length() < total) part.length() else { part.delete(); 0L }
            val c = open(spec.url, from = from)
            val append = from > 0 && c.responseCode == 206
            var done = if (append) from else 0L
            log.log("ai", "Downloading ${spec.name} (${total / 1_048_576} MB)")
            c.inputStream.use { inp ->
                java.io.FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var mark = System.currentTimeMillis(); var markBytes = done; var speed = 0L
                    put(DownloadState(spec.id, done, total, active = true))
                    while (true) {
                        coroutineContext.ensureActive()
                        val k = inp.read(buf); if (k < 0) break
                        out.write(buf, 0, k); done += k
                        val now = System.currentTimeMillis()
                        if (now - mark >= 700) {
                            val inst = (done - markBytes) * 1000 / (now - mark)
                            speed = if (speed == 0L) inst else (speed * 2 + inst) / 3
                            mark = now; markBytes = done
                            coroutineContext.ensureActive()
                            put(DownloadState(spec.id, done, total, speed = speed, active = true))
                        }
                    }
                }
            }
            if (part.length() != total) error("Download incomplete (${part.length()} of $total bytes); tap again to resume")
            val f = fileFor(spec)
            val r = finalize(part.inputStream(), part, f)
            val failed = r.exceptionOrNull()?.message
            put(DownloadState(spec.id, total, total, error = failed, finished = failed == null))
            r
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            put(DownloadState(spec.id, 0, 0, e.message ?: "Download failed"))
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

    fun delete(m: InstalledModel) { m.file.delete(); File(m.file.path + ".sha256").delete(); _downloads.update { it - m.file.name.removeSuffix(".gguf") }; log.log("ai", "Model deleted: ${m.file.name}") }
    fun clearPartials() = dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
}
