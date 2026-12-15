package com.jarvisx.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.jarvisx.core.db.VocabProgress
import com.jarvisx.core.prefs.Settings
import com.jarvisx.english.*
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import com.jarvisx.voice.MicState
import java.time.LocalDate

@Composable
fun CorrectionCard(r: GrammarResult) {
    JCard {
        if (!r.hasErrors) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.CheckCircle, null, tint = JX.Green); Spacer(Modifier.width(8.dp)); Text("Looks correct!", color = JX.Green) } }
        else {
            Text("Your sentence", color = JX.Muted, style = MaterialTheme.typography.labelSmall)
            Text(r.original, textDecoration = TextDecoration.LineThrough, color = JX.Red.copy(alpha = 0.9f))
            Text("Correct sentence", color = JX.Muted, style = MaterialTheme.typography.labelSmall)
            Text(r.corrected, color = JX.Green, fontWeight = FontWeight.SemiBold)
            r.issues.filter { it.wrong.isNotEmpty() || it.category == "Punctuation" }.distinctBy { it.explanation }.forEach { i ->
                Text("• ${i.category}: ${i.explanation}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (r.alternatives.isNotEmpty()) { Text("More natural", color = JX.Muted, style = MaterialTheme.typography.labelSmall); r.alternatives.forEach { Text("“$it”") } }
    }
}

private data class ChatLine(val role: String, val text: String, val correction: GrammarResult? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnglishChatScreen(hub: Hub, modeId: String, back: () -> Unit) {
    val mode = remember(modeId) { Modes.of(modeId) }
    val roleplay = Modes.isRoleplay(modeId)
    val rp = Curriculum.roleplays.firstOrNull { it.id == modeId }
    val conv = "english:${mode.id}"
    val lines = remember { mutableStateListOf<ChatLine>() }
    val mic by hub.voice.state.collectAsState()
    val partial by hub.voice.partial.collectAsState()
    val hindi by hub.settings.flow(Settings.HINDI_HELP, true).collectAsState(true)
    var input by remember { mutableStateOf("") }
    var streaming by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<List<GrammarResult>?>(null) }
    val session = remember { mutableStateListOf<GrammarResult>() }
    val start = remember { System.currentTimeMillis() }
    val list = rememberLazyListState()
    fun say(t: String) { if (!muted) hub.launch { hub.voice.speak(t, "en-US") } }
    LaunchedEffect(conv) {
        val old = hub.db.chat().last(conv, 30).asReversed()
        if (old.isEmpty()) lines += ChatLine("assistant", mode.opener) else { lines += ChatLine("note", "Continuing your previous conversation"); old.forEach { lines += ChatLine(it.role, it.text) } }
        hub.voice.initTts { if (old.isEmpty()) say(mode.opener) }
    }
    LaunchedEffect(lines.size, streaming) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.size) }
    DisposableEffect(Unit) { onDispose {
        hub.voice.stopListening(); hub.voice.stopSpeaking()
        val n = session.size
        if (n > 0) hub.launch { hub.learning.record(if (roleplay) "roleplay" else "chat", mode.id, session.count { !it.hasErrors }, n, ((System.currentTimeMillis() - start) / 1000).toInt()) }
    } }

    fun submit(text: String, conf: Float?) {
        if (text.isBlank() || busy) return
        busy = true; lines += ChatLine("user", text)
        hub.launch {
            try {
                hub.tutor.turn(mode, text, conf).collect { ev ->
                    when (ev) {
                        is TutorEvent.Correction -> { session += ev.result; if (ev.result.hasErrors) lines += ChatLine("correction", "", ev.result) }
                        is TutorEvent.AskRepeat -> { val m = "Sorry, I'm not sure I heard you correctly (\"${ev.heard}\"). Could you say that again a little slower?"; lines += ChatLine("assistant", m); say(m) }
                        is TutorEvent.Token -> streaming += ev.text
                        is TutorEvent.Reply -> { streaming = ""; lines += ChatLine("assistant", ev.text); say(ev.text) }
                        is TutorEvent.NoModel -> { lines += ChatLine("assistant", ev.fallback) }
                        is TutorEvent.Failed -> { streaming = ""; lines += ChatLine("assistant", "AI error: ${ev.message}") }
                    }
                }
            } finally { busy = false }
        }
    }
    val startMic = rememberMicStarter(hub) { hub.voice.stopSpeaking(); hub.voice.listen("en-IN", 15, { h -> if (h != null) submit(h.text, h.confidence ?: 0.8f) }, { hub.say(it) }) }

    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(title = { Column { Text(mode.title, color = JX.Text); Text(if (roleplay) "Roleplay · AI teacher" else "AI English teacher", style = MaterialTheme.typography.labelSmall, color = JX.Text2) } },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { muted = !muted; if (muted) hub.voice.stopSpeaking() }) { Icon(if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, if (muted) "Unmute voice" else "Pause voice") }
                IconButton(onClick = { hub.launch { hub.settings.set(Settings.HINDI_HELP, !hindi) } }) { Text(if (hindi) "हि" else "EN", color = if (hindi) JX.Primary else JX.Text2, fontWeight = FontWeight.Bold) }
                IconButton(onClick = { confirmClear = true }) { Icon(Icons.Default.DeleteSweep, "Clear conversation") }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = JX.Text, navigationIconContentColor = JX.Text, actionIconContentColor = JX.Text))
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            if (rp != null) Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rp.phrases.forEach { ph -> AssistChip(onClick = { input = ph }, label = { Text(ph, maxLines = 1, style = MaterialTheme.typography.labelSmall) }) }
            }
            LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lines) { l ->
                    when {
                        l.correction != null -> Column {
                            CorrectionCard(l.correction)
                            Text("Now try saying: “${l.correction.corrected}”", color = JX.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                            Row {
                                TextButton(onClick = { hub.speak(l.correction.corrected) }) { Icon(Icons.Default.VolumeUp, null); Spacer(Modifier.width(6.dp)); Text("Listen") }
                                TextButton(onClick = { startMic() }) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(6.dp)); Text("Say it") }
                            }
                        }
                        l.role == "note" -> Muted(l.text, Modifier.fillMaxWidth().padding(4.dp))
                        l.role == "assistant" -> Column { Bubble(l.role, l.text); IconButton(onClick = { hub.speak(l.text) }, Modifier.size(32.dp)) { Icon(Icons.Default.Replay, "Replay", tint = JX.Text2, modifier = Modifier.size(18.dp)) } }
                        else -> Bubble(l.role, l.text)
                    }
                }
                if (streaming.isNotEmpty()) item { Bubble("assistant", streaming) }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                MicStatus(mic); Spacer(Modifier.width(8.dp)); if (mic == MicState.LISTENING) Muted(partial, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                if (session.isNotEmpty()) TextButton(onClick = { report = session.toList() }) { Text(if (roleplay) "End & feedback" else "Session feedback") }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Type or tap the mic") }, shape = RoundedCornerShape(16.dp), maxLines = 3)
                Spacer(Modifier.width(8.dp))
                if (input.isBlank()) FilledIconButton(onClick = { if (mic == MicState.LISTENING) hub.voice.stopListening() else startMic() }, Modifier.size(52.dp)) { Icon(if (mic == MicState.LISTENING) Icons.Default.Stop else Icons.Default.Mic, if (mic == MicState.LISTENING) "Stop listening" else "Speak") }
                else FilledIconButton(onClick = { submit(input, null); input = "" }, Modifier.size(52.dp), enabled = !busy) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            }
        }
    }
    if (confirmClear) ConfirmDialog("Clear this conversation?", "Messages in this practice topic will be deleted. Your progress and mistake notebook are kept.", "Clear", danger = true, onDismiss = { confirmClear = false }) {
        confirmClear = false; hub.launch { hub.db.chat().clear(conv) }; lines.clear(); lines += ChatLine("assistant", mode.opener); session.clear()
    }
    report?.let { r ->
        val bad = r.filter { it.hasErrors }
        AlertDialog(onDismissRequest = { report = null }, containerColor = JX.Card,
            title = { Text(if (roleplay) "Roleplay feedback" else "Session feedback", color = JX.Text) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You sent ${r.size} sentence(s); ${r.size - bad.size} had no rule-based mistakes.", color = JX.Text)
                if (bad.isNotEmpty()) { Text("Fix these", color = JX.Text2, style = MaterialTheme.typography.labelSmall); bad.take(6).forEach { Text("• ${it.original} → ${it.corrected}", color = JX.Text) } }
                if (rp != null) { Text("Useful phrases to try next time", color = JX.Text2, style = MaterialTheme.typography.labelSmall); rp.phrases.forEach { Text("• $it", color = JX.Text) } }
                Text(if (bad.isEmpty()) "Great work! Try longer sentences next time." else "Mistakes were saved to your notebook for practice.", color = JX.Text2)
                Muted("Feedback uses the offline grammar checker; it can miss some mistakes.")
            } },
            confirmButton = { TextButton(onClick = { report = null; if (roleplay) back() }) { Text(if (roleplay) "Finish" else "OK") } },
            dismissButton = { if (roleplay) TextButton(onClick = { report = null }) { Text("Keep talking") } })
    }
}

@Composable
fun GrammarScreen(hub: Hub, back: () -> Unit, initial: String?) {
    var text by remember { mutableStateOf(initial ?: "") }
    var result by remember { mutableStateOf<GrammarResult?>(null) }
    var ai by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    LaunchedEffect(initial) { if (!initial.isNullOrBlank()) result = GrammarChecker.check(initial) }
    Screen("Grammar check", back) {
        item {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Write a sentence") }, minLines = 3, shape = RoundedCornerShape(16.dp))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Check", Modifier.weight(1f), enabled = text.isNotBlank()) {
                    val r = GrammarChecker.check(text); result = r; ai = ""
                    hub.launch { r.issues.filter { it.category !in setOf("Punctuation", "Capitalisation") }.forEach { i -> hub.db.english().addMistake(com.jarvisx.core.db.Mistake(wrong = i.wrong, right = i.right, rule = i.explanation, category = i.category)) } }
                }
                GhostButton("AI explain", Modifier.weight(1f), enabled = text.isNotBlank() && !aiBusy) {
                    ai = ""; aiBusy = true
                    hub.launch { try { hub.tutor.explain(text).collect { ai += it }; if (ai.isEmpty()) ai = "Install and load an AI model (Models) for detailed explanations. The offline checker above still works." } finally { aiBusy = false } }
                }
            }
        }
        result?.let { r -> item { CorrectionCard(r) } }
        if (ai.isNotEmpty() || aiBusy) item { JCard { Text("AI teacher", color = JX.Cyan, style = MaterialTheme.typography.labelSmall); Text(ai.ifEmpty { "Thinking…" }) } }
        if (text.isNotBlank()) item {
            JCard {
                Text("Formal", color = JX.Muted, style = MaterialTheme.typography.labelSmall); Text(GrammarChecker.toFormal(result?.corrected ?: text))
                Text("Informal", color = JX.Muted, style = MaterialTheme.typography.labelSmall); Text(GrammarChecker.toInformal(result?.corrected ?: text))
            }
        }
        item { Muted("The offline checker covers common learner mistakes (tenses, agreement, articles, prepositions, spelling, questions). It can miss errors; the AI model gives wider feedback.") }
    }
}
