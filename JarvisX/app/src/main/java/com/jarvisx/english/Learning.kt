package com.jarvisx.english

import com.jarvisx.core.db.AppDatabase
import com.jarvisx.core.db.LearnEvent
import com.jarvisx.core.db.Mistake
import com.jarvisx.core.db.VocabProgress
import com.jarvisx.core.prefs.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Lenient answer comparison for typed answers: case, punctuation, extra spaces and common contractions are ignored. */
object Answers {
    private val contractions = mapOf(
        "i'm" to "i am", "you're" to "you are", "he's" to "he is", "she's" to "she is", "it's" to "it is", "we're" to "we are", "they're" to "they are",
        "don't" to "do not", "doesn't" to "does not", "didn't" to "did not", "can't" to "cannot", "won't" to "will not", "isn't" to "is not",
        "aren't" to "are not", "wasn't" to "was not", "weren't" to "were not", "i've" to "i have", "i'll" to "i will", "let's" to "let us",
        "what's" to "what is", "that's" to "that is", "there's" to "there is", "couldn't" to "could not", "shouldn't" to "should not", "haven't" to "have not",
    )
    fun normalise(s: String): String {
        var t = s.lowercase().replace('’', '\'').replace(Regex("[^a-z0-9' ]"), " ").replace(Regex("\\s+"), " ").trim()
        contractions.forEach { (k, v) -> t = t.replace(Regex("\\b${Regex.escape(k)}\\b"), v) }
        return t.replace("can not", "cannot")
    }
    fun matches(given: String, accepted: List<String>) = normalise(given).let { g -> g.isNotEmpty() && accepted.any { normalise(it) == g } }
}

/** Word-level comparison of a target sentence with what the speech recogniser heard. This is NOT a pronunciation score. */
object SpeechMatch {
    data class Token(val word: String, val ok: Boolean)
    data class Result(val target: List<Token>, val extra: List<String>, val matched: Int, val total: Int) { val allMatched get() = matched == total }

    fun compare(target: String, heard: String): Result {
        val t = Answers.normalise(target).split(' ').filter { it.isNotEmpty() }
        val h = Answers.normalise(heard).split(' ').filter { it.isNotEmpty() }
        // Longest common subsequence keeps word order.
        val dp = Array(t.size + 1) { IntArray(h.size + 1) }
        for (i in t.indices.reversed()) for (j in h.indices.reversed())
            dp[i][j] = if (t[i] == h[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        val ok = BooleanArray(t.size); val usedH = BooleanArray(h.size)
        var i = 0; var j = 0
        while (i < t.size && j < h.size) when {
            t[i] == h[j] -> { ok[i] = true; usedH[j] = true; i++; j++ }
            dp[i + 1][j] >= dp[i][j + 1] -> i++
            else -> j++
        }
        return Result(t.mapIndexed { k, w -> Token(w, ok[k]) }, h.filterIndexed { k, _ -> !usedH[k] }, ok.count { it }, t.size)
    }
}

/** Leitner spaced repetition: a correct answer moves a word up a box (longer gap), a wrong one sends it back to box 0. */
object Srs {
    val intervals = intArrayOf(0, 1, 3, 7, 16, 35)
    fun review(v: VocabProgress, correct: Boolean, today: Long): VocabProgress {
        val box = if (correct) (v.box + 1).coerceAtMost(intervals.lastIndex) else 0
        return v.copy(box = box, due = today + intervals[box], correct = v.correct + if (correct) 1 else 0, wrong = v.wrong + if (correct) 0 else 1, lastSeen = System.currentTimeMillis())
    }
    fun learned(v: VocabProgress) = v.box >= 2
    fun difficult(v: VocabProgress) = v.wrong >= 2 && v.wrong >= v.correct
}

data class Achievement(val id: String, val title: String, val detail: String, val earned: Boolean, val progress: Float)

data class LearningStats(
    val totalXp: Int, val todayXp: Int, val todayMinutes: Int, val todayActivities: Int, val streak: Int, val bestStreak: Int,
    val lessonsCompleted: Int, val wordsLearned: Int, val wordsDue: Int, val difficultWords: Int,
    val conversationSessions: Int, val totalMinutes: Int,
    val accuracy: Map<String, Float?>, val week: List<Pair<String, Int>>, val month: List<Pair<String, Int>>,
    val activeDays: Set<String>, val weakAreas: List<String>, val achievements: List<Achievement>,
)

object StatsCalc {
    fun xpFor(kind: String, correct: Int, total: Int, completed: Boolean): Int {
        val base = when (kind) { "chat", "roleplay" -> 5; "write" -> 8; "daily" -> 10; else -> 0 }
        return base + correct * 2 + if (completed) 10 else 0
    }

    fun streak(days: Set<String>, today: LocalDate): Int {
        var d = if (today.toString() in days) today else today.minusDays(1)
        var n = 0
        while (d.toString() in days) { n++; d = d.minusDays(1) }
        return n
    }

    fun bestStreak(days: Set<String>): Int {
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in days.map(LocalDate::parse).sorted()) { run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1; best = maxOf(best, run); prev = d }
        return best
    }

    fun compute(events: List<LearnEvent>, vocab: List<VocabProgress>, mistakes: List<Mistake>, today: LocalDate, completedLessonIds: Set<String>): LearningStats {
        val t = today.toString()
        val days = events.map { it.day }.toSet()
        val byDay = events.groupBy { it.day }
        val acc = listOf("lesson", "grammar", "vocab", "listen", "speak", "write").associateWith { k ->
            val l = events.filter { it.kind == k && it.total > 0 }
            if (l.isEmpty()) null else l.sumOf { it.correct }.toFloat() / l.sumOf { it.total }
        }
        val week = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { d -> d.dayOfWeek.name.take(3).lowercase().replaceFirstChar(Char::titlecase) to (byDay[d.toString()]?.sumOf { it.xp } ?: 0) }
        val month = (29 downTo 0).map { today.minusDays(it.toLong()) }.map { d -> d.toString() to (byDay[d.toString()]?.sumOf { it.xp } ?: 0) }
        val learned = vocab.count(Srs::learned)
        val totalXp = events.sumOf { it.xp }
        val st = streak(days, today); val best = bestStreak(days)
        val sessions = events.count { it.kind == "chat" || it.kind == "roleplay" }
        val weak = buildList {
            acc.forEach { (k, v) -> if (v != null && v < 0.7f) add(label(k) + " accuracy ${(v * 100).toInt()}%") }
            mistakes.groupBy { it.category }.entries.sortedByDescending { e -> e.value.sumOf { it.count } }.take(2).forEach { add("Frequent mistakes: ${it.key}") }
            if (vocab.count(Srs::difficult) > 3) add("Difficult words to revise")
        }
        fun ach(id: String, title: String, detail: String, cur: Int, goal: Int) = Achievement(id, title, detail, cur >= goal, (cur.toFloat() / goal).coerceIn(0f, 1f))
        val achievements = listOf(
            ach("first_lesson", "First step", "Complete your first lesson", completedLessonIds.size, 1),
            ach("lessons_10", "Steady learner", "Complete 10 lessons", completedLessonIds.size, 10),
            ach("streak_3", "On fire", "Learn 3 days in a row", best, 3),
            ach("streak_7", "One full week", "Learn 7 days in a row", best, 7),
            ach("streak_30", "Habit master", "Learn 30 days in a row", best, 30),
            ach("words_25", "Word collector", "Learn 25 words", learned, 25),
            ach("words_100", "Vocabulary builder", "Learn 100 words", learned, 100),
            ach("speak_20", "Speaker", "Finish 20 speaking exercises", events.filter { it.kind == "speak" }.sumOf { it.total }, 20),
            ach("chat_10", "Conversationalist", "Have 10 AI conversation sessions", sessions, 10),
            ach("write_5", "Writer", "Finish 5 writing tasks", events.count { it.kind == "write" }, 5),
            ach("xp_500", "500 XP", "Earn 500 XP", totalXp, 500),
            ach("xp_2000", "2000 XP", "Earn 2000 XP", totalXp, 2000),
        )
        return LearningStats(
            totalXp = totalXp, todayXp = byDay[t]?.sumOf { it.xp } ?: 0, todayMinutes = (byDay[t]?.sumOf { it.seconds } ?: 0) / 60,
            todayActivities = byDay[t]?.size ?: 0, streak = st, bestStreak = best,
            lessonsCompleted = completedLessonIds.size, wordsLearned = learned, wordsDue = vocab.count { it.due <= today.toEpochDay() && it.box < Srs.intervals.lastIndex + 1 && (it.correct + it.wrong) > 0 },
            difficultWords = vocab.count(Srs::difficult), conversationSessions = sessions, totalMinutes = events.sumOf { it.seconds } / 60,
            accuracy = acc, week = week, month = month, activeDays = days, weakAreas = weak, achievements = achievements,
        )
    }

    fun label(kind: String) = when (kind) { "lesson" -> "Lessons"; "grammar" -> "Grammar"; "vocab" -> "Vocabulary"; "listen" -> "Listening"; "speak" -> "Speaking"; "write" -> "Writing"; else -> kind }
}

/** Saves learning results and exposes live statistics computed from stored data only. */
@Singleton
class LearningRepo @Inject constructor(private val db: AppDatabase, private val settings: Settings) {
    /** A lesson counts as completed when at least 60 % of its exercises were answered correctly. */
    fun completedLessons(events: List<LearnEvent>) = events.filter { it.kind == "lesson" && it.total > 0 && it.correct * 10 >= it.total * 6 }.map { it.ref }.toSet()

    val stats: Flow<LearningStats> = combine(db.learn().flow(), db.english().vocabFlow(), db.english().mistakes()) { ev, vocab, mistakes ->
        StatsCalc.compute(ev, vocab, mistakes, LocalDate.now(), completedLessons(ev))
    }
    val events: Flow<List<LearnEvent>> = db.learn().flow()

    /** Records a finished activity and returns the XP earned. */
    suspend fun record(kind: String, ref: String, correct: Int, total: Int, seconds: Int, completed: Boolean = true): Int {
        val xp = StatsCalc.xpFor(kind, correct, total, completed)
        settings.set(Settings.LAST_STUDY_DAY, LocalDate.now().toString())
        db.learn().insert(LearnEvent(kind = kind, ref = ref, correct = correct, total = total, xp = xp, seconds = seconds.coerceIn(0, 3 * 3600), day = LocalDate.now().toString()))
        return xp
    }

    suspend fun reviewWord(word: String, correct: Boolean) {
        val today = LocalDate.now().toEpochDay()
        val v = db.english().vocab(word) ?: VocabProgress(word)
        db.english().upsertVocab(Srs.review(v, correct, today))
    }

    suspend fun toggleFavorite(word: String) { val v = db.english().vocab(word) ?: VocabProgress(word); db.english().upsertVocab(v.copy(favorite = !v.favorite)) }

    /** Saves a mistake to the notebook, or increases its repeat count if the same mistake was made before. */
    suspend fun saveMistake(wrong: String, right: String, rule: String, category: String) {
        if (wrong.isBlank() || Answers.normalise(wrong) == Answers.normalise(right)) return
        val old = db.learn().findMistake(wrong.take(300), right.take(300))
        if (old != null) db.english().updateMistake(old.copy(count = old.count + 1, time = System.currentTimeMillis(), reviewed = 0))
        else db.english().addMistake(Mistake(wrong = wrong.take(300), right = right.take(300), rule = rule.take(300), category = category))
    }

    suspend fun clearLearningData() { db.learn().clear(); db.english().clearMistakes(); db.english().clearVocab(); db.english().clearDays() }

    fun weekStart(d: LocalDate = LocalDate.now()) = d.with(DayOfWeek.MONDAY)
}
