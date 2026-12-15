package com.jarvisx.tools

/**
 * Fast offline command recognition (English + common Hinglish). Works without any AI model.
 * Returns null when the sentence is not a command, so it can go to the AI as conversation.
 */
object CommandParser {
    private fun t(s: String) = s.lowercase().trim().trimEnd('.', '!', '?').replace(Regex("\\s+"), " ").removePrefix("hey jarvis").removePrefix("jarvis").trim(' ', ',')

    fun parse(input: String): ToolCall? {
        val s = t(input)
        if (s.isEmpty()) return null
        Regex("^(?:what(?:'s| is) (?:my )?)?(?:battery|battery level|battery status|kitna battery|battery kitni hai)$").find(s)?.let { return ToolCall("battery_status", emptyMap()) }
        if (s.contains("battery") && (s.startsWith("how much") || s.startsWith("check") || s.startsWith("tell"))) return ToolCall("battery_status", emptyMap())
        if (Regex("(storage|space).*(left|free|status|kitna)|^(check|show) storage").containsMatchIn(s)) return ToolCall("storage_status", emptyMap())
        if (Regex("^(what(?:'s| is) the )?(time|date)( now)?$|^time kya hai|^aaj (ki )?date").containsMatchIn(s)) return ToolCall("time_now", emptyMap())

        Regex("^(?:set (?:an )?alarm|wake me up|alarm laga(?:o|do)?)(?: for| at)? (\\d{1,2})(?:[:. ](\\d{2}))? ?(am|pm|a\\.m|p\\.m)?").find(s)?.let { m ->
            var h = m.groupValues[1].toInt(); val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            val ap = m.groupValues[3]
            if (ap.startsWith("p") && h < 12) h += 12
            if (ap.startsWith("a") && h == 12) h = 0
            return ToolCall("set_alarm", mapOf("hour" to h, "minute" to min))
        }
        Regex("^(?:set (?:a )?timer|timer)(?: for)? (\\d+) ?(seconds?|secs?|minutes?|mins?|hours?|hrs?)").find(s)?.let { m ->
            val n = m.groupValues[1].toInt(); val u = m.groupValues[2]
            val sec = when { u.startsWith("h") -> n * 3600; u.startsWith("m") -> n * 60; else -> n }
            return ToolCall("set_timer", mapOf("seconds" to sec))
        }
        Regex("^remind me (?:to )?(.+?) in (\\d+) ?(minutes?|mins?|hours?|hrs?)$").find(s)?.let { m ->
            val n = m.groupValues[2].toInt(); val mins = if (m.groupValues[3].startsWith("h")) n * 60 else n
            return ToolCall("set_reminder", mapOf("text" to m.groupValues[1], "minutes" to mins))
        }
        Regex("^(?:turn |switch )?(on|off) (?:the )?(?:flash ?light|torch)$|^(?:turn |switch )?(?:the )?(?:flash ?light|torch) (on|off)$|^torch (on|off) karo$").find(s)?.let { m ->
            val v = m.groupValues.drop(1).first { it.isNotEmpty() }
            return ToolCall("flashlight", mapOf("on" to (v == "on")))
        }
        when (s) {
            "volume up", "increase volume", "louder", "awaz badhao" -> return ToolCall("volume", mapOf("direction" to "up"))
            "volume down", "decrease volume", "lower the volume", "awaz kam karo" -> return ToolCall("volume", mapOf("direction" to "down"))
            "mute", "mute volume" -> return ToolCall("volume", mapOf("direction" to "mute"))
            "unmute" -> return ToolCall("volume", mapOf("direction" to "unmute"))
            "play", "play music", "resume music" -> return ToolCall("media", mapOf("action" to "play"))
            "pause", "pause music", "stop music" -> return ToolCall("media", mapOf("action" to "pause"))
            "next song", "next track", "skip song" -> return ToolCall("media", mapOf("action" to "next"))
            "previous song", "previous track" -> return ToolCall("media", mapOf("action" to "previous"))
            "emergency", "call emergency", "emergency call" -> return ToolCall("emergency", emptyMap())
        }
        Regex("^open (wifi|wi-fi|bluetooth|display|sound|battery|apps|location|security) settings$").find(s)?.let {
            return ToolCall("open_settings", mapOf("page" to it.groupValues[1].replace("wi-fi", "wifi")))
        }
        if (s == "open settings") return ToolCall("open_settings", mapOf("page" to "main"))
        Regex("^(?:navigate|directions|take me) to (.+)$").find(s)?.let { return ToolCall("navigate", mapOf("destination" to it.groupValues[1])) }
        Regex("^(?:search|google|search the web for|search for) (.+)$").find(s)?.let { return ToolCall("web_search", mapOf("query" to it.groupValues[1])) }
        Regex("^(?:call|phone|dial|ring) (.+?)( ko call karo)?$").find(s)?.let { return ToolCall("call_contact", mapOf("who" to it.groupValues[1])) }
        Regex("^(.+?) ko call karo$").find(s)?.let { return ToolCall("call_contact", mapOf("who" to it.groupValues[1])) }
        Regex("^(?:send (?:a )?(?:message|sms|text) to|message|text) (.+?) (?:saying|that) (.+)$").find(input.trim().lowercase().let { t(it) })?.let {
            // keep original casing of the message body
            val body = Regex("(?i)(?:saying|that) (.+)$").find(input.trim())?.groupValues?.get(1)?.trimEnd('.') ?: it.groupValues[2]
            return ToolCall("send_sms", mapOf("who" to it.groupValues[1], "text" to body))
        }
        Regex("^(?:remember|note) (?:that )?(.+)$").find(s)?.let { return ToolCall("remember", mapOf("text" to Regex("(?i)^(?:hey jarvis,? )?(?:remember|note) (?:that )?").replace(input.trim(), ""))) }
        Regex("^(?:open|launch|start) (.+?)( app)?$").find(s)?.let { return ToolCall("open_app", mapOf("name" to it.groupValues[1])) }
        return null
    }
}
