package com.jarvisx.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.jarvisx.ai.AssistantEvent
import com.jarvisx.core.db.ChatMessage
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import com.jarvisx.tools.ToolCall
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import com.jarvisx.voice.MicState

@Composable
fun Bubble(role: String, text: String) {
    val me = role == "user"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (me) Arrangement.End else Arrangement.Start) {
        Box(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp, 18.dp, if (me) 4.dp else 18.dp, if (me) 18.dp else 4.dp))
            .background(if (me) JX.Blue.copy(alpha = 0.35f) else JX.Card2).padding(12.dp)) { Text(text, style = MaterialTheme.typography.bodyLarge, color = JX.Text) }
    }
}

@Composable
fun MicStatus(state: MicState) {
    val (label, color) = when (state) {
        MicState.OFF -> "Microphone off" to JX.Muted; MicState.LISTENING -> "● Listening" to JX.Red
        MicState.PROCESSING -> "Processing speech…" to JX.Amber; MicState.SPEAKING -> "Speaking" to JX.Cyan
    }
    Pill(label, color)
}

/** Ask for RECORD_AUDIO only when the user taps the mic, and only if the Microphone switch is on. */
@Composable
fun rememberMicStarter(hub: Hub, start: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) start() else hub.say("Microphone permission denied") }
    return {
        hub.launch {
            if (!hub.settings.isCapEnabled(Capability.MICROPHONE)) { hub.say("Microphone access is off. Turn it on in Access Control."); return@launch }
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start() else launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(hub: Hub, back: () -> Unit) {
    val msgs by hub.db.chat().flow(hub.assistant.conversation).collectAsState(emptyList())
    val mic by hub.voice.state.collectAsState()
    val partial by hub.voice.partial.collectAsState()
    val level by hub.voice.level.collectAsState()
    val llm by hub.llm.state.collectAsState()
    var input by remember { mutableStateOf("") }
    var streaming by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<ToolCall, String>?>(null) }
    var clearAsk by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { hub.voice.initTts() }
    LaunchedEffect(msgs.size, streaming) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size) }

    lateinit var listenNow: () -> Unit
    fun handle(ev: AssistantEvent) {
        when (ev) {
            is AssistantEvent.Token -> streaming += ev.text
            is AssistantEvent.Reply -> { streaming = ""; hub.launch { if (hub.settings.get(Settings.AUTO_SPEAK, true)) hub.voice.speak(ev.text) } }
            is AssistantEvent.Error -> { streaming = ""; hub.launch { if (hub.settings.get(Settings.AUTO_SPEAK, true)) hub.voice.speak(ev.text) } }
            is AssistantEvent.Confirm -> { streaming = ""; confirm = ev.call to ev.prompt; hub.launch { hub.voice.speak(ev.prompt.lines().first()) } }
        }
    }
    fun send(text: String) {
        if (text.isBlank() || busy) return
        busy = true; streaming = ""
        hub.launch { try { hub.assistant.send(text.trim()).collect { handle(it) } } finally { busy = false } }
    }
    val startMic = rememberMicStarter(hub) {
        hub.launch {
            val lang = hub.settings.get(Settings.SPEECH_LANG, "en-IN")
            hub.voice.listen(lang, hub.settings.get(Settings.LISTEN_SECONDS, 8), { heard -> if (heard != null) send(heard.text) }, { hub.say(it) })
        }
    }
    listenNow = startMic
    // Continuous conversation: listen again after Jarvis finishes speaking (only while this screen is open).
    DisposableEffect(Unit) {
        hub.voice.onSpeechDone = { hub.launch { if (hub.settings.get(Settings.CONTINUOUS, false)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { listenNow() } } }
        onDispose { hub.voice.onSpeechDone = null; hub.voice.stopListening(); hub.voice.stopSpeaking() }
    }

    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(title = { Column { Text("Jarvis"); Text(llmLabel(llm), style = MaterialTheme.typography.labelSmall, color = JX.Muted) } },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                if (busy) IconButton(onClick = { hub.llm.stop() }) { Icon(Icons.Default.StopCircle, "Stop generating", tint = JX.Red) }
                IconButton(onClick = { clearAsk = true }) { Icon(Icons.Default.DeleteSweep, "Clear conversation") }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (msgs.isEmpty()) item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Orb(140.dp, active = mic == MicState.LISTENING, level = level)
                        Muted("Try: \"What's my battery?\", \"Set an alarm for 6:30 am\", \"Remind me to drink water in 30 minutes\", or just chat.")
                    }
                }
                items(msgs, key = { it.id }) { Bubble(it.role, it.text) }
                if (streaming.isNotEmpty()) item { Bubble("assistant", streaming) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                MicStatus(mic); Spacer(Modifier.width(8.dp)); if (partial.isNotEmpty() && mic == MicState.LISTENING) Muted(partial)
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Message Jarvis") }, maxLines = 4, shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.width(8.dp))
                if (input.isBlank()) FilledIconButton(onClick = { if (mic == MicState.LISTENING) hub.voice.stopListening() else startMic() }, Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (mic == MicState.LISTENING) JX.Red else JX.Cyan)) {
                    Icon(if (mic == MicState.LISTENING) Icons.Default.Stop else Icons.Default.Mic, if (mic == MicState.LISTENING) "Stop listening" else "Speak", tint = JX.Navy)
                } else FilledIconButton(onClick = { send(input); input = "" }, Modifier.size(52.dp), enabled = !busy) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            }
        }
    }
    confirm?.let { (call, prompt) ->
        ConfirmDialog("Please confirm", prompt, "Yes, do it", danger = true, onDismiss = { confirm = null; hub.log.log("tool", "User declined ${call.name}") }) {
            confirm = null; hub.launch { hub.assistant.runTool(call, confirmed = true).collect { handle(it) } }
        }
    }
    if (clearAsk) ConfirmDialog("Clear conversation?", "This deletes this chat from the phone.", "Delete", true, { clearAsk = false }) { clearAsk = false; hub.launch { hub.db.chat().clear(hub.assistant.conversation) } }
}
