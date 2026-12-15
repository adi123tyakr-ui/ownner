package com.jarvisx.english

import com.jarvisx.ai.LlmState
import com.jarvisx.ai.TextGenerator
import com.jarvisx.ai.Turn
import com.jarvisx.core.db.AppDatabase
import com.jarvisx.core.db.ChatMessage
import com.jarvisx.core.db.Mistake
import com.jarvisx.core.db.PracticeDay
import com.jarvisx.core.prefs.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

sealed interface TutorEvent {
    data class Correction(val result: GrammarResult) : TutorEvent
    data class AskRepeat(val heard: String) : TutorEvent
    data class Token(val text: String) : TutorEvent
    data class Reply(val text: String) : TutorEvent
    data class NoModel(val fallback: String) : TutorEvent
    data class Failed(val message: String) : TutorEvent
}

@Singleton
class EnglishTutor @Inject constructor(
    private val llm: com.jarvisx.ai.LlmEngine,
    private val db: AppDatabase,
    private val settings: Settings,
    private val learning: LearningRepo,
) {
    /** Testable core with an injectable generator. */
    internal var generator: TextGenerator = llm

    suspend fun level() = settings.get(Settings.ENGLISH_LEVEL, "Beginner")

    fun systemPrompt(mode: ConversationMode, level: String, hindi: Boolean = false) = """
        You are Jarvis, a friendly, patient English teacher and speaking partner for an Indian learner at $level level.
        Situation: ${mode.scenario}. Stay in this role.
        Rules: reply in natural English suited to the level (very short, simple sentences for Beginner and Elementary;
        richer vocabulary for Intermediate and Advanced). Keep replies to 1-3 sentences, then ask ONE follow-up question
        that fits the level. Do not repeat earlier questions. Be warm and encouraging, never embarrassing.
        Do not correct grammar in your reply; corrections are shown separately by the app.
        ${if (hindi) "If the learner seems confused or asks, add one short explanation in simple Hinglish." else "Answer in English only unless the learner asks for Hindi."}
        Never ask for passwords, OTPs or personal identity numbers.
    """.trimIndent()

    private fun today() = LocalDate.now().toString()

    private suspend fun recordDay(sentences: Int = 0, corrections: Int = 0, quizCorrect: Int = 0, quizTotal: Int = 0) {
        val d = db.english().day(today()) ?: PracticeDay(today())
        db.english().upsertDay(d.copy(sentences = d.sentences + sentences, corrections = d.corrections + corrections, quizCorrect = d.quizCorrect + quizCorrect, quizTotal = d.quizTotal + quizTotal))
    }

    suspend fun recordQuiz(correct: Boolean) = recordDay(quizCorrect = if (correct) 1 else 0, quizTotal = 1)

    /**
     * One learner turn. [confidence] is the speech recogniser's confidence (null for typed text).
     * Speech-recognition mistakes are not graded: low-confidence speech asks the learner to repeat, and
     * punctuation/capitalisation are ignored for spoken input.
     */
    fun turn(mode: ConversationMode, userText: String, confidence: Float?): Flow<TutorEvent> = flow {
        val conv = "english:${mode.id}"
        if (confidence != null && confidence in 0f..0.55f) { emit(TutorEvent.AskRepeat(userText)); return@flow }
        val spoken = confidence != null
        val raw = GrammarChecker.check(userText)
        val issues = if (spoken) raw.issues.filter { it.category != "Punctuation" && it.category != "Capitalisation" } else raw.issues
        val result = raw.copy(issues = issues)
        emit(TutorEvent.Correction(result))
        if (issues.any { it.category != "Punctuation" && it.category != "Capitalisation" }) {
            val main = issues.first { it.category != "Punctuation" && it.category != "Capitalisation" }
            learning.saveMistake(result.original, result.corrected, main.explanation, if (spoken) "Speaking" else main.category)
        }
        recordDay(sentences = 1, corrections = issues.size)
        db.chat().insert(ChatMessage(conversation = conv, role = "user", text = userText))

        if (generator.state.value !is LlmState.Ready) {
            val fb = "Nice! " + (if (result.hasErrors) "Try saying it again: \"${result.corrected}\". " else "That sentence looks correct. ") +
                "(Install an AI model in Models for a full conversation.)"
            db.chat().insert(ChatMessage(conversation = conv, role = "assistant", text = fb))
            emit(TutorEvent.NoModel(fb)); return@flow
        }
        val history = db.chat().last(conv, 12).asReversed()
        val turns = listOf(Turn("system", systemPrompt(mode, level(), settings.get(Settings.HINDI_HELP, false)))) + history.map { Turn(it.role, it.text) }
        val sb = StringBuilder()
        try {
            generator.generate(turns).collect { sb.append(it); emit(TutorEvent.Token(it)) }
            val reply = sb.toString().trim()
            db.chat().insert(ChatMessage(conversation = conv, role = "assistant", text = reply))
            emit(TutorEvent.Reply(reply))
        } catch (e: Exception) { emit(TutorEvent.Failed(e.message ?: "AI error")) }
    }

    /** Detailed AI explanation of a sentence (grammar screen). Falls back to rules only. */
    fun explain(sentence: String): Flow<String> = flow {
        val r = GrammarChecker.check(sentence)
        if (generator.state.value !is LlmState.Ready) return@flow
        val prompt = """
            Check this English sentence written by a learner: "$sentence"
            Rule-based checker suggested: "${r.corrected}".
            Reply in this exact format:
            Correct sentence: <best corrected sentence>
            Explanation: <one or two short lines on each mistake>
            Natural alternatives: <two more natural ways to say it>
            Formal: <formal version>
            Informal: <informal version>
        """.trimIndent()
        generator.generate(listOf(Turn("system", "You are a precise, kind English teacher."), Turn("user", prompt))).collect { emit(it) }
    }
}
