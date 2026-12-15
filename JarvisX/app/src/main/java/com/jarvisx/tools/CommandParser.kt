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
        if (s in setOf("good morning", "daily briefing", "briefing", "my briefing", "what's my day", "what is my day", "aaj ka update", "morning briefing")) return ToolCall("briefing", emptyMap())
        Regex("^(?:turn on|start|enable|switch on) focus mode(?: for (\\d+) ?(minutes?|mins?|hours?|hrs?))?$|^focus mode on$").find(s)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            val mins = n?.let { if (m.groupValues[2].startsWith("h")) it * 60 else it }
            return ToolCall("focus_mode", if (mins != null) mapOf("on" to true, "minutes" to mins) else mapOf("on" to true))
        }
        if (Regex("^(?:turn off|stop|disable|end|switch off) focus mode$|^focus mode off$").matches(s)) return ToolCall("focus_mode", mapOf("on" to false))
        Regex("^add (.+?) to (?:my )?(?:to-?do |todo |shopping )?list$").find(s)?.let { return ToolCall("todo", mapOf("action" to "add", "text" to it.groupValues[1])) }
        if (Regex("^(?:show|read|what(?:'s| is) on|check) (?:my )?(?:to-?do |todo )?list$|^(?:my )?(?:to-?do|todo) list$").matches(s)) return ToolCall("todo", mapOf("action" to "list"))
        if (Regex("^clear (?:my )?(?:to-?do |todo )?list$").matches(s)) return ToolCall("todo", mapOf("action" to "clear"))
        Regex("^(?:mark|tick off|complete) (.+?)(?: as)?(?: done| complete)?$").find(s)?.let { return ToolCall("todo", mapOf("action" to "done", "text" to it.groupValues[1])) }
        Regex("^(?:convert )?([\\d.]+) ?([a-z°/]+) (?:to|in|into) ([a-z°/]+)$").find(s)?.let { m ->
            if (Units.knows(m.groupValues[2]) && Units.knows(m.groupValues[3])) return ToolCall("convert", mapOf("value" to m.groupValues[1], "from" to m.groupValues[2], "to" to m.groupValues[3]))
        }
        Regex("^(?:calculate|what(?:'s| is)|kitna hota hai|solve) (.+)$|^(.+?) kitna hota hai$").find(s)?.let { m ->
            val e = m.groupValues[1].ifEmpty { m.groupValues[2] }
            if (Regex("\\d").containsMatchIn(e) && Regex("[+\\-*/^%×÷x]|times|plus|minus|divided|multiplied|percent|root|squared|cubed|power|into|over").containsMatchIn(e)) {
                val expr = Calc.normalise(e)
                if (Regex("^[0-9+\\-*/^().sqrt]+$").matches(expr)) return ToolCall("calculate", mapOf("expression" to expr))
            }
        }
        Regex("^(?:open|launch|start) (.+?)( app)?$").find(s)?.let { return ToolCall("open_app", mapOf("name" to it.groupValues[1])) }
        return null
    }
}
