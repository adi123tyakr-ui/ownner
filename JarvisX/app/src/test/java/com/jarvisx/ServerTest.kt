package com.jarvisx

import com.jarvisx.server.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.ktor.websocket.*
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Test

class ServerTest {
    private val token = "t0k3n-abcdef"
    private val events = mutableListOf<String>()
    private val backend = object : ServerBackend {
        override fun chat(message: String) = flowOf("Hel", "lo ", message)
        override fun status() = mapOf("model" to "test")
        override fun securityEvent(text: String) { events += text }
    }
    private fun app(guard: Guard = Guard(), block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { jarvisServer(token, backend, ServerStats(), guard) }; block()
    }

    @Test fun rootIsPublic() = app { assertEquals(HttpStatusCode.OK, client.get("/").status) }
    @Test fun noTokenUnauthorized() = app { assertEquals(HttpStatusCode.Unauthorized, client.get("/api/status").status) }
    @Test fun wrongTokenUnauthorized() = app { assertEquals(HttpStatusCode.Unauthorized, client.get("/api/status") { bearerAuth("nope") }.status) }
    @Test fun statusWithToken() = app {
        val r = client.get("/api/status") { bearerAuth(token) }
        assertEquals(HttpStatusCode.OK, r.status); assertTrue(r.bodyAsText().contains("\"model\":\"test\""))
        assertEquals("nosniff", r.headers["X-Content-Type-Options"])
    }
    @Test fun chatWorks() = app {
        val r = client.post("/api/chat") { bearerAuth(token); contentType(ContentType.Application.Json); setBody("""{"message":"Jarvis"}""") }
        assertEquals(HttpStatusCode.OK, r.status); assertTrue(r.bodyAsText().contains("Hello Jarvis"))
    }
    @Test fun badChatBodyRejected() = app {
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/chat") { bearerAuth(token); setBody("not json") }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/chat") { bearerAuth(token); setBody("x".repeat(9000)) }.status)
    }
    @Test fun bruteForceGetsBanned() = app(Guard(perMinute = 1000, maxAuthFails = 3)) {
        repeat(3) { client.get("/api/status") { bearerAuth("bad$it") } }
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/status") { bearerAuth(token) }.status)
        assertTrue(events.any { it.contains("blocked") })
    }
    @Test fun rateLimited() = app(Guard(perMinute = 5)) {
        val codes = (1..8).map { client.get("/api/status") { bearerAuth(token) }.status }
        assertTrue(HttpStatusCode.TooManyRequests in codes)
    }
    @Test fun websocketNeedsToken() = app {
        val ws = createClient { install(WebSockets) }
        ws.webSocket("/ws/chat") {
            send(Frame.Text("wrong"))
            val f = incoming.receiveCatching().getOrNull()
            assertTrue(f == null || f is Frame.Close)
        }
        ws.webSocket("/ws/chat") {
            send(Frame.Text(token))
            assertTrue((incoming.receive() as Frame.Text).readText().contains("ready"))
            send(Frame.Text("hi"))
            val sb = StringBuilder()
            while (true) { val t = (incoming.receive() as Frame.Text).readText(); if (t.contains("done")) break; sb.append(t) }
            assertTrue(sb.contains("Hel"))
        }
    }
    @Test fun guardBansAndExpires() {
        var now = 0L
        val g = Guard(perMinute = 100, maxAuthFails = 2, banMs = 1000) { now }
        g.authFailed("1.2.3.4"); g.authFailed("1.2.3.4")
        assertTrue(g.isBanned("1.2.3.4")); assertFalse(g.isBanned("5.6.7.8"))
        now = 2000; assertFalse(g.isBanned("1.2.3.4"))
    }
}
