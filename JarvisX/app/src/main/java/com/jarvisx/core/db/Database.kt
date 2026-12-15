package com.jarvisx.core.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable @Entity(tableName = "messages", indices = [Index("conversation")])
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversation: String, // "assistant" or "english:<mode>"
    val role: String,         // user | assistant | system
    val text: String,
    val time: Long = System.currentTimeMillis(),
)

@Serializable @Entity(tableName = "memories")
data class Memory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,   // note | preference | summary | instruction | sentence
    val text: String,
    val time: Long = System.currentTimeMillis(),
)

@Serializable @Entity(tableName = "mistakes")
data class Mistake(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wrong: String,
    val right: String,
    val rule: String,
    val category: String,
    val time: Long = System.currentTimeMillis(),
    val reviewed: Int = 0,
)

@Serializable @Entity(tableName = "vocab")
data class VocabProgress(
    @PrimaryKey val word: String,
    val correct: Int = 0,
    val wrong: Int = 0,
    val lastSeen: Long = 0,
)

@Serializable @Entity(tableName = "activity")
data class ActivityEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // tool | security | server | english | backup | vault | files
    val text: String,
    val ok: Boolean = true,
    val time: Long = System.currentTimeMillis(),
)

@Serializable @Entity(tableName = "vault")
data class VaultItem(
    @PrimaryKey val id: String,
    val name: String,
    val mime: String,
    val size: Long,
    val sha256: String,
    val added: Long = System.currentTimeMillis(),
)

@Serializable @Entity(tableName = "practice")
data class PracticeDay(
    @PrimaryKey val day: String, // yyyy-MM-dd
    val sentences: Int = 0,
    val corrections: Int = 0,
    val quizCorrect: Int = 0,
    val quizTotal: Int = 0,
    val minutes: Int = 0,
)

@Dao interface ChatDao {
    @Query("SELECT * FROM messages WHERE conversation = :c ORDER BY id") fun flow(c: String): Flow<List<ChatMessage>>
    @Query("SELECT * FROM messages WHERE conversation = :c ORDER BY id DESC LIMIT :n") suspend fun last(c: String, n: Int): List<ChatMessage>
    @Insert suspend fun insert(m: ChatMessage): Long
    @Query("DELETE FROM messages WHERE conversation = :c") suspend fun clear(c: String)
    @Query("DELETE FROM messages WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT conversation, COUNT(*) AS n, MAX(time) AS last FROM messages GROUP BY conversation ORDER BY last DESC") fun conversations(): Flow<List<ConversationInfo>>
    @Query("SELECT * FROM messages") suspend fun all(): List<ChatMessage>
    @Query("DELETE FROM messages") suspend fun clearAll()
    @Insert suspend fun insertAll(l: List<ChatMessage>)
}
data class ConversationInfo(val conversation: String, val n: Int, val last: Long)

@Dao interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY time DESC") fun flow(): Flow<List<Memory>>
    @Query("SELECT * FROM memories ORDER BY time DESC LIMIT :n") suspend fun recent(n: Int): List<Memory>
    @Upsert suspend fun upsert(m: Memory)
    @Delete suspend fun delete(m: Memory)
    @Query("DELETE FROM memories") suspend fun clear()
    @Query("SELECT * FROM memories") suspend fun all(): List<Memory>
    @Query("SELECT * FROM memories WHERE kind = :kind ORDER BY time") suspend fun byKind(kind: String): List<Memory>
    @Query("SELECT * FROM memories WHERE kind = :kind ORDER BY time") fun flowByKind(kind: String): Flow<List<Memory>>
    @Query("DELETE FROM memories WHERE kind = :kind") suspend fun clearKind(kind: String)
    @Insert suspend fun insertAll(l: List<Memory>)
}

@Dao interface EnglishDao {
    @Query("SELECT * FROM mistakes ORDER BY time DESC") fun mistakes(): Flow<List<Mistake>>
    @Query("SELECT * FROM mistakes ORDER BY reviewed, time DESC LIMIT :n") suspend fun forRevision(n: Int): List<Mistake>
    @Insert suspend fun addMistake(m: Mistake)
    @Update suspend fun updateMistake(m: Mistake)
    @Delete suspend fun deleteMistake(m: Mistake)
    @Query("SELECT * FROM vocab WHERE word = :w") suspend fun vocab(w: String): VocabProgress?
    @Upsert suspend fun upsertVocab(v: VocabProgress)
    @Query("SELECT * FROM vocab") fun vocabFlow(): Flow<List<VocabProgress>>
    @Query("SELECT * FROM practice WHERE day = :d") suspend fun day(d: String): PracticeDay?
    @Upsert suspend fun upsertDay(p: PracticeDay)
    @Query("SELECT * FROM practice ORDER BY day DESC LIMIT 30") fun days(): Flow<List<PracticeDay>>
    @Query("SELECT * FROM mistakes") suspend fun allMistakes(): List<Mistake>
    @Query("SELECT * FROM vocab") suspend fun allVocab(): List<VocabProgress>
    @Query("SELECT * FROM practice") suspend fun allDays(): List<PracticeDay>
    @Query("DELETE FROM mistakes") suspend fun clearMistakes()
    @Query("DELETE FROM vocab") suspend fun clearVocab()
    @Query("DELETE FROM practice") suspend fun clearDays()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMistakes(l: List<Mistake>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertVocab(l: List<VocabProgress>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDays(l: List<PracticeDay>)
}

@Dao interface ActivityDao {
    @Query("SELECT * FROM activity ORDER BY id DESC LIMIT 500") fun flow(): Flow<List<ActivityEntry>>
    @Query("SELECT * FROM activity WHERE category = :c ORDER BY id DESC LIMIT 300") fun byCategory(c: String): Flow<List<ActivityEntry>>
    @Insert suspend fun insert(e: ActivityEntry)
    @Query("DELETE FROM activity WHERE category = :c") suspend fun clear(c: String)
    @Query("DELETE FROM activity") suspend fun clearAll()
    @Query("DELETE FROM activity WHERE id NOT IN (SELECT id FROM activity ORDER BY id DESC LIMIT 5000)") suspend fun trim()
}

@Dao interface VaultDao {
    @Query("SELECT * FROM vault ORDER BY added DESC") fun flow(): Flow<List<VaultItem>>
    @Query("SELECT * FROM vault") suspend fun all(): List<VaultItem>
    @Query("SELECT * FROM vault WHERE id = :id") suspend fun get(id: String): VaultItem?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(v: VaultItem)
    @Delete suspend fun delete(v: VaultItem)
}

@Database(
    entities = [ChatMessage::class, Memory::class, Mistake::class, VocabProgress::class, ActivityEntry::class, VaultItem::class, PracticeDay::class],
    version = 1, exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chat(): ChatDao
    abstract fun memory(): MemoryDao
    abstract fun english(): EnglishDao
    abstract fun activity(): ActivityDao
    abstract fun vault(): VaultDao
}
