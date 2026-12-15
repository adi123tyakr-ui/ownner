package com.jarvisx.ai

import com.jarvisx.core.db.AppDatabase
import com.jarvisx.core.db.ChatMessage
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import com.jarvisx.tools.CommandParser
import com.jarvisx.tools.ToolCall
import com.jarvisx.tools.ToolOutcome
import com.jarvisx.tools.ToolRegistry
import com.jarvisx.tools.Tools
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AssistantEvent {
    data class Token(val text: String) : AssistantEvent
    data class Reply(val text: String) : AssistantEvent
    data class Confirm(val call: ToolCall, val prompt: String) : AssistantEvent
    data class Error(val text: String) : AssistantEvent
}

/** Orchestrates: offline command parser → tool layer, otherwise the local model (which may request a tool). */
@Singleton
class Assistant @Inject constructor(
    private val llm: LlmEngine,
    private val tools: Tools,
    private val db: AppDatabase,
    private val settings: Settings,
) {
    val conversation = "assistant"
    val personas = mapOf(
        "Jarvis" to "You are Jarvis, a calm, witty and helpful personal assistant.",
        "Friendly" to "You are a cheerful, friendly assistant who explains things simply.",
        "Professional" to "You are a concise, professional assistant.",
        "Teacher" to "You are a patient teacher who explains step by step.",
    )

    private suspend fun systemPrompt(): String {
        val persona = personas[settings.get(Settings.PERSONA, "Jarvis")] ?: personas.getValue("Jarvis")
        val custom = settings.get(Settings.CUSTOM_INSTR, "")
        val mem = if (settings.isCapEnabled(Capability.MEMORY)) db.memory().recent(15).joinToString("\n") { "- ${it.text}" } else ""
        return buildString {
            appendLine(persona)
            appendLine("You run fully offline on the user's phone. Keep answers short (under 120 words) unless asked for detail. You can understand Hinglish; answer in the user's language.")
            appendLine("If the user clearly asks for a phone action, reply ONLY with <tool>{\"name\":\"...\",\"args\":{...}}</tool> using one of:")
            appendLine(ToolRegistry.promptDescription())
            appendLine("Never invent other tools. Never claim you did something unless a tool result says so.")
            if (custom.isNotBlank()) appendLine("User's instructions: $custom")
            if (mem.isNotBlank()) appendLine("Things the user asked you to remember:\n$mem")
        }
    }

    fun send(text: String): Flow<AssistantEvent> = flow {
        db.chat().insert(ChatMessage(conversation = conversation, role = "user", text = text))
        CommandParser.parse(text)?.let { call ->
            emitAll(runTool(call, false)); return@flow
        }
        val history = db.chat().last(conversation, 10).asReversed()
        val turns = listOf(Turn("system", systemPrompt())) + history.map { Turn(it.role, it.text) }
        val sb = StringBuilder()
        try {
            llm.generate(turns).collect { sb.append(it); if (!sb.contains("<tool>")) emit(AssistantEvent.Token(it)) }
        } catch (e: Exception) {
            val msg = e.message ?: "AI error"
            db.chat().insert(ChatMessage(conversation = conversation, role = "assistant", text = msg))
            emit(AssistantEvent.Error(msg)); return@flow
        }
        val out = sb.toString().trim()
        val call = ToolRegistry.parseModelOutput(out)
        if (call != null) { emitAll(runTool(call, false)); return@flow }
        db.chat().insert(ChatMessage(conversation = conversation, role = "assistant", text = out))
        emit(AssistantEvent.Reply(out))
    }

    fun runTool(call: ToolCall, confirmed: Boolean): Flow<AssistantEvent> = flow {
        when (val r = tools.executor.execute(call, confirmed)) {
            is ToolOutcome.Done -> { db.chat().insert(ChatMessage(conversation = conversation, role = "assistant", text = r.message)); emit(AssistantEvent.Reply(r.message)) }
            is ToolOutcome.NeedsConfirmation -> emit(AssistantEvent.Confirm(r.call, r.prompt))
            is ToolOutcome.Rejected -> { val m = "I can't do that: ${r.reason}"; db.chat().insert(ChatMessage(conversation = conversation, role = "assistant", text = m)); emit(AssistantEvent.Error(m)) }
            is ToolOutcome.Failed -> { val m = "That didn't work: ${r.reason}"; db.chat().insert(ChatMessage(conversation = conversation, role = "assistant", text = m)); emit(AssistantEvent.Error(m)) }
        }
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<AssistantEvent>.emitAll(f: Flow<AssistantEvent>) = f.collect { emit(it) }
}
