package com.jarvisx.tools

import com.jarvisx.core.prefs.Capability
import kotlinx.serialization.json.*

enum class PType { STRING, INT, BOOL }
enum class Risk { SAFE, CONFIRM }

data class Param(val name: String, val type: PType, val required: Boolean = true, val maxLen: Int = 200, val min: Int = Int.MIN_VALUE, val max: Int = Int.MAX_VALUE, val oneOf: Set<String>? = null)

data class ToolSpec(
    val name: String,
    val description: String,
    val params: List<Param> = emptyList(),
    val capabilities: List<Capability> = emptyList(),
    val androidPermissions: List<String> = emptyList(),
    val risk: Risk = Risk.SAFE,
)

data class ToolCall(val name: String, val args: Map<String, Any?>)

sealed interface ToolOutcome {
    data class Done(val message: String) : ToolOutcome
    data class NeedsConfirmation(val call: ToolCall, val prompt: String) : ToolOutcome
    data class Rejected(val reason: String) : ToolOutcome
    data class Failed(val reason: String) : ToolOutcome
}

/** What the executor needs to know about the current permission state (faked in unit tests). */
interface PermissionGate {
    suspend fun capabilityEnabled(c: Capability): Boolean
    fun androidGranted(permission: String): Boolean
}

interface ToolBackend {
    suspend fun run(call: ToolCall): String
    fun describe(call: ToolCall): String
}

/**
 * The ONLY way AI output can cause an action. Strict allowlist, schema validation, permission checks,
 * confirmation for risky tools, audit log, honest results. AI can never change permissions or settings of Jarvis.
 */
object ToolRegistry {
    val tools: Map<String, ToolSpec> = listOf(
        ToolSpec("battery_status", "Tell battery level and charging state"),
        ToolSpec("storage_status", "Tell free storage"),
        ToolSpec("time_now", "Tell the current date and time"),
        ToolSpec("open_app", "Open an installed app by name", listOf(Param("name", PType.STRING, maxLen = 60))),
        ToolSpec("set_alarm", "Set an alarm in the clock app", listOf(Param("hour", PType.INT, min = 0, max = 23), Param("minute", PType.INT, min = 0, max = 59), Param("label", PType.STRING, required = false, maxLen = 60))),
        ToolSpec("set_timer", "Start a countdown timer", listOf(Param("seconds", PType.INT, min = 1, max = 86_400))),
        ToolSpec("set_reminder", "Remind the user later with a notification", listOf(Param("text", PType.STRING, maxLen = 120), Param("minutes", PType.INT, min = 1, max = 10_080))),
        ToolSpec("open_settings", "Open a system settings page", listOf(Param("page", PType.STRING, oneOf = setOf("wifi", "bluetooth", "display", "sound", "battery", "apps", "location", "security", "main")))),
        ToolSpec("flashlight", "Turn the flashlight on or off", listOf(Param("on", PType.BOOL)), listOf(Capability.CAMERA)),
        ToolSpec("volume", "Change media volume", listOf(Param("direction", PType.STRING, oneOf = setOf("up", "down", "mute", "unmute")))),
        ToolSpec("media", "Control music or video playback", listOf(Param("action", PType.STRING, oneOf = setOf("play", "pause", "next", "previous")))),
        ToolSpec("navigate", "Open maps navigation to a place", listOf(Param("destination", PType.STRING, maxLen = 120)), listOf(Capability.LOCATION)),
        ToolSpec("web_search", "Search the web in the browser", listOf(Param("query", PType.STRING, maxLen = 200)), listOf(Capability.INTERNET)),
        ToolSpec("call_contact", "Call a contact by name or a phone number", listOf(Param("who", PType.STRING, maxLen = 60)),
            listOf(Capability.PHONE, Capability.CONTACTS), PhoneFeatures.callPermissions + "android.permission.READ_CONTACTS", Risk.CONFIRM),
        ToolSpec("send_sms", "Send an SMS to a contact or number", listOf(Param("who", PType.STRING, maxLen = 60), Param("text", PType.STRING, maxLen = 480)),
            listOf(Capability.SMS, Capability.CONTACTS), PhoneFeatures.smsPermissions + "android.permission.READ_CONTACTS", Risk.CONFIRM),
        ToolSpec("emergency", "Open the dialer with the emergency number"),
        ToolSpec("remember", "Save a note to Jarvis memory", listOf(Param("text", PType.STRING, maxLen = 300)), listOf(Capability.MEMORY)),
        ToolSpec("calculate", "Calculate a maths expression offline (numbers, + - * / ^, sqrt)", listOf(Param("expression", PType.STRING, maxLen = 100))),
        ToolSpec("convert", "Convert units (length, weight, volume, speed, data, time, temperature)", listOf(Param("value", PType.STRING, maxLen = 20), Param("from", PType.STRING, maxLen = 20), Param("to", PType.STRING, maxLen = 20))),
        ToolSpec("todo", "Manage the user's to-do list", listOf(Param("action", PType.STRING, oneOf = setOf("add", "list", "done", "clear")), Param("text", PType.STRING, required = false, maxLen = 120)), listOf(Capability.MEMORY)),
        ToolSpec("focus_mode", "Turn Focus Mode (blocks notifications from chosen apps) on or off", listOf(Param("on", PType.BOOL), Param("minutes", PType.INT, required = false, min = 1, max = 1440)), if (PhoneFeatures.direct) listOf(Capability.NOTIFICATIONS) else emptyList()),
        ToolSpec("briefing", "Give a short daily briefing: time, battery, to-dos, notifications and word of the day"),
    ).associateBy { it.name }

    private val secretLike = Regex("(?i)(password|passcode|\\bpin\\b|otp|cvv|token|secret)")

    /** Pure validation: returns normalised args or an error. */
    fun validate(call: ToolCall): Result<Map<String, Any?>> {
        val spec = tools[call.name] ?: return Result.failure(IllegalArgumentException("Unknown tool '${call.name.take(40)}'"))
        val unknown = call.args.keys - spec.params.map { it.name }.toSet()
        if (unknown.isNotEmpty()) return Result.failure(IllegalArgumentException("Unexpected argument(s): ${unknown.joinToString()}"))
        val out = mutableMapOf<String, Any?>()
        for (p in spec.params) {
            val v = call.args[p.name]
            if (v == null) { if (p.required) return Result.failure(IllegalArgumentException("Missing '${p.name}'")); continue }
            when (p.type) {
                PType.STRING -> {
                    val s = (v as? String)?.trim() ?: return Result.failure(IllegalArgumentException("'${p.name}' must be text"))
                    if (s.isEmpty() || s.length > p.maxLen) return Result.failure(IllegalArgumentException("'${p.name}' length invalid"))
                    if (s.any { it.isISOControl() && it != '\n' }) return Result.failure(IllegalArgumentException("'${p.name}' contains control characters"))
                    if (p.oneOf != null && s.lowercase() !in p.oneOf) return Result.failure(IllegalArgumentException("'${p.name}' must be one of ${p.oneOf}"))
                    out[p.name] = if (p.oneOf != null) s.lowercase() else s
                }
                PType.INT -> {
                    val n = when (v) { is Int -> v; is Long -> v.toInt(); is Double -> if (v % 1.0 == 0.0) v.toInt() else null; is String -> v.toIntOrNull(); else -> null }
                        ?: return Result.failure(IllegalArgumentException("'${p.name}' must be a whole number"))
                    if (n < p.min || n > p.max) return Result.failure(IllegalArgumentException("'${p.name}' out of range"))
                    out[p.name] = n
                }
                PType.BOOL -> out[p.name] = when (v) { is Boolean -> v; "true", "on" -> true; "false", "off" -> false; else -> return Result.failure(IllegalArgumentException("'${p.name}' must be true/false")) }
            }
        }
        if (call.name == "remember" && secretLike.containsMatchIn(out["text"] as String)) return Result.failure(IllegalArgumentException("Passwords, PINs and codes are never stored in memory"))
        return Result.success(out)
    }

    /** Parse `<tool>{"name":"x","args":{...}}</tool>` emitted by the model. Returns null when there is no tool block. */
    fun parseModelOutput(text: String): ToolCall? {
        val m = Regex("<tool>(.*?)</tool>", RegexOption.DOT_MATCHES_ALL).find(text) ?: return null
        return try {
            val o = Json.parseToJsonElement(m.groupValues[1].trim()).jsonObject
            val args = (o["args"] as? JsonObject)?.mapValues { (_, v) ->
                when {
                    v is JsonPrimitive && v.isString -> v.content
                    v is JsonPrimitive && v.booleanOrNull != null -> v.boolean
                    v is JsonPrimitive && v.longOrNull != null -> v.long
                    v is JsonPrimitive && v.doubleOrNull != null -> v.double
                    else -> v.toString()
                }
            } ?: emptyMap()
            ToolCall(o["name"]!!.jsonPrimitive.content, args)
        } catch (e: Exception) { ToolCall("__invalid__", emptyMap()) }
    }

    fun promptDescription(): String = tools.values.joinToString("\n") { t ->
        "- ${t.name}(${t.params.joinToString { p -> p.name + (if (p.oneOf != null) " one of ${p.oneOf}" else ": " + p.type.name.lowercase()) + (if (!p.required) "?" else "") }}): ${t.description}"
    }
}

class ToolExecutor(
    private val gate: PermissionGate,
    private val backend: ToolBackend,
    private val audit: (String, Boolean) -> Unit,
) {
    suspend fun execute(call: ToolCall, confirmed: Boolean = false): ToolOutcome {
        val spec = ToolRegistry.tools[call.name]
        val args = ToolRegistry.validate(call).getOrElse {
            audit("Rejected tool ${call.name.take(40)}: ${it.message}", false)
            return ToolOutcome.Rejected(it.message ?: "Invalid request")
        }
        spec!!
        for (c in spec.capabilities) if (!gate.capabilityEnabled(c)) {
            audit("Blocked ${spec.name}: ${c.title} access is off", false)
            return ToolOutcome.Rejected("${c.title} access is turned off in the Access Control Center")
        }
        for (p in spec.androidPermissions) if (!gate.androidGranted(p)) {
            audit("Blocked ${spec.name}: Android permission ${p.substringAfterLast('.')} not granted", false)
            return ToolOutcome.Rejected("Android permission ${p.substringAfterLast('.')} is not granted. Grant it in the Access Control Center.")
        }
        val clean = ToolCall(call.name, args)
        if (spec.risk == Risk.CONFIRM && !confirmed) return ToolOutcome.NeedsConfirmation(clean, backend.describe(clean))
        return try {
            val msg = backend.run(clean)
            audit("${spec.name}: $msg", true)
            ToolOutcome.Done(msg)
        } catch (e: Exception) {
            audit("${spec.name} failed: ${e.message}", false)
            ToolOutcome.Failed(e.message ?: "Failed")
        }
    }
}
