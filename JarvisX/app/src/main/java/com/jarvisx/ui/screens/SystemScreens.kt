package com.jarvisx.ui.screens

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as SysSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jarvisx.ai.*
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import com.jarvisx.core.security.SecurityCheck
import com.jarvisx.server.ServerService
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
fun ModelsScreen(hub: Hub, back: () -> Unit) {
    val state by hub.llm.state.collectAsState()
    val downloads by hub.models.downloads.collectAsState()
    var installed by remember { mutableStateOf(hub.models.installed()) }
    var ask by remember { mutableStateOf<Pair<ModelSpec, Long>?>(null) }
    var del by remember { mutableStateOf<InstalledModel?>(null) }
    var discarded by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) hub.launch {
            hub.say("Importing model…")
            val name = androidx.documentfile.provider.DocumentFile.fromSingleUri(ctx, uri)?.name ?: "imported.gguf"
            hub.models.importModel(uri, name).onSuccess { hub.say("Model imported") }.onFailure { hub.say(it.message ?: "Import failed") }
            installed = hub.models.installed()
        }
    }
    LaunchedEffect(downloads.values.count { it.finished }) { installed = runCatching { hub.models.installed() }.getOrDefault(emptyList()) }
    Screen("AI Models", back) {
        item {
            JCard {
                Text("Engine", style = MaterialTheme.typography.titleMedium)
                KV("Status", llmLabel(state))
                KV("Phone RAM", "${hub.models.availRamMb()} MB free of ${hub.models.totalRamMb()} MB")
                KV("Free storage", "${hub.models.freeStorageMb()} MB")
                KV("Recommended", hub.models.recommended().name)
                if (state is LlmState.Ready) GhostButton("Unload model (free memory)", Modifier.fillMaxWidth()) { hub.launch { hub.llm.unload() } }
            }
        }
        item { SectionTitle("Installed") }
        if (installed.isEmpty()) item { EmptyState(Icons.Default.Memory, "No model installed", "Download one below (Wi-Fi recommended) or import a .gguf file.") }
        items(installed) { m ->
            JCard {
                Text(m.file.name, style = MaterialTheme.typography.titleMedium)
                Muted("${m.sizeMb} MB · SHA-256 ${m.sha256?.take(16) ?: "unknown"}…")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Load", Modifier.weight(1f), enabled = state !is LlmState.Loading && state !is LlmState.Generating) { hub.launch { hub.llm.load(m.file).onFailure { hub.say(it.message ?: "Load failed") } } }
                    GhostButton("Verify", Modifier.weight(1f)) { hub.launch { hub.say("Checking file integrity…"); hub.say(if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { hub.models.verify(m) }) "File is intact" else "File changed or damaged: delete and download again") } }
                    IconButton(onClick = { del = m }) { Icon(Icons.Default.Delete, "Delete", tint = JX.Red) }
                }
            }
        }
        item { SectionTitle("Download (needs internet)") }
        items(ModelCatalog.models) { s ->
            val fits = s.minRamMb <= hub.models.totalRamMb()
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(s.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)); Pill(s.profile, if (fits) JX.Green else JX.Amber) }
                Muted("${s.note}\n≈${s.approxMb} MB download · needs ~${s.minRamMb / 1000} GB RAM" + if (!fits) " · may be too big for this phone" else "")
                val d = downloads[s.id]
                if (d != null && d.active) {
                    if (d.total > 0) {
                        LinearProgressIndicator(progress = { d.done.toFloat() / d.total }, Modifier.fillMaxWidth(), color = JX.Cyan, trackColor = JX.Line)
                        Muted("${d.done * 100 / d.total}% · ${d.done / 1_048_576} / ${d.total / 1_048_576} MB")
                        Muted(com.jarvisx.ai.DownloadText.rate(d.done, d.total, d.speed))
                    } else { LinearProgressIndicator(Modifier.fillMaxWidth(), color = JX.Cyan, trackColor = JX.Line); Muted("Connecting…") }
                    GhostButton(if (d.stopping) "Pausing…" else "Pause", Modifier.fillMaxWidth(), enabled = !d.stopping) { hub.models.pause(s.id) }
                } else {
                    d?.error?.let { Text(it, color = JX.Red) }
                    val have = hub.models.fileFor(s).exists()
                    val part = if (have || discarded < 0) 0L else hub.models.partialBytes(s)
                    GhostButton(if (have) "Installed" else if (part > 0) "Resume (${part / 1_048_576} MB done)" else "Download", Modifier.fillMaxWidth(), enabled = !have) {
                        hub.launch {
                            if (!hub.settings.isCapEnabled(Capability.INTERNET)) { hub.say("Internet access is off in Access Control"); return@launch }
                            hub.say("Checking size…")
                            runCatching { hub.models.remoteSize(s) }.onSuccess { ask = s to it }.onFailure { hub.say(it.message ?: "Could not reach the server") }
                        }
                    }
                    if (part > 0) TextButton(onClick = { hub.models.discard(s); discarded++ }) { Text("Delete partial file", color = JX.Red) }
                }
            }
        }
        item { GhostButton("Import .gguf file from phone", Modifier.fillMaxWidth()) { picker.launch(arrayOf("application/octet-stream", "*/*")) } }
        item {
            JCard {
                Text("Generation settings", style = MaterialTheme.typography.titleMedium)
                val temp by hub.settings.flow(Settings.TEMP, 0.7f).collectAsState(0.7f)
                val ctxSize by hub.settings.flow(Settings.CTX, 2048).collectAsState(2048)
                val threads by hub.settings.flow(Settings.THREADS, (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6)).collectAsState(4)
                val maxTok by hub.settings.flow(Settings.MAX_TOKENS, 384).collectAsState(384)
                Muted("Creativity (temperature): %.2f".format(temp)); Slider(temp, { v -> hub.launch { hub.settings.set(Settings.TEMP, v) } }, valueRange = 0.1f..1.2f)
                Muted("Context: $ctxSize tokens (more = remembers longer, uses more RAM)"); Slider(ctxSize.toFloat(), { v -> hub.launch { hub.settings.set(Settings.CTX, (v / 512).toInt() * 512) } }, valueRange = 1024f..4096f, steps = 5)
                Muted("CPU threads: $threads"); Slider(threads.toFloat(), { v -> hub.launch { hub.settings.set(Settings.THREADS, v.toInt()) } }, valueRange = 1f..Runtime.getRuntime().availableProcessors().toFloat(), steps = Runtime.getRuntime().availableProcessors() - 2)
                Muted("Max reply length: $maxTok tokens"); Slider(maxTok.toFloat(), { v -> hub.launch { hub.settings.set(Settings.MAX_TOKENS, v.toInt()) } }, valueRange = 64f..1024f)
                Muted("Changes apply the next time a model is loaded.")
            }
        }
    }
    ask?.let { (s, size) ->
        val mb = size / 1_048_576
        val mobile = ctx.getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered
        ConfirmDialog("Download ${s.name}?", "Size: $mb MB from huggingface.co (official ${if (s.id.startsWith("gemma")) "ggml-org/Google" else "Qwen"} repository).\nFree storage: ${hub.models.freeStorageMb()} MB.\n${if (mobile) "WARNING: you are on mobile data or a metered network, so charges may apply." else "You are on an unmetered network."} The file is checked (GGUF format + SHA-256) after download.", "Download", onDismiss = { ask = null }) {
            ask = null; hub.models.start(s)
        }
    }
    del?.let { m -> ConfirmDialog("Delete ${m.file.name}?", "Frees ${m.sizeMb} MB.", "Delete", true, { del = null }) { del = null; hub.launch { if ((state as? LlmState.Ready)?.name == m.file.name) hub.llm.unload(); hub.models.delete(m); installed = hub.models.installed() } } }
}

@Composable
fun ServerScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val st by hub.server.state.collectAsState()
    val llmNow by hub.llm.state.collectAsState()
    val ctx = LocalContext.current
    var lanAsk by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var showToken by remember { mutableStateOf(false) }
    LaunchedEffect(st.running) { while (st.running) { delay(1000); tick++ } }
    fun start(lan: Boolean) {
        val i = Intent(ctx, ServerService::class.java).putExtra("lan", lan)
        ContextCompat.startForegroundService(ctx, i)
    }
    Screen("Local Server", back) {
        item {
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Status", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Pill(if (st.running) (if (st.lan) "RUNNING · LAN" else "RUNNING · LOCALHOST") else "STOPPED", if (st.running) (if (st.lan) JX.Amber else JX.Green) else JX.Muted)
                }
                st.error?.let { Text(it, color = JX.Red) }
                if (st.running) {
                    tick.let { }
                    val s = hub.server.stats
                    KV("Address", st.addresses.joinToString { "http://$it:${st.port}" })
                    KV("Uptime", "${(System.currentTimeMillis() - st.startedAt) / 1000} s")
                    KV("Requests", s.requests.get().toString()); KV("Errors", s.errors.get().toString())
                    KV("Rejected logins", s.authFailures.get().toString()); KV("Open WebSockets", s.activeSockets.get().toString())
                    KV("Clients seen", s.clients.size.toString())
                    KV("Free RAM", "${hub.models.availRamMb()} MB"); KV("AI", llmLabel(llmNow))
                    Text("Access token", color = JX.Muted, style = MaterialTheme.typography.labelSmall)
                    Text(if (showToken) st.token else "•".repeat(24), style = MaterialTheme.typography.labelSmall)
                    Row { TextButton(onClick = { showToken = !showToken }) { Text(if (showToken) "Hide" else "Show") }
                        TextButton(onClick = { val cm = ctx.getSystemService(android.content.ClipboardManager::class.java); cm.setPrimaryClip(android.content.ClipData.newPlainText("token", st.token).apply { description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } }); hub.say("Copied (marked sensitive)") }) { Text("Copy") } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!st.running) {
                        PrimaryButton("Start (this phone only)", Modifier.weight(1f)) { start(false) }
                    } else {
                        GhostButton("Stop", Modifier.weight(1f), color = JX.Red) { ctx.startService(Intent(ctx, ServerService::class.java).setAction("stop")) }
                        GhostButton("Restart", Modifier.weight(1f)) { val lan = st.lan; ctx.startService(Intent(ctx, ServerService::class.java).setAction("stop")); hub.launch { delay(800); start(lan) } }
                    }
                }
                if (!st.running) GhostButton("Start on local network…", Modifier.fillMaxWidth(), color = JX.Amber) { lanAsk = true }
                if (st.running) GhostButton("Revoke all sessions (new token)", Modifier.fillMaxWidth()) { hub.launch { hub.server.revokeSessions() } }
            }
        }
        item {
            JCard {
                Text("How to use", style = MaterialTheme.typography.titleMedium)
                Muted("HTTP: POST /api/chat with header Authorization: Bearer <token> and JSON {\"message\":\"Hi\"}. GET /api/status.\nWebSocket: /ws/chat; send the token as the first message, then messages; replies stream as JSON tokens.\nThe API can only chat; it cannot run phone actions.")
                Muted("Security: binds to 127.0.0.1 by default. New random token every start. 60 requests/min per client. 10 wrong tokens → client blocked for 10 min. Auto-stops after ${"30"} idle minutes (Settings).")
                Text("LAN mode uses plain HTTP (not HTTPS). Use it only on a network you trust.", color = JX.Amber)
            }
        }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GhostButton("Server log", Modifier.weight(1f)) { go("logs/server") }; GhostButton("Security log", Modifier.weight(1f)) { go("logs/security") } } }
    }
    if (lanAsk) ConfirmDialog("Allow other devices?", "Devices on the same Wi-Fi can reach Jarvis with the token. Traffic is NOT encrypted (HTTP). Requires \"Local network server\" to be on in Access Control.", "Start on LAN", true, { lanAsk = false }) {
        lanAsk = false; hub.launch { if (hub.settings.isCapEnabled(Capability.LAN)) start(true) else hub.say("Turn on \"Local network server\" in Access Control first") }
    }
}

@Composable
fun LogsScreen(hub: Hub, cat: String, back: () -> Unit) {
    val entries by (if (cat == "all") hub.db.activity().flow() else hub.db.activity().byCategory(cat)).collectAsState(emptyList())
    var clear by remember { mutableStateOf(false) }
    Screen(if (cat == "all") "Activity log" else "${cat.replaceFirstChar { it.uppercase() }} log", back, actions = { IconButton(onClick = { clear = true }) { Icon(Icons.Default.DeleteSweep, "Clear log") } }) {
        if (entries.isEmpty()) item { EmptyState(Icons.Default.ReceiptLong, "Log is empty", "Events will appear here.") }
        items(entries) { e ->
            Row {
                Icon(if (e.ok) Icons.Default.CheckCircle else Icons.Default.Error, null, tint = if (e.ok) JX.Green else JX.Red, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column { Text(e.text, style = MaterialTheme.typography.bodyMedium); Muted(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(e.time)) + " · " + e.category) }
            }
        }
    }
    if (clear) ConfirmDialog("Clear this log?", "Entries are deleted from the phone.", "Clear", true, { clear = false }) { clear = false; hub.launch { if (cat == "all") hub.db.activity().clearAll() else hub.db.activity().clear(cat); hub.log.log("security", "Log cleared: $cat") } }
}

private data class SysPerm(val cap: Capability, val perms: List<String>)

@Composable
fun AccessScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val prefs by hub.settings.data.collectAsState(null)
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) { val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }; owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) } }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> refresh++; hub.log.log("security", "Android permissions result: " + r.entries.joinToString { "${it.key.substringAfterLast('.')}=${if (it.value) "granted" else "denied"}" }) }
    val map = listOf(
        SysPerm(Capability.MICROPHONE, listOf(Manifest.permission.RECORD_AUDIO)),
        SysPerm(Capability.CONTACTS, listOf(Manifest.permission.READ_CONTACTS)),
        SysPerm(Capability.PHONE, if (com.jarvisx.tools.PhoneFeatures.direct) listOf(Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE) else emptyList()),
        SysPerm(Capability.SMS, if (com.jarvisx.tools.PhoneFeatures.direct) listOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS) else emptyList()),
        SysPerm(Capability.NOTIFICATIONS, listOf(Manifest.permission.POST_NOTIFICATIONS)),
        SysPerm(Capability.FILES, emptyList()), SysPerm(Capability.CAMERA, emptyList()), SysPerm(Capability.LOCATION, emptyList()),
        SysPerm(Capability.INTERNET, emptyList()), SysPerm(Capability.LAN, emptyList()), SysPerm(Capability.MEMORY, emptyList()),
    )
    Screen("Access Control Center", back) {
        item { Muted("Two layers protect each area: the Jarvis switch (what Jarvis is allowed to use) and the Android permission (what the system lets the app do). Both must be on. Turning a Jarvis switch off blocks Jarvis immediately; Android permissions can only be removed in Android settings.") }
        items(map) { sp ->
            refresh.let { }
            val p = prefs
            val on = p != null && hub.settings.capEnabled(p, sp.cap)
            val granted = sp.perms.map { it to (ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED) }
            val changed = p?.get(androidx.datastore.preferences.core.stringPreferencesKey("cap_changed_${sp.cap.name}"))?.toLongOrNull()
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(sp.cap.title, style = MaterialTheme.typography.titleMedium); Muted(sp.cap.why) }
                    Switch(on, { v -> hub.launch { hub.settings.setCap(sp.cap, v); hub.log.log("security", "${sp.cap.title} access ${if (v) "allowed" else "blocked"} by user") } })
                }
                if (granted.isNotEmpty()) {
                    granted.forEach { (perm, g) -> KV("Android: ${perm.substringAfterLast('.')}", if (g) "Granted" else "Not granted") }
                    if (granted.any { !it.second }) TextButton(onClick = { launcher.launch(granted.filter { !it.second }.map { it.first }.toTypedArray()) }) { Text("Ask Android for permission") }
                    TextButton(onClick = { ctx.startActivity(Intent(SysSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }) { Text("Revoke in Android settings") }
                }
                if (sp.cap == Capability.FILES) TextButton(onClick = { go("files") }) { Text("Choose folders and rights") }
                if (sp.cap == Capability.NOTIFICATIONS) TextButton(onClick = { go("notifications") }) { Text("Notification access & apps") }
                if (changed != null) Muted("Last changed ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(changed))}")
            }
        }
        item { Muted("Temporary access: Android offers \"Only this time\" for microphone when you grant it; Android also auto-resets permissions of unused apps.") }
    }
}

@Composable
fun SecurityScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    var checks by remember { mutableStateOf<List<SecurityCheck>>(emptyList()) }
    val events by hub.db.activity().byCategory("security").collectAsState(emptyList())
    LaunchedEffect(Unit) { checks = hub.security.run() }
    Screen("Security", back) {
        item { Muted("These checks find common problems. They cannot prove the phone is safe; a rooted or compromised phone can hide from any app.") }
        items(checks) { c ->
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (c.ok) Icons.Default.VerifiedUser else Icons.Default.Warning, null, tint = if (c.ok) JX.Green else if (c.severity >= 3) JX.Red else JX.Amber)
                    Spacer(Modifier.width(10.dp)); Column { Text(c.title, style = MaterialTheme.typography.titleMedium); Muted(c.detail) }
                }
            }
        }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GhostButton("Re-check", Modifier.weight(1f)) { hub.launch { checks = hub.security.run() } }; GhostButton("Access control", Modifier.weight(1f)) { go("access") } } }
        item { GhostButton("Revoke server sessions", Modifier.fillMaxWidth()) { hub.launch { if (hub.server.state.value.running) hub.server.revokeSessions() else hub.say("Server is not running") } } }
        item { SectionTitle("Security events") }
        items(events.take(30)) { e -> Row { Text(if (e.ok) "•" else "!", color = if (e.ok) JX.Cyan else JX.Red); Spacer(Modifier.width(8.dp)); Column { Text(e.text, style = MaterialTheme.typography.bodyMedium); Muted(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.time))) } } }
        item { TextButton(onClick = { go("logs/security") }) { Text("Full security log") } }
    }
}
