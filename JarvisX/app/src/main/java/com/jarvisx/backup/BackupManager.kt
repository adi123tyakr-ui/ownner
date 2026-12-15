package com.jarvisx.backup

import android.content.Context
import android.net.Uri
import com.jarvisx.core.db.*
import com.jarvisx.core.security.PasswordCrypto
import com.jarvisx.vault.Vault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

enum class BackupPart(val title: String) { CHATS("AI conversations"), MEMORY("AI memory"), ENGLISH("English progress & mistakes"), ACTIVITY("Activity log"), VAULT("Vault files (decrypted inside the encrypted backup)") }

@Serializable
data class BackupPayload(
    val format: Int = 1,
    val appVersion: String,
    val created: Long,
    val parts: List<String>,
    val chats: List<ChatMessage> = emptyList(),
    val memories: List<Memory> = emptyList(),
    val mistakes: List<Mistake> = emptyList(),
    val learnEvents: List<com.jarvisx.core.db.LearnEvent> = emptyList(),
    val vocab: List<VocabProgress> = emptyList(),
    val days: List<PracticeDay> = emptyList(),
    val vault: List<VaultItem> = emptyList(),
    val vaultData: Map<String, String> = emptyMap(), // id -> base64
)

data class BackupInfo(val created: Long, val appVersion: String, val parts: List<String>, val counts: String)

/**
 * Backups are written only to a file the user picks (never uploaded). Contents are JSON encrypted with
 * AES-256-GCM using a key derived from the backup password (PBKDF2, 210k rounds), so they can be restored on
 * a new phone. Wrong password or any modification is detected by the GCM tag.
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val db: AppDatabase,
    private val vault: Vault,
    private val log: ActivityLog,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun create(dest: Uri, password: CharArray, parts: Set<BackupPart>, appVersion: String) = withContext(Dispatchers.IO) {
        require(password.size >= 8) { "Backup password must be at least 8 characters" }
        val vaultItems = if (BackupPart.VAULT in parts) db.vault().all() else emptyList()
        val payload = BackupPayload(
            appVersion = appVersion, created = System.currentTimeMillis(), parts = parts.map { it.name },
            chats = if (BackupPart.CHATS in parts) db.chat().all() else emptyList(),
            memories = if (BackupPart.MEMORY in parts) db.memory().all() else emptyList(),
            mistakes = if (BackupPart.ENGLISH in parts) db.english().allMistakes() else emptyList(),
            vocab = if (BackupPart.ENGLISH in parts) db.english().allVocab() else emptyList(),
            learnEvents = if (BackupPart.ENGLISH in parts) db.learn().all() else emptyList(),
            days = if (BackupPart.ENGLISH in parts) db.english().allDays() else emptyList(),
            vault = vaultItems,
            vaultData = vaultItems.associate { v -> v.id to ByteArrayOutputStream().also { vault.decryptTo(v, it) }.toByteArray().let { Base64.getEncoder().encodeToString(it) } },
        )
        val blob = PasswordCrypto.encrypt(json.encodeToString(BackupPayload.serializer(), payload).toByteArray(), password)
        ctx.contentResolver.openOutputStream(dest, "wt")!!.use { it.write(blob) }
        // Read back and verify before reporting success.
        val check = ctx.contentResolver.openInputStream(dest)!!.use { it.readBytes() }
        PasswordCrypto.decrypt(check, password)
        password.fill('\u0000')
        log.log("backup", "Encrypted backup created (${parts.joinToString { it.title }})")
    }

    suspend fun inspect(src: Uri, password: CharArray): Pair<BackupPayload, BackupInfo> = withContext(Dispatchers.IO) {
        val blob = ctx.contentResolver.openInputStream(src)!!.use { it.readBytes() }
        val p = try { json.decodeFromString(BackupPayload.serializer(), String(PasswordCrypto.decrypt(blob, password))) }
        catch (e: PasswordCrypto.WrongPasswordOrCorrupt) { throw e }
        catch (e: Exception) { throw IllegalStateException("Backup content is not valid") }
        if (p.format > 1) throw IllegalStateException("This backup was made by a newer version of Jarvis X")
        val ok = p.vault.all { v -> p.vaultData[v.id]?.let { PasswordCrypto.sha256(Base64.getDecoder().decode(it)) == v.sha256 } == true }
        if (!ok) throw IllegalStateException("Vault data in the backup failed its integrity check")
        p to BackupInfo(p.created, p.appVersion, p.parts, "${p.chats.size} messages, ${p.memories.size} memories, ${p.mistakes.size} mistakes, ${p.vault.size} vault files")
    }

    /** Replaces the included categories with the backup's contents. */
    suspend fun restore(p: BackupPayload) = withContext(Dispatchers.IO) {
        val parts = p.parts.mapNotNull { runCatching { BackupPart.valueOf(it) }.getOrNull() }.toSet()
        if (BackupPart.CHATS in parts) { db.chat().clearAll(); db.chat().insertAll(p.chats.map { it.copy(id = 0) }) }
        if (BackupPart.MEMORY in parts) { db.memory().clear(); db.memory().insertAll(p.memories.map { it.copy(id = 0) }) }
        if (BackupPart.ENGLISH in parts) { db.english().clearMistakes(); db.english().clearVocab(); db.english().clearDays(); db.english().insertMistakes(p.mistakes.map { it.copy(id = 0) }); db.english().insertVocab(p.vocab); db.english().insertDays(p.days); db.learn().clear(); db.learn().insertAll(p.learnEvents.map { it.copy(id = 0) }) }
        if (BackupPart.VAULT in parts) for (v in p.vault) {
            val bytes = Base64.getDecoder().decode(p.vaultData.getValue(v.id))
            vault.fileOf(v.id).outputStream().use { out -> com.jarvisx.core.security.KeystoreCrypto().encryptStream(com.jarvisx.core.security.KeystoreCrypto.VAULT_KEY, bytes.inputStream(), out, v.id.toByteArray()) }
            db.vault().insert(v)
        }
        log.log("backup", "Backup restored (${parts.joinToString { it.title }})")
    }
}
