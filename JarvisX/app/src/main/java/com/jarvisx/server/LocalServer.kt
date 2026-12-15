package com.jarvisx.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.jarvisx.ai.LlmEngine
import com.jarvisx.ai.Turn
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import com.jarvisx.core.security.PasswordCrypto
import com.jarvisx.core.security.hex
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject
import javax.inject.Singleton

data class ServerState(
    val running: Boolean = false, val lan: Boolean = false, val port: Int = 0, val addresses: List<String> = emptyList(),
    val token: String = "", val startedAt: Long = 0, val error: String? = null,
)

@Singleton
class LocalServer @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val llm: LlmEngine,
    private val settings: Settings,
    private val log: ActivityLog,
) {
    private val _state = MutableStateFlow(ServerState())
    val state: StateFlow<ServerState> = _state
    var stats = ServerStats(); private set
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var idleJob: Job? = null

    private val backend = object : ServerBackend {
        override fun chat(message: String): Flow<String> =
            llm.generate(listOf(Turn("system", "You are Jarvis, a helpful assistant. Answer briefly. You cannot perform phone actions from the server API."), Turn("user", message)))
        override fun status() = mapOf(
            "app" to "Jarvis X", "model" to llm.state.value.toString().take(120),
            "uptime_s" to ((System.currentTimeMillis() - stats.startedAt) / 1000).toString(),
            "requests" to stats.requests.get().toString(), "errors" to stats.errors.get().toString(),
        )
        override fun securityEvent(text: String) = log.log("security", text, ok = false)
    }

    fun lanAddresses(): List<String> = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { it.hostAddress!! }

    suspend fun start(lan: Boolean): Result<Unit> {
        if (_state.value.running) return Result.success(Unit)
        if (lan && !settings.isCapEnabled(Capability.LAN)) return Result.failure(IllegalStateException("LAN access is off in the Access Control Center"))
        val port = settings.get(Settings.SERVER_PORT, 8765)
        val token = PasswordCrypto.randomBytes(24).hex()
        stats = ServerStats()
        return try {
            val e = embeddedServer(CIO, port = port, host = if (lan) "0.0.0.0" else "127.0.0.1") { jarvisServer(token, backend, stats) }
            withContext(Dispatchers.IO) { e.start(wait = false) }
            engine = e
            _state.value = ServerState(true, lan, port, if (lan) lanAddresses() else listOf("127.0.0.1"), token, System.currentTimeMillis())
            log.log("server", "Server started on ${if (lan) "local network" else "localhost only"}:$port")
            watchIdle()
            Result.success(Unit)
        } catch (e: Exception) {
            _state.value = ServerState(error = e.message)
            log.log("server", "Server failed to start: ${e.message}", false)
            Result.failure(e)
        }
    }

    private fun watchIdle() {
        idleJob?.cancel()
        idleJob = scope.launch {
            var last = stats.requests.get(); var lastChange = System.currentTimeMillis()
            while (isActive) {
                delay(30_000)
                val n = stats.requests.get()
                if (n != last || stats.activeSockets.get() > 0) { last = n; lastChange = System.currentTimeMillis() }
                val idleMin = settings.get(Settings.SERVER_IDLE_MIN, 30)
                if (idleMin > 0 && System.currentTimeMillis() - lastChange > idleMin * 60_000L) { stop("idle for $idleMin min"); ctx.stopService(Intent(ctx, ServerService::class.java)) }
            }
        }
    }

    fun stop(reason: String = "user") {
        idleJob?.cancel()
        engine?.stop(500, 2000)
        engine = null
        if (_state.value.running) log.log("server", "Server stopped ($reason)")
        _state.value = ServerState()
    }

    /** Revokes all access by rotating the token (connected sockets are closed by restarting). */
    suspend fun revokeSessions() { val lan = _state.value.lan; stop("sessions revoked"); start(lan); log.log("security", "Server token rotated, all sessions revoked") }
}

@AndroidEntryPoint
class ServerService : Service() {
    @Inject lateinit var server: LocalServer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") { server.stop(); stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("server", "Local server", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, ServerService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "server").setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("Jarvis local server is running")
            .setContentText(if (intent?.getBooleanExtra("lan", false) == true) "Visible on your local network" else "Only apps on this phone can connect")
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).setOngoing(true).build()
        startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        val lan = intent?.getBooleanExtra("lan", false) ?: false
        scope.launch { if (server.start(lan).isFailure) stopSelf() }
        return START_NOT_STICKY
    }

    override fun onDestroy() { server.stop("service ended"); scope.cancel(); super.onDestroy() }
    override fun onBind(i: Intent?): IBinder? = null
}
