package com.jarvisx.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

enum class FileCap { READ, CREATE, MODIFY, RENAME, MOVE, DELETE, EXPORT, SHARE }

data class GrantedFolder(val uri: Uri, val name: String, val caps: Set<FileCap>)
data class Entry(val uri: Uri, val name: String, val isDir: Boolean, val size: Long, val modified: Long, val mime: String?)

class FileDenied(msg: String) : SecurityException(msg)

/**
 * Folder access through the Storage Access Framework only (no all-files permission). Each folder the user
 * picks has its own capability set; every operation is checked against it here.
 */
@Singleton
class FileAccess @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val settings: Settings,
    private val log: ActivityLog,
) {
    val folders: Flow<List<GrantedFolder>> = settings.flow(Settings.FOLDERS, emptySet()).map { set -> set.mapNotNull(::decode).sortedBy { it.name } }

    private fun decode(s: String): GrantedFolder? {
        val p = s.split("|"); if (p.size != 3) return null
        return GrantedFolder(Uri.parse(p[0]), p[1], p[2].split(",").filter { it.isNotEmpty() }.mapNotNull { runCatching { FileCap.valueOf(it) }.getOrNull() }.toSet())
    }
    private fun encode(f: GrantedFolder) = "${f.uri}|${f.name.replace("|", "_")}|${f.caps.joinToString(",")}"

    suspend fun addFolder(uri: Uri) {
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val name = DocumentFile.fromTreeUri(ctx, uri)?.name ?: "Folder"
        val cur = settings.get(Settings.FOLDERS, emptySet()).filterNot { it.startsWith("$uri|") }.toSet()
        settings.set(Settings.FOLDERS, cur + encode(GrantedFolder(uri, name, setOf(FileCap.READ))))
        log.log("files", "Folder access granted: $name (read only)")
    }

    suspend fun setCaps(f: GrantedFolder, caps: Set<FileCap>) {
        val cur = settings.get(Settings.FOLDERS, emptySet()).filterNot { it.startsWith("${f.uri}|") }.toSet()
        settings.set(Settings.FOLDERS, cur + encode(f.copy(caps = caps + FileCap.READ)))
        log.log("files", "Permissions for ${f.name}: ${(caps + FileCap.READ).joinToString()}")
    }

    suspend fun removeFolder(f: GrantedFolder) {
        runCatching { ctx.contentResolver.releasePersistableUriPermission(f.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        settings.set(Settings.FOLDERS, settings.get(Settings.FOLDERS, emptySet()).filterNot { it.startsWith("${f.uri}|") }.toSet())
        log.log("files", "Folder access removed: ${f.name}")
    }

    private suspend fun require(root: GrantedFolder, cap: FileCap) {
        if (!settings.isCapEnabled(Capability.FILES)) throw FileDenied("File access is off in the Access Control Center")
        val live = settings.get(Settings.FOLDERS, emptySet()).mapNotNull(::decode).firstOrNull { it.uri == root.uri } ?: throw FileDenied("Folder access was removed")
        if (cap !in live.caps) throw FileDenied("\"${cap.name.lowercase()}\" is not allowed for ${live.name}")
        // The permission must still be held by Android too.
        if (ctx.contentResolver.persistedUriPermissions.none { it.uri == root.uri }) throw FileDenied("Android no longer grants access to ${live.name}. Pick it again.")
    }

    private fun doc(uri: Uri): DocumentFile = DocumentFile.fromSingleUri(ctx, uri) ?: throw FileDenied("Not accessible")

    /** A child uri is accepted only if it lies inside the granted tree. */
    private fun dir(root: GrantedFolder, uri: Uri): DocumentFile {
        if (uri.authority != root.uri.authority || DocumentsContract.getTreeDocumentId(uri) != DocumentsContract.getTreeDocumentId(root.uri)) throw FileDenied("Outside the granted folder")
        return DocumentFile.fromTreeUri(ctx, uri) ?: throw FileDenied("Not accessible")
    }

    private fun toEntry(d: DocumentFile) = Entry(d.uri, d.name ?: "?", d.isDirectory, d.length(), d.lastModified(), d.type)

    suspend fun list(root: GrantedFolder, folder: Uri): List<Entry> = withContext(Dispatchers.IO) {
        require(root, FileCap.READ)
        dir(root, folder).listFiles().map(::toEntry).sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }

    suspend fun search(root: GrantedFolder, query: String, limit: Int = 200): List<Entry> = withContext(Dispatchers.IO) {
        require(root, FileCap.READ)
        val out = mutableListOf<Entry>(); val q = query.lowercase()
        val stack = ArrayDeque<DocumentFile>().apply { add(DocumentFile.fromTreeUri(ctx, root.uri)!!) }
        var visited = 0
        while (stack.isNotEmpty() && out.size < limit && visited < 5000) {
            for (f in stack.removeAt(stack.lastIndex).listFiles()) {
                visited++
                if ((f.name ?: "").lowercase().contains(q)) out += toEntry(f)
                if (f.isDirectory) stack.add(f)
            }
        }
        out
    }

    data class Analysis(val totalBytes: Long, val files: Int, val byType: Map<String, Long>, val large: List<Entry>, val duplicates: List<List<Entry>>)

    suspend fun analyse(root: GrantedFolder): Analysis = withContext(Dispatchers.IO) {
        require(root, FileCap.READ)
        val all = mutableListOf<Entry>()
        val stack = ArrayDeque<DocumentFile>().apply { add(DocumentFile.fromTreeUri(ctx, root.uri)!!) }
        while (stack.isNotEmpty() && all.size < 20000) for (f in stack.removeAt(stack.lastIndex).listFiles()) if (f.isDirectory) stack.add(f) else all += toEntry(f)
        val byType = all.groupBy { (it.name.substringAfterLast('.', "other")).lowercase().take(6) }.mapValues { e -> e.value.sumOf { it.size } }.entries.sortedByDescending { it.value }.take(10).associate { it.key to it.value }
        // Duplicates: same size and same name stem first, confirmed by hashing the first 64 KB + size.
        val dups = all.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }.flatMap { g ->
            g.groupBy { e -> runCatching { ctx.contentResolver.openInputStream(e.uri)?.use { s -> val b = ByteArray(65536); val n = s.read(b); com.jarvisx.core.security.PasswordCrypto.sha256(b.copyOf(maxOf(n, 0))) } }.getOrNull() }
                .filterKeys { it != null }.values.filter { it.size > 1 }
        }
        Analysis(all.sumOf { it.size }, all.size, byType, all.sortedByDescending { it.size }.take(20), dups.take(50))
    }

    suspend fun mkdir(root: GrantedFolder, parent: Uri, name: String) = withContext(Dispatchers.IO) {
        require(root, FileCap.CREATE); checkName(name)
        dir(root, parent).createDirectory(name) ?: error("Could not create folder"); log.log("files", "Created folder $name in ${root.name}")
    }

    suspend fun createText(root: GrantedFolder, parent: Uri, name: String, text: String) = withContext(Dispatchers.IO) {
        require(root, FileCap.CREATE); checkName(name)
        val f = dir(root, parent).createFile("text/plain", name) ?: error("Could not create file")
        ctx.contentResolver.openOutputStream(f.uri)!!.use { it.write(text.toByteArray()) }; log.log("files", "Created file $name in ${root.name}")
    }

    suspend fun rename(root: GrantedFolder, e: Entry, newName: String) = withContext(Dispatchers.IO) {
        require(root, FileCap.RENAME); inside(root, e.uri); checkName(newName)
        if (!doc(e.uri).renameTo(newName)) error("Rename failed"); log.log("files", "Renamed ${e.name} → $newName")
    }

    suspend fun delete(root: GrantedFolder, e: Entry) = withContext(Dispatchers.IO) {
        require(root, FileCap.DELETE); inside(root, e.uri)
        if (!doc(e.uri).delete()) error("Delete failed"); log.log("files", "Deleted ${e.name} from ${root.name}")
    }

    suspend fun copyTo(root: GrantedFolder, e: Entry, dest: GrantedFolder, move: Boolean) = withContext(Dispatchers.IO) {
        require(root, if (move) FileCap.MOVE else FileCap.READ); require(dest, FileCap.CREATE)
        if (e.isDir) error("Copying folders is not supported yet")
        val out = DocumentFile.fromTreeUri(ctx, dest.uri)!!.createFile(e.mime ?: "application/octet-stream", e.name) ?: error("Could not create copy")
        ctx.contentResolver.openInputStream(e.uri)!!.use { i -> ctx.contentResolver.openOutputStream(out.uri)!!.use { i.copyTo(it) } }
        if (move) doc(e.uri).delete()
        log.log("files", "${if (move) "Moved" else "Copied"} ${e.name} from ${root.name} to ${dest.name}")
    }

    private fun inside(root: GrantedFolder, uri: Uri) {
        if (uri.authority != root.uri.authority || DocumentsContract.getTreeDocumentId(uri) != DocumentsContract.getTreeDocumentId(root.uri)) throw FileDenied("Outside the granted folder")
    }

    fun contentResolver(): android.content.ContentResolver = ctx.contentResolver

    suspend fun checkExport(root: GrantedFolder) = require(root, FileCap.EXPORT)
    suspend fun checkShare(root: GrantedFolder) = require(root, FileCap.SHARE)
    suspend fun open(root: GrantedFolder, e: Entry) = withContext(Dispatchers.IO) { require(root, FileCap.READ); ctx.contentResolver.openInputStream(e.uri) }

    private fun checkName(n: String) { require(n.isNotBlank() && n.length <= 120 && n.none { it in "/\\:*?\"<>|\u0000" } && n != "." && n != "..") { "Invalid name" } }
}
