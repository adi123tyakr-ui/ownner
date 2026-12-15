package com.jarvisx.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisx.ai.LlmState
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import java.text.DateFormat
import java.util.Date

fun llmLabel(s: LlmState) = when (s) {
    is LlmState.NoModel -> "No model loaded"; is LlmState.NativeMissing -> "AI engine missing"; is LlmState.Loading -> "Loading ${s.name}…"
    is LlmState.Ready -> s.name.removeSuffix(".gguf"); is LlmState.Generating -> "Thinking… ${s.tokens} tokens"; is LlmState.Error -> "Error: ${s.message}"
}

@Composable
fun DashboardScreen(hub: Hub, go: (String) -> Unit) {
    val llm by hub.llm.state.collectAsState()
    val server by hub.server.state.collectAsState()
    val recent by remember { hub.db.activity().flow().catch { emit(emptyList()) } }.collectAsState(emptyList())
    var online by remember { mutableStateOf(false) }
    var battery by remember { mutableIntStateOf(0) }
    var secIssues by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        secIssues = runCatching { hub.security.run().count { !it.ok && it.severity >= 2 } }.getOrDefault(0)
        while (true) { runCatching { online = hub.health.online(); battery = hub.health.batteryPercent() }; delay(5000) }
    }
    LazyColumn(Modifier.fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("JARVIS X", style = MaterialTheme.typography.labelSmall, color = JX.Cyan, letterSpacing = 4.sp)
                    Text(greeting(), style = MaterialTheme.typography.headlineSmall)
                }
                IconButton(onClick = { go("settings") }) { Icon(Icons.Default.Settings, "Settings", tint = JX.Muted) }
                IconButton(onClick = { hub.auth.lock() }) { Icon(Icons.Default.Lock, "Lock now", tint = JX.Muted) }
            }
        }
        item {
            JCard(onClick = { go("assistant") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Orb(88.dp, active = llm is LlmState.Generating)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Talk to Jarvis", style = MaterialTheme.typography.titleMedium)
                        Muted(llmLabel(llm))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill(if (online) "ONLINE" else "OFFLINE", if (online) JX.Green else JX.Amber)
                            Pill("BATT $battery%", if (battery < 20) JX.Red else JX.Cyan)
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(Icons.Default.RecordVoiceOver, "English Coach", "Speak & get corrected", Modifier.weight(1f), JX.Green) { go("english") }
                Tile(Icons.Default.Spellcheck, "Grammar", "Fix a sentence", Modifier.weight(1f), JX.Violet) { go("grammar") }
            }
        }
        item {
            JCard(onClick = { go("security") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, null, tint = if (secIssues == 0) JX.Green else JX.Amber)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Security", style = MaterialTheme.typography.titleMedium)
                        Muted(when (secIssues) { -1 -> "Checking…"; 0 -> "No important warnings"; else -> "$secIssues warning(s) need your attention" })
                    }
                    Pill(if (server.running) (if (server.lan) "SERVER · LAN" else "SERVER · LOCAL") else "SERVER OFF", if (server.running) (if (server.lan) JX.Amber else JX.Green) else JX.Muted)
                }
            }
        }
        item { SectionTitle("Control") }
        val tiles = listOf(
            Triple(Icons.Default.Memory, "AI Models", "models"), Triple(Icons.Default.Dns, "Local Server", "server"), Triple(Icons.Default.AdminPanelSettings, "Access Control", "access"),
            Triple(Icons.Default.Folder, "Files", "files"), Triple(Icons.Default.EnhancedEncryption, "Vault", "vault"), Triple(Icons.Default.MonitorHeart, "Device Health", "health"),
            Triple(Icons.Default.Psychology, "AI Memory", "memory"), Triple(Icons.Default.Backup, "Backup", "backup"), Triple(Icons.Default.Call, "Calls & SMS", "calls"),
            Triple(Icons.Default.Notifications, if (com.jarvisx.tools.PhoneFeatures.direct) "Notifications" else "Focus Mode", "notifications"), Triple(Icons.Default.School, "Learning", "learn"), Triple(Icons.Default.Info, "About", "about"),
            Triple(Icons.Default.Checklist, "To-do", "todo"), Triple(Icons.Default.Calculate, "Quick Tools", "quick"), Triple(Icons.Default.Settings, "Settings", "settings"),
        )
        items(tiles.chunked(3)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (icon, title, route) -> Tile(icon, title, "", Modifier.weight(1f)) { go(route) } }
            }
        }
        item { SectionTitle("Recent activity") }
        if (recent.isEmpty()) item { Muted("Nothing yet.") }
        items(recent.take(6)) { e ->
            Row { Text(if (e.ok) "•" else "!", color = if (e.ok) JX.Cyan else JX.Red); Spacer(Modifier.width(8.dp)); Column { Text(e.text, style = MaterialTheme.typography.bodyMedium); Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(e.time)) + " · " + e.category, color = JX.Muted, style = MaterialTheme.typography.labelSmall) } }
        }
    }
}

private fun greeting(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (h) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Hello" }
}
