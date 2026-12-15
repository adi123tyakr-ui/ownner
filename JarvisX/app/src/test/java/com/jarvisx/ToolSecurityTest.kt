package com.jarvisx

import com.jarvisx.core.prefs.Capability
import com.jarvisx.tools.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ToolSecurityTest {
    private class FakeGate(val caps: MutableSet<Capability> = mutableSetOf(), val perms: MutableSet<String> = mutableSetOf()) : PermissionGate {
        override suspend fun capabilityEnabled(c: Capability) = c in caps
        override fun androidGranted(permission: String) = permission in perms
    }
    private class FakeBackend : ToolBackend {
        val ran = mutableListOf<ToolCall>()
        override suspend fun run(call: ToolCall): String { ran += call; return "ok:${call.name}" }
        override fun describe(call: ToolCall) = "Do ${call.name}?"
    }
    private val audits = mutableListOf<Pair<String, Boolean>>()
    private fun exec(gate: FakeGate, be: FakeBackend) = ToolExecutor(gate, be) { m, ok -> audits += m to ok }

    @Test fun unknownToolRejectedAndAudited() = runTest {
        val be = FakeBackend()
        val r = exec(FakeGate(), be).execute(ToolCall("shell", mapOf("cmd" to "rm -rf /")))
        assertTrue(r is ToolOutcome.Rejected); assertTrue(be.ran.isEmpty()); assertFalse(audits.last().second)
    }
    @Test fun extraArgumentRejected() {
        assertTrue(ToolRegistry.validate(ToolCall("set_timer", mapOf("seconds" to 10, "exec" to "x"))).isFailure)
    }
    @Test fun wrongTypeAndRangeRejected() {
        assertTrue(ToolRegistry.validate(ToolCall("set_alarm", mapOf("hour" to 25, "minute" to 0))).isFailure)
        assertTrue(ToolRegistry.validate(ToolCall("set_timer", mapOf("seconds" to "ten"))).isFailure)
        assertTrue(ToolRegistry.validate(ToolCall("open_settings", mapOf("page" to "developer"))).isFailure)
    }
    @Test fun missingRequiredRejected() = assertTrue(ToolRegistry.validate(ToolCall("set_reminder", mapOf("text" to "x"))).isFailure)
    @Test fun controlCharactersRejected() = assertTrue(ToolRegistry.validate(ToolCall("open_app", mapOf("name" to "abc\u0000def"))).isFailure)
    @Test fun secretsNotRemembered() = assertTrue(ToolRegistry.validate(ToolCall("remember", mapOf("text" to "my bank password is hunter2"))).isFailure)
    @Test fun safeToolRuns() = runTest {
        val be = FakeBackend()
        val r = exec(FakeGate(), be).execute(ToolCall("set_timer", mapOf("seconds" to 60)))
        assertEquals(ToolOutcome.Done("ok:set_timer"), r); assertTrue(audits.last().second)
    }
    @Test fun capabilityOffBlocks() = runTest {
        val be = FakeBackend()
        val r = exec(FakeGate(), be).execute(ToolCall("web_search", mapOf("query" to "weather")))
        assertTrue(r is ToolOutcome.Rejected); assertTrue(be.ran.isEmpty())
    }
    @Test fun androidPermissionMissingBlocks() = runTest {
        val be = FakeBackend()
        val gate = FakeGate(mutableSetOf(Capability.PHONE, Capability.CONTACTS))
        val r = exec(gate, be).execute(ToolCall("call_contact", mapOf("who" to "Mom")))
        assertTrue(r is ToolOutcome.Rejected); assertTrue(be.ran.isEmpty())
    }
    @Test fun riskyToolNeedsConfirmation() = runTest {
        val be = FakeBackend()
        val gate = FakeGate(mutableSetOf(Capability.SMS, Capability.CONTACTS), mutableSetOf("android.permission.SEND_SMS", "android.permission.READ_CONTACTS"))
        val ex = exec(gate, be)
        val first = ex.execute(ToolCall("send_sms", mapOf("who" to "Mom", "text" to "hi")))
        assertTrue(first is ToolOutcome.NeedsConfirmation); assertTrue(be.ran.isEmpty())
        val second = ex.execute((first as ToolOutcome.NeedsConfirmation).call, confirmed = true)
        assertTrue(second is ToolOutcome.Done); assertEquals(1, be.ran.size)
    }
    @Test fun parsesModelToolTag() {
        val c = ToolRegistry.parseModelOutput("""Sure. <tool>{"name":"set_timer","args":{"seconds":300}}</tool>""")
        assertEquals("set_timer", c?.name)
        assertNull(ToolRegistry.parseModelOutput("just text"))
        val bad = ToolRegistry.parseModelOutput("<tool>{not json</tool>")!!
        assertTrue(ToolRegistry.validate(bad).isFailure)
    }
    @Test fun offlineCommands() {
        assertEquals("set_timer", CommandParser.parse("set a timer for 5 minutes")?.name)
        assertEquals("battery_status", CommandParser.parse("what's my battery level")?.name)
        assertNull(CommandParser.parse("tell me a story about dragons"))
    }
}
