package com.jarvisx

import com.jarvisx.tools.*
import org.junit.Assert.*
import org.junit.Test

class NewFeaturesTest {
    private fun calc(s: String) = Calc.format(Calc.eval(Calc.normalise(s)))

    @Test fun arithmetic() {
        assertEquals("100", calc("25 times 4"))
        assertEquals("60", calc("(12+8)*3"))
        assertEquals("1024", calc("2^10"))
        assertEquals("14", calc("2+3*4"))
        assertEquals("-5", calc("-2-3"))
        assertEquals("0.5", calc("1/2"))
    }
    @Test fun spokenMaths() {
        assertEquals("360", calc("15% of 2400"))
        assertEquals("12", calc("square root of 144"))
        assertEquals("81", calc("9 squared"))
        assertEquals("7", calc("10 minus 3"))
    }
    @Test fun calcRejectsUnsafeOrBadInput() {
        listOf("java.lang.Runtime", "1/0", "2^(1/2)", "(1+2", "1;2", "a+b", "9".repeat(50) + "^999^999").forEach { e ->
            assertThrows(e, Exception::class.java) { Calc.eval(e) }
        }
    }
    @Test fun units() {
        assertEquals("5 km = 3.1068560 miles".substringBefore(" ="), Units.convert(5.0, "km", "miles").substringBefore(" ="))
        assertTrue(Units.convert(5.0, "km", "miles").contains("3.106856"))
        assertTrue(Units.convert(100.0, "c", "f").contains("212"))
        assertTrue(Units.convert(1.0, "gb", "mb").endsWith("1024 mb"))
        assertThrows(Exception::class.java) { Units.convert(1.0, "kg", "km") }
        assertThrows(Exception::class.java) { Units.convert(1.0, "parsec", "km") }
    }
    @Test fun voiceCommands() {
        assertEquals(ToolCall("calculate", mapOf("expression" to "25*4")), CommandParser.parse("what is 25 times 4"))
        assertEquals("convert", CommandParser.parse("convert 5 km to miles")?.name)
        assertNull(CommandParser.parse("2 tickets to delhi")?.takeIf { it.name == "convert" })
        assertEquals(mapOf("action" to "add", "text" to "milk"), CommandParser.parse("add milk to my list")?.args)
        assertEquals("list", CommandParser.parse("what's on my to-do list")?.args?.get("action"))
        assertEquals(mapOf("action" to "done", "text" to "milk"), CommandParser.parse("mark milk done")?.args)
        assertEquals(mapOf("on" to true, "minutes" to 60), CommandParser.parse("turn on focus mode for 1 hour")?.args)
        assertEquals(mapOf("on" to false), CommandParser.parse("focus mode off")?.args)
        assertEquals("briefing", CommandParser.parse("Good morning Jarvis")?.name ?: CommandParser.parse("good morning")?.name)
    }
    @Test fun newToolsValidated() {
        assertTrue(ToolRegistry.validate(ToolCall("todo", mapOf("action" to "delete_all_files"))).isFailure)
        assertTrue(ToolRegistry.validate(ToolCall("focus_mode", mapOf("on" to true, "minutes" to 99999))).isFailure)
        assertTrue(ToolRegistry.validate(ToolCall("calculate", mapOf("expression" to "x".repeat(101)))).isFailure)
        assertTrue(ToolRegistry.validate(ToolCall("briefing", emptyMap())).isSuccess)
    }
    @Test fun safeBuildNeedsNoSmsOrCallPermission() {
        if (!BuildConfig.DIRECT_PHONE) {
            assertFalse(ToolRegistry.tools.getValue("send_sms").androidPermissions.contains("android.permission.SEND_SMS"))
            assertFalse(ToolRegistry.tools.getValue("call_contact").androidPermissions.contains("android.permission.CALL_PHONE"))
        } else {
            assertTrue(ToolRegistry.tools.getValue("send_sms").androidPermissions.contains("android.permission.SEND_SMS"))
        }
    }
}
