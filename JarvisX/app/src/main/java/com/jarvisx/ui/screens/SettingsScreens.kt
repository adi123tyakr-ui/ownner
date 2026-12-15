package com.jarvisx.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarvisx.BuildConfig
import com.jarvisx.core.prefs.Settings
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX

@Composable
fun SettingsScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val s = hub.settings
    val rate by s.flow(Settings.TTS_RATE, 1f).collectAsState(1f)
    val pitch by s.flow(Settings.TTS_PITCH, 1f).collectAsState(1f)
    val voiceName by s.flow(Settings.TTS_VOICE, "").collectAsState("")
    val lang by s.flow(Settings.SPEECH_LANG, "en-IN").collectAsState("en-IN")
    val autoSpeak by s.flow(Settings.AUTO_SPEAK, true).collectAsState(true)
    val continuous by s.flow(Settings.CONTINUOUS, false).collectAsState(false)
    val listen by s.flow(Settings.LISTEN_SECONDS, 8).collectAsState(8)
    val persona by s.flow(Settings.PERSONA, "Jarvis").collectAsState("Jarvis")
    val custom by s.flow(Settings.CUSTOM_INSTR, "").collectAsState("")
    val timeout by s.flow(Settings.LOCK_TIMEOUT_S, 60).collectAsState(60)
    val bio by s.flow(Settings.BIOMETRIC, false).collectAsState(false)
    val idle by s.flow(Settings.SERVER_IDLE_MIN, 30).collectAsState(30)
    var voices by remember { mutableStateOf(emptyList<android.speech.tts.Voice>()) }
    var instr by remember(custom) { mutableStateOf(custom) }
    var changePin by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    val theme by s.flow(Settings.THEME, "system").collectAsState("system")
    val hindi by s.flow(Settings.HINDI_HELP, true).collectAsState(true)
    val remind by s.flow(Settings.REMIND_ON, false).collectAsState(false)
    val remindHour by s.flow(Settings.REMIND_HOUR, 19).collectAsState(19)
    var confirmDelete by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val notifPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) hub.say("Notifications are off, so reminders can't be shown. You can allow them in Android settings.")
    }
    val exporter = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) hub.launch {
            val ev = hub.db.learn().all()
            val csv = buildString { appendLine("day,kind,activity,correct,total,xp,seconds"); ev.forEach { appendLine("${it.day},${it.kind},${it.ref.replace(',', ' ')},${it.correct},${it.total},${it.xp},${it.seconds}") } }
            hub.exportText(uri, csv); hub.say("Exported ${ev.size} activities")
        }
    }
    LaunchedEffect(Unit) { hub.voice.initTts { voices = hub.voice.voices() } }
    Screen("Settings", back) {
        item { SectionTitle("Appearance") }
        item { JCard {
            Text("Theme", color = JX.Text)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("system" to "Follow system", "light" to "Light", "dark" to "Dark").forEach { (k, l) -> FilterChip(theme == k, { hub.launch { s.set(Settings.THEME, k) } }, { Text(l) }) } }
            Muted("App language: English. Hindi help appears inside lessons and the AI teacher.")
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Hindi explanations", color = JX.Text); Muted("Show Hindi meanings and grammar notes; the AI teacher may add short Hinglish tips.") }; Switch(hindi, { v -> hub.launch { s.set(Settings.HINDI_HELP, v) } }) }
        } }
        item { SectionTitle("Study reminders") }
        item { JCard {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Daily reminder", color = JX.Text); Muted("Only if you haven't studied that day. Off by default.") }
                Switch(remind, { v -> hub.launch { s.set(Settings.REMIND_ON, v); com.jarvisx.english.StudyReminderWorker.schedule(ctx, v, remindHour) }
                    if (v && android.os.Build.VERSION.SDK_INT >= 33) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) }
            if (remind) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(8, 13, 19, 21).forEach { h -> FilterChip(remindHour == h, { hub.launch { s.set(Settings.REMIND_HOUR, h); com.jarvisx.english.StudyReminderWorker.schedule(ctx, true, h) } }, { Text("%02d:00".format(h)) }) } }
        } }
        item { SectionTitle("Learning data") }
        item { JCard {
            Muted("All learning progress is stored encrypted on this phone. Nothing is uploaded.")
            GhostButton("Export progress (CSV)", Modifier.fillMaxWidth()) { exporter.launch("jarvisx-progress.csv") }
            GhostButton("Delete all learning data", Modifier.fillMaxWidth(), color = JX.Red) { confirmDelete = true }
            GhostButton("Manage AI models", Modifier.fillMaxWidth()) { go("models") }
        } }
        item { SectionTitle("Voice") }
        item { JCard {
            Muted("Speech speed %.1fx".format(rate)); Slider(rate, { v -> hub.launch { s.set(Settings.TTS_RATE, v) } }, valueRange = 0.5f..2f)
            Muted("Pitch %.1f (lower sounds deeper / more male)".format(pitch)); Slider(pitch, { v -> hub.launch { s.set(Settings.TTS_PITCH, v) } }, valueRange = 0.5f..1.6f)
            Text("Voice (${voices.size} offline voices on this phone)")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { FilterChip(voiceName.isEmpty(), { hub.launch { s.set(Settings.TTS_VOICE, "") } }, { Text("Default") }) }
            voices.take(12).forEach { v -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(voiceName == v.name, { hub.launch { s.set(Settings.TTS_VOICE, v.name) } }); Text("${v.locale.displayName} · ${v.name.takeLast(18)}") } }
            TextButton(onClick = { hub.launch { hub.voice.speak("Hello, I am Jarvis. नमस्ते!") } }) { Text("Test voice") }
            Text("Listening language")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("en-IN" to "English (India)", "en-US" to "English (US)", "hi-IN" to "Hindi").forEach { (c, l) -> FilterChip(lang == c, { hub.launch { s.set(Settings.SPEECH_LANG, c) } }, { Text(l) }) } }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Speak replies aloud", Modifier.weight(1f)); Switch(autoSpeak, { v -> hub.launch { s.set(Settings.AUTO_SPEAK, v) } }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Continuous conversation"); Muted("Listens again after each reply while the Jarvis screen is open. Uses more battery.") }; Switch(continuous, { v -> hub.launch { s.set(Settings.CONTINUOUS, v) } }) }
            Muted("Max listening time: $listen s"); Slider(listen.toFloat(), { v -> hub.launch { s.set(Settings.LISTEN_SECONDS, v.toInt()) } }, valueRange = 3f..15f)
        } }
        item { SectionTitle("Personality") }
        item { JCard {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { hub.assistant.personas.keys.forEach { p -> FilterChip(persona == p, { hub.launch { s.set(Settings.PERSONA, p) } }, { Text(p) }) } }
            OutlinedTextField(instr, { instr = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Custom instructions") }, minLines = 2)
            TextButton(onClick = { hub.launch { s.set(Settings.CUSTOM_INSTR, instr); hub.say("Saved") } }) { Text("Save instructions") }
        } }
        item { SectionTitle("Security") }
        item { JCard {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Fingerprint / face unlock", Modifier.weight(1f)); Switch(bio, { v -> if (!hub.auth.biometricAvailable()) hub.say("No strong biometric enrolled on this phone") else hub.launch { s.set(Settings.BIOMETRIC, v) } }) }
            Text("Auto-lock after")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(30 to "30 s", 60 to "1 min", 300 to "5 min", 900 to "15 min").forEach { (v, l) -> FilterChip(timeout == v, { hub.launch { s.set(Settings.LOCK_TIMEOUT_S, v); hub.log.log("security", "Auto-lock set to $l") } }, { Text(l) }) } }
            GhostButton("Change PIN", Modifier.fillMaxWidth()) { if (hub.auth.recentlyAuthenticated()) changePin = true else hub.auth.lock() }
            GhostButton("Access Control Center", Modifier.fillMaxWidth()) { go("access") }
        } }
        item { SectionTitle("Server") }
        item { JCard {
            Text("Stop idle server after"); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(10, 30, 60, 0).forEach { v -> FilterChip(idle == v, { hub.launch { s.set(Settings.SERVER_IDLE_MIN, v) } }, { Text(if (v == 0) "Never" else "$v min") }) } }
            Muted("Daily XP target is set in Profile.")
        } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GhostButton("Activity log", Modifier.weight(1f)) { go("logs/all") }; GhostButton("About", Modifier.weight(1f)) { go("about") } } }
    }
    if (confirmDelete) ConfirmDialog("Delete learning data?", "XP, streaks, lesson results, vocabulary progress and the mistake notebook will be deleted. Chats and other Jarvis data are kept.", "Delete", danger = true, onDismiss = { confirmDelete = false }) {
        confirmDelete = false; hub.launch { hub.learning.clearLearningData(); hub.say("Learning data deleted") }
    }
    if (changePin) AlertDialog(onDismissRequest = { changePin = false }, containerColor = JX.Card, title = { Text("New PIN") },
        text = { OutlinedTextField(newPin, { if (it.all(Char::isDigit) && it.length <= 12) newPin = it }, label = { Text("4-12 digits") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()) },
        confirmButton = { TextButton(onClick = { val p = newPin; newPin = ""; changePin = false; hub.launch { hub.auth.setPin(p.toCharArray()); hub.say("PIN changed") } }, enabled = newPin.length >= 4) { Text("Save") } },
        dismissButton = { TextButton(onClick = { changePin = false; newPin = "" }) { Text("Cancel") } })
}

@Composable
fun AboutScreen(hub: Hub, back: () -> Unit) {
    Screen("About & diagnostics", back) {
        item { JCard {
            Text("Jarvis X ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
            KV("Build", if (BuildConfig.DEBUG) "Debug" else "Release"); KV("Native AI engine", if (com.jarvisx.ai.LlamaNative.available) "llama.cpp loaded" else null)
            KV("Signer", hub.security.signerSha256()?.take(24)?.plus("…"))
            KV("Android", "${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})"); KV("Device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        } }
        item { JCard {
            Text("What works offline", style = MaterialTheme.typography.titleMedium)
            Muted("AI chat (after a model is installed), English grammar checker, lessons, quizzes, vocabulary, vault, files, backups, phone commands. Speech works offline when the phone's offline speech pack is installed.")
            Text("Needs internet", style = MaterialTheme.typography.titleMedium)
            Muted("Model downloads, web search (opens your browser), navigation maps.")
        } }
        item { JCard {
            Text("Known limits", style = MaterialTheme.typography.titleMedium)
            Muted("• No always-on \"Hey Jarvis\" wake word yet: Android limits background microphone use; tap the mic or use continuous mode.\n• LAN server uses HTTP, not HTTPS.\n• Pronunciation practice checks whether a word was recognised, not your accent.\n• Speakerphone and call audio control need the default dialer role.\n• Security checks are best effort; no app can guarantee a phone is safe.")
        } }
        item { Muted("Open-source components: llama.cpp (MIT), SQLCipher (BSD), Ktor (Apache 2.0), AndroidX (Apache 2.0). Models keep their own licences (Qwen: Apache 2.0, Gemma: Gemma Terms of Use).") }
    }
}
