package com.jarvisx.ai

import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.asCoroutineDispatcher

sealed interface LlmState {
    data object NoModel : LlmState
    data object NativeMissing : LlmState
    data class Loading(val name: String) : LlmState
    data class Ready(val name: String, val desc: String) : LlmState
    data class Generating(val name: String, val tokens: Int) : LlmState
    data class Error(val message: String) : LlmState
}

data class Turn(val role: String, val text: String)

/** Abstraction so the English tutor, server and tests can use any text generator. */
interface TextGenerator {
    val state: StateFlow<LlmState>
    fun generate(turns: List<Turn>): Flow<String>
    fun stop()
}

@Singleton
class LlmEngine @Inject constructor(
    private val models: ModelManager,
    private val settings: Settings,
    private val log: ActivityLog,
) : TextGenerator {
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "llm").apply { priority = Thread.NORM_PRIORITY - 1 } }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val _state = MutableStateFlow<LlmState>(if (LlamaNative.available) LlmState.NoModel else LlmState.NativeMissing)
    override val state: StateFlow<LlmState> = _state
    private var loadedPath: String? = null
    private var lastUsed = 0L

    init {
        // Free RAM when the model has been idle for 10 minutes.
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                if (loadedPath != null && _state.value is LlmState.Ready && System.currentTimeMillis() - lastUsed > 600_000) unload("idle for 10 minutes")
            }
        }
    }

    suspend fun load(file: File): Result<Unit> = mutex.withLock {
        if (!LlamaNative.available) return Result.failure(IllegalStateException("Native AI library missing in this build"))
        val needMb = file.length() / 1_048_576 + 300
        val avail = models.availRamMb()
        if (avail < needMb) {
            val msg = "Not enough free memory: model needs ~$needMb MB, $avail MB free. Close apps or pick a smaller model."
            _state.value = LlmState.Error(msg); return Result.failure(IllegalStateException(msg))
        }
        _state.value = LlmState.Loading(file.name)
        val ctx = settings.get(Settings.CTX, 2048)
        val threads = settings.get(Settings.THREADS, (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6))
        val err = withContext(dispatcher) {
            try { LlamaNative.load(file.path, ctx, threads, settings.get(Settings.TEMP, 0.7f), settings.get(Settings.MAX_TOKENS, 384)) }
            catch (e: OutOfMemoryError) { "Out of memory" }
        }
        if (err.isNotEmpty()) { loadedPath = null; _state.value = LlmState.Error(err); log.log("ai", "Model load failed: $err", false); return Result.failure(IllegalStateException(err)) }
        loadedPath = file.path; lastUsed = System.currentTimeMillis()
        settings.set(Settings.ACTIVE_MODEL, file.path)
        _state.value = LlmState.Ready(file.name, withContext(dispatcher) { LlamaNative.describe() })
        log.log("ai", "Model loaded: ${file.name}")
        Result.success(Unit)
    }

    suspend fun loadActiveIfAny() {
        if (loadedPath != null) return
        val p = settings.get(Settings.ACTIVE_MODEL, "")
        if (p.isNotEmpty() && File(p).exists()) load(File(p))
    }

    suspend fun unload(reason: String = "user") = mutex.withLock {
        if (loadedPath == null) return@withLock
        withContext(dispatcher) { LlamaNative.unload() }
        loadedPath = null
        _state.value = LlmState.NoModel
        log.log("ai", "Model unloaded ($reason)")
    }

    fun onLowMemory() { scope.launch { unload("system low memory") } }

    override fun stop() = LlamaNative.stop()

    override fun generate(turns: List<Turn>): Flow<String> = callbackFlow {
        val st = _state.value
        if (st !is LlmState.Ready) { close(IllegalStateException(when (st) { is LlmState.NativeMissing -> "Native AI library missing"; else -> "No AI model loaded. Open Models to install one." })); return@callbackFlow }
        mutex.withLock {
            lastUsed = System.currentTimeMillis()
            var n = 0
            _state.value = LlmState.Generating(st.name, 0)
            val roles = turns.map { it.role }.toTypedArray()
            val texts = turns.map { it.text }.toTypedArray()
            val err = LlamaNative.chat(roles, texts) { piece ->
                n++
                _state.value = LlmState.Generating(st.name, n)
                trySend(piece).isSuccess
            }
            _state.value = LlmState.Ready(st.name, st.desc)
            lastUsed = System.currentTimeMillis()
            if (err.isNotEmpty()) close(IllegalStateException(err)) else close()
        }
        awaitClose { }
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED).flowOn(dispatcher)
}
