package com.jarvisx.vault

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.db.AppDatabase
import com.jarvisx.core.db.VaultItem
import com.jarvisx.core.security.KeystoreCrypto
import com.jarvisx.core.security.hex
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Files imported into the vault are encrypted with AES-256-GCM using a Keystore key. The item id is bound
 * as AAD, so files cannot be swapped between entries. Decryption verifies the GCM tag and the stored SHA-256.
 * The vault protects only files inside it; it does not replace Android's full-device encryption.
 */
@Singleton
class Vault @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val crypto: KeystoreCrypto,
    private val db: AppDatabase,
    private val log: ActivityLog,
) {
    val dir = File(ctx.noBackupFilesDir, "vault").apply { mkdirs() }
    fun fileOf(id: String) = File(dir, "$id.bin")

    fun items() = db.vault().flow()

    suspend fun import(uri: Uri): VaultItem = withContext(Dispatchers.IO) {
        var name = "file"; var size = -1L
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) { name = c.getString(0) ?: name; size = c.getLong(1) } }
        val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
        val id = UUID.randomUUID().toString()
        val md = MessageDigest.getInstance("SHA-256")
        val tmp = File(dir, "$id.tmp")
        try {
            ctx.contentResolver.openInputStream(uri)!!.use { raw -> tmp.outputStream().use { out -> crypto.encryptStream(KeystoreCrypto.VAULT_KEY, DigestInputStream(raw, md), out, id.toByteArray()) } }
            tmp.renameTo(fileOf(id))
        } catch (e: Exception) { tmp.delete(); throw e }
        val item = VaultItem(id, name, mime, if (size >= 0) size else fileOf(id).length(), md.digest().hex())
        db.vault().insert(item)
        log.log("vault", "Imported ${item.name} into the vault")
        item
    }

    /** Streams decrypted bytes to [out]; throws if the data was altered. */
    suspend fun decryptTo(item: VaultItem, out: OutputStream) = withContext(Dispatchers.IO) {
        val md = MessageDigest.getInstance("SHA-256")
        open(item).use { i -> DigestInputStream(i, md).copyTo(out, 64 * 1024) }
        if (md.digest().hex() != item.sha256) throw SecurityException("Integrity check failed for ${item.name}")
    }

    fun open(item: VaultItem): InputStream = crypto.decryptStream(KeystoreCrypto.VAULT_KEY, fileOf(item.id).inputStream().buffered(), item.id.toByteArray())

    suspend fun verify(item: VaultItem): Boolean = try { decryptTo(item, object : OutputStream() { override fun write(b: Int) {}; override fun write(b: ByteArray, off: Int, len: Int) {} }); true } catch (e: Exception) { log.log("vault", "Integrity check failed: ${item.name}", false); false }

    suspend fun export(item: VaultItem, dest: Uri) { ctx.contentResolver.openOutputStream(dest)!!.use { decryptTo(item, it) }; log.log("vault", "Exported ${item.name} from the vault") }

    suspend fun delete(item: VaultItem) = withContext(Dispatchers.IO) { fileOf(item.id).delete(); db.vault().delete(item); log.log("vault", "Deleted ${item.name} from the vault") }

    /** Decrypt into the app cache for preview; caller must delete the file afterwards. */
    suspend fun previewFile(item: VaultItem): File = withContext(Dispatchers.IO) {
        val f = File(ctx.cacheDir, "vault_preview").apply { mkdirs() }.let { File(it, item.id) }
        f.outputStream().use { decryptTo(item, it) }; f
    }

    fun clearPreviews() { File(ctx.cacheDir, "vault_preview").deleteRecursively() }
}
