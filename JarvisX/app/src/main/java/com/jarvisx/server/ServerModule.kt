package com.jarvisx.server

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.origin
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.seconds

/** Everything the HTTP layer needs from the app; faked in unit tests. */
interface ServerBackend {
    fun chat(message: String): Flow<String>
    fun status(): Map<String, String>
    fun securityEvent(text: String)
}

@Serializable data class ChatRequest(val message: String)
@Serializable data class ChatResponse(val reply: String)
@Serializable data class ErrorResponse(val error: String)

class ServerStats {
    val requests = AtomicLong()
    val errors = AtomicLong()
    val authFailures = AtomicLong()
    val activeSockets = AtomicInteger()
    val startedAt = System.currentTimeMillis()
    val clients: MutableSet<String> = ConcurrentHashMap.newKeySet()
}

/** Sliding one-minute window per client + temporary ban after repeated bad tokens. */
class Guard(private val perMinute: Int = 60, private val maxAuthFails: Int = 10, private val banMs: Long = 600_000, private val now: () -> Long = System::currentTimeMillis) {
    private val hits = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val fails = ConcurrentHashMap<String, Int>()
    private val banned = ConcurrentHashMap<String, Long>()
    fun isBanned(ip: String) = (banned[ip] ?: 0) > now()
    fun allow(ip: String): Boolean {
        val q = hits.getOrPut(ip) { ArrayDeque() }
        synchronized(q) {
            val t = now()
            while (q.isNotEmpty() && q.first() < t - 60_000) q.removeFirst()
            if (q.size >= perMinute) return false
            q.addLast(t); return true
        }
    }
    /** Returns true when the client just got banned. */
    fun authFailed(ip: String): Boolean {
        val n = (fails[ip] ?: 0) + 1
        fails[ip] = n
        if (n >= maxAuthFails) { banned[ip] = now() + banMs; fails.remove(ip); return true }
        return false
    }
    fun authOk(ip: String) { fails.remove(ip) }
}

private val json = Json { ignoreUnknownKeys = true }
private fun eq(a: String?, b: String) = a != null && MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

fun Application.jarvisServer(token: String, backend: ServerBackend, stats: ServerStats, guard: Guard = Guard()) {
    install(WebSockets) { pingPeriod = 20.seconds; timeout = 30.seconds; maxFrameSize = 16 * 1024; masking = false }

    intercept(ApplicationCallPipeline.Plugins) {
        val ip = call.request.origin.remoteHost
        stats.requests.incrementAndGet()
        stats.clients += ip
        call.response.headers.append("X-Content-Type-Options", "nosniff")
        call.response.headers.append("Cache-Control", "no-store")
        if (guard.isBanned(ip)) { call.respond(HttpStatusCode.Forbidden, json.encodeToString(ErrorResponse.serializer(), ErrorResponse("blocked"))); finish(); return@intercept }
        if (!guard.allow(ip)) { stats.errors.incrementAndGet(); call.respond(HttpStatusCode.TooManyRequests, """{"error":"rate limit"}"""); finish(); return@intercept }
        if (call.request.path() == "/") return@intercept
        val bearer = call.request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
        val isWs = call.request.path().startsWith("/ws/")
        if (!isWs && !eq(bearer, token)) {
            stats.authFailures.incrementAndGet()
            if (guard.authFailed(ip)) backend.securityEvent("Local server: $ip blocked after repeated wrong tokens")
            call.respond(HttpStatusCode.Unauthorized, """{"error":"unauthorized"}"""); finish(); return@intercept
        }
        if (!isWs) guard.authOk(ip)
    }

    routing {
        get("/") { call.respondText("Jarvis X local server. Use the API with your access token.", ContentType.Text.Plain) }
        get("/api/status") { call.respondText(json.encodeToString(kotlinx.serialization.builtins.MapSerializer(String.serializer(), String.serializer()), backend.status()), ContentType.Application.Json) }
        post("/api/chat") {
            val len = call.request.contentLength() ?: -1
            if (len !in 1..8192) { stats.errors.incrementAndGet(); call.respond(HttpStatusCode.BadRequest, """{"error":"body must be 1-8192 bytes"}"""); return@post }
            val req = try { json.decodeFromString(ChatRequest.serializer(), call.receiveText()) } catch (e: Exception) { null }
            if (req == null || req.message.isBlank() || req.message.length > 4000) { stats.errors.incrementAndGet(); call.respond(HttpStatusCode.BadRequest, """{"error":"invalid JSON: {\"message\":\"…\"}"}"""); return@post }
            try {
                val sb = StringBuilder(); backend.chat(req.message).collect { sb.append(it) }
                call.respondText(json.encodeToString(ChatResponse.serializer(), ChatResponse(sb.toString())), ContentType.Application.Json)
            } catch (e: Exception) {
                stats.errors.incrementAndGet()
                call.respond(HttpStatusCode.ServiceUnavailable, json.encodeToString(ErrorResponse.serializer(), ErrorResponse(e.message ?: "AI unavailable")))
            }
        }
        webSocket("/ws/chat") {
            val ip = call.request.origin.remoteHost
            // First frame must be the token, so it never appears in URLs or logs.
            val first = incoming.receiveCatching().getOrNull() as? Frame.Text
            if (first == null || !eq(first.readText().trim(), token)) {
                stats.authFailures.incrementAndGet()
                if (guard.authFailed(ip)) backend.securityEvent("Local server: $ip blocked after repeated wrong WebSocket tokens")
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unauthorized")); return@webSocket
            }
            guard.authOk(ip)
            stats.activeSockets.incrementAndGet()
            try {
                send(Frame.Text("""{"type":"ready"}"""))
                for (frame in incoming) {
                    if (frame !is Frame.Text) continue
                    if (!guard.allow(ip)) { send(Frame.Text("""{"type":"error","error":"rate limit"}""")); continue }
                    val msg = frame.readText().take(4000)
                    try {
                        backend.chat(msg).collect { send(Frame.Text(json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("token")); put("text", kotlinx.serialization.json.JsonPrimitive(it)) }))) }
                        send(Frame.Text("""{"type":"done"}"""))
                    } catch (e: Exception) { stats.errors.incrementAndGet(); send(Frame.Text("""{"type":"error","error":"AI unavailable"}""")) }
                }
            } finally { stats.activeSockets.decrementAndGet() }
        }
    }
}
