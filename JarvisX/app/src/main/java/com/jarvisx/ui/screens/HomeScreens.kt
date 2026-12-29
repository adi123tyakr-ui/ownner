package com.jarvisx.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jarvisx.ai.LlmState
import com.jarvisx.core.prefs.Settings
import com.jarvisx.english.*
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import java.time.LocalDate

private fun greet(): String = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Hello"
}

@Composable
fun HomeScreen(hub: Hub, go: (String) -> Unit) {
    val name by hub.settings.flow(Settings.PROFILE_NAME, "").collectAsState("")
    val goal by hub.settings.flow(Settings.XP_GOAL, 30).collectAsState(30)
    val level = rememberLevel(hub)
    val stats by hub.learning.stats.collectAsState(null)
    val events by hub.learning.events.collectAsState(emptyList())
    val llm by hub.llm.state.collectAsState()
    val lastChat = events.lastOrNull { it.kind == "chat" || it.kind == "roleplay" }
    val nextLesson = remember(events) { val done = hub.learning.completedLessons(events); Curriculum.lessons(level).firstOrNull { it.id !in done && Curriculum.unlocked(it.id, done) } }
    val s = stats
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greet() + if (name.isNotBlank()) ", $name" else "", style = MaterialTheme.typography.headlineSmall, color = JX.Text, fontWeight = FontWeight.Bold)
                    Text("${level.title} · daily target $goal XP", color = JX.Text2)
                }
                Box(Modifier.size(46.dp).clip(CircleShape).background(JX.Primary).clickable { go("profile") }.semantics { contentDescription = "Profile" }, contentAlignment = Alignment.Center) {
                    Text(name.trim().firstOrNull()?.uppercase() ?: "J", color = JX.OnPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        // Daily goal
        item {
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring((s?.todayXp ?: 0).toFloat() / goal.coerceAtLeast(1), JX.Green, Modifier.size(84.dp)) {
                        Text("${s?.todayXp ?: 0}", style = MaterialTheme.typography.titleLarge, color = JX.Text, fontWeight = FontWeight.Bold); Text("/ $goal XP", color = JX.Text2, style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if ((s?.todayXp ?: 0) >= goal) "Daily goal reached!" else "Today's goal", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                        Text("${s?.todayMinutes ?: 0} min · ${s?.todayActivities ?: 0} activities today", color = JX.Text2)
                        Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.LocalFireDepartment, null, tint = JX.Orange); Text(" ${s?.streak ?: 0}-day streak", color = JX.Text, fontWeight = FontWeight.SemiBold) }
                    }
                }
                nextLesson?.let { l -> PrimaryButton("Next lesson: ${l.title}", Modifier.fillMaxWidth(), icon = Icons.Default.PlayArrow) { go("lesson/${l.id}") } }
            }
        }
        item {
            val done = events.any { it.kind == "daily" && it.ref == LocalDate.now().toString() }
            JCard(onClick = { go("daily") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (done) Icons.Default.CheckCircle else Icons.Default.Bolt, null, tint = if (done) JX.Green else JX.Amber)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Daily challenge", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                        Text(if (done) "Done today. New questions tomorrow." else "8 mixed questions · bonus 10 XP", color = JX.Text2)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = JX.Text2)
                }
            }
        }
        // AI card
        item {
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Orb(56.dp, active = llm is LlmState.Generating, color = JX.Cyan)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("AI English Teacher", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                        Text(if (llm is LlmState.Ready || llm is LlmState.Generating) "Offline AI ready" else "Grammar help works now · load a model for full chat", color = JX.Text2, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Practice", Modifier.weight(1f), icon = Icons.Default.RecordVoiceOver) { go("english/daily") }
                    GhostButton("Assistant", Modifier.weight(1f)) { go("assistant") }
                }
                if (lastChat != null) GhostButton("Continue last session", Modifier.fillMaxWidth()) { go("english/${lastChat.ref}") }
            }
        }
        // Stats
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox(Icons.Default.LocalFireDepartment, "${s?.streak ?: 0}", "Streak", JX.Orange, Modifier.weight(1f))
                StatBox(Icons.Default.Bolt, "${s?.totalXp ?: 0}", "Total XP", JX.Amber, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox(Icons.Default.Translate, "${s?.wordsLearned ?: 0}", "Words", JX.Cyan, Modifier.weight(1f))
                StatBox(Icons.Default.School, "${s?.lessonsCompleted ?: 0}", "Lessons", JX.Green, Modifier.weight(1f))
            }
        }
        item {
            JCard(onClick = { go("progress") }) {
                Row { Text("This week", style = MaterialTheme.typography.titleMedium, color = JX.Text, modifier = Modifier.weight(1f)); Text("${s?.week?.sumOf { it.second } ?: 0} XP", color = JX.Text2) }
                WeekBars(s?.week ?: emptyList(), goal)
            }
        }
        item { SectionTitle("Quick actions") }
        val actions = listOf(
            QA(Icons.Default.Mic, "Speak", "speaking", JX.Green), QA(Icons.Default.Translate, "Words", "vocab", JX.Cyan),
            QA(Icons.Default.MenuBook, "Grammar", "grammar_topics", JX.Violet), QA(Icons.Default.Headphones, "Listen", "listening", JX.Amber),
            QA(Icons.Default.EditNote, "Write", "writing", JX.Primary), QA(Icons.Default.TheaterComedy, "Roleplay", "roleplays", JX.Orange),
            QA(Icons.Default.ErrorOutline, "Mistakes", "mistakes", JX.Red), QA(Icons.Default.Spellcheck, "Check", "grammar", JX.Violet),
        )
        items(actions.chunked(4)) { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { a -> QuickAction(a, Modifier.weight(1f)) { go(a.route) } } } }
        if (!s?.weakAreas.isNullOrEmpty()) item {
            JCard(onClick = { go("mistakes") }) {
                Text("Focus areas", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                s!!.weakAreas.forEach { Text("• $it", color = JX.Text2) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

data class QA(val icon: ImageVector, val label: String, val route: String, val color: Color)

@Composable
private fun QuickAction(a: QA, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(JX.Card).border(1.dp, JX.Line, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(a.color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Icon(a.icon, null, tint = a.color) }
        Text(a.label, color = JX.Text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun StatBox(icon: ImageVector, value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(JX.Card).border(1.dp, JX.Line, RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = color) }
        Spacer(Modifier.width(10.dp))
        Column { Text(value, style = MaterialTheme.typography.titleLarge, color = JX.Text, fontWeight = FontWeight.Bold); Text(label, color = JX.Text2, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
fun Ring(progress: Float, color: Color, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val track = JX.Line
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 9.dp.toPx(); val inset = w / 2
            drawArc(track, 0f, 360f, false, Offset(inset, inset), Size(size.width - w, size.height - w), style = Stroke(w))
            drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** Simple readable bar chart: one bar per day, labels underneath, goal line dashed. */
@Composable
fun WeekBars(week: List<Pair<String, Int>>, goal: Int) {
    val max = (week.maxOfOrNull { it.second } ?: 0).coerceAtLeast(goal).coerceAtLeast(1)
    val bar = JX.Primary; val hit = JX.Green; val track = JX.Line
    Column(Modifier.semantics { contentDescription = "XP per day: " + week.joinToString { "${it.first} ${it.second}" } }) {
        Canvas(Modifier.fillMaxWidth().height(110.dp).padding(top = 8.dp)) {
            if (week.isEmpty()) return@Canvas
            val slot = size.width / week.size; val bw = slot * 0.5f
            week.forEachIndexed { i, (_, v) ->
                val x = i * slot + (slot - bw) / 2
                drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), CornerRadius(8f, 8f))
                val h = size.height * v / max
                if (v > 0) drawRoundRect(if (v >= goal) hit else bar, Offset(x, size.height - h), Size(bw, h), CornerRadius(8f, 8f))
            }
        }
        Row(Modifier.fillMaxWidth()) { week.forEach { (d, v) -> Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(d, color = JX.Text2, style = MaterialTheme.typography.labelSmall); Text("$v", color = JX.Text, style = MaterialTheme.typography.labelSmall) } } }
    }
}

// ---------------- Progress ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressScreen(hub: Hub, go: (String) -> Unit) {
    val stats by hub.learning.stats.collectAsState(null)
    val goal by hub.settings.flow(Settings.XP_GOAL, 30).collectAsState(30)
    val s = stats ?: run { Screen("Progress", null) { item { Muted("Loading…") } }; return }
    Screen("Progress", null) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox(Icons.Default.LocalFireDepartment, "${s.streak}", "Streak (best ${s.bestStreak})", JX.Orange, Modifier.weight(1f))
                StatBox(Icons.Default.Bolt, "${s.totalXp}", "Total XP", JX.Amber, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox(Icons.Default.Timer, "${s.totalMinutes}", "Minutes", JX.Cyan, Modifier.weight(1f))
                StatBox(Icons.Default.Forum, "${s.conversationSessions}", "Conversations", JX.Violet, Modifier.weight(1f))
            }
        }
        item { JCard { Text("Last 7 days (XP)", style = MaterialTheme.typography.titleMedium, color = JX.Text); WeekBars(s.week, goal); Muted("Green bars reached your daily goal of $goal XP.") } }
        item {
            JCard {
                Text("Last 30 days", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                Muted("${s.activeDays.count { d -> s.month.any { it.first == d } }} active days · ${s.month.sumOf { it.second }} XP")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 10) {
                    s.month.forEach { (d, xp) ->
                        val c = when { xp >= goal -> JX.Green; xp > 0 -> JX.Primary.copy(alpha = 0.55f); else -> JX.Line }
                        Box(Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).background(c).semantics { contentDescription = "$d: $xp XP" }, contentAlignment = Alignment.Center) {
                            Text(d.takeLast(2), style = MaterialTheme.typography.labelSmall, color = if (xp > 0) JX.OnPrimary else JX.Text2)
                        }
                    }
                }
            }
        }
        item {
            JCard {
                Text("Accuracy by skill", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                Muted("First-try answers in lessons and exercises. Speaking = words recognised, not a pronunciation score.")
                s.accuracy.forEach { (k, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(StatsCalc.label(k), color = JX.Text, modifier = Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(progress = { v ?: 0f }, Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50)), color = if ((v ?: 0f) >= 0.7f) JX.Green else JX.Amber, trackColor = JX.Line)
                        Text(v?.let { " ${(it * 100).toInt()}%" } ?: " —", color = JX.Text2, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
                    }
                }
            }
        }
        item {
            JCard {
                Text("Vocabulary", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                KV("Words learned", "${s.wordsLearned}"); KV("Due for review", "${s.wordsDue}"); KV("Difficult words", "${s.difficultWords}")
                KV("Lessons completed", "${s.lessonsCompleted} / ${Curriculum.path.size}")
            }
        }
        if (s.weakAreas.isNotEmpty()) item { JCard(onClick = { go("mistakes") }) { Text("Needs practice", style = MaterialTheme.typography.titleMedium, color = JX.Text); s.weakAreas.forEach { Text("• $it", color = JX.Text2) } } }
        item { SectionTitle("Achievements (${s.achievements.count { it.earned }}/${s.achievements.size})") }
        items(s.achievements) { a ->
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (a.earned) Icons.Default.EmojiEvents else Icons.Default.Lock, null, tint = if (a.earned) JX.Amber else JX.Muted)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.title, color = JX.Text, fontWeight = FontWeight.SemiBold); Text(a.detail, color = JX.Text2, style = MaterialTheme.typography.bodySmall)
                        if (!a.earned) LinearProgressIndicator(progress = { a.progress }, Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(50)), color = JX.Primary, trackColor = JX.Line)
                    }
                }
            }
        }
    }
}

// ---------------- Profile / More ----------------

@Composable
fun ProfileScreen(hub: Hub, go: (String) -> Unit) {
    val name by hub.settings.flow(Settings.PROFILE_NAME, "").collectAsState("")
    val goal by hub.settings.flow(Settings.XP_GOAL, 30).collectAsState(30)
    val level = rememberLevel(hub)
    var editing by remember { mutableStateOf(false) }
    var draft by remember(name) { mutableStateOf(name) }
    Screen("Profile", null, actions = { IconButton(onClick = { hub.auth.lock() }) { Icon(Icons.Default.Lock, "Lock now", tint = JX.Text) } }) {
        item {
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(JX.Primary), contentAlignment = Alignment.Center) { Text(name.trim().firstOrNull()?.uppercase() ?: "J", color = JX.OnPrimary, style = MaterialTheme.typography.titleLarge) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) { Text(name.ifBlank { "Learner" }, style = MaterialTheme.typography.titleLarge, color = JX.Text); Text("${level.title} · goal $goal XP/day", color = JX.Text2) }
                    IconButton(onClick = { editing = !editing }) { Icon(Icons.Default.Edit, "Edit name", tint = JX.Primary) }
                }
                if (editing) {
                    OutlinedTextField(draft, { draft = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Your name (stays on this phone)") }, singleLine = true)
                    PrimaryButton("Save", Modifier.fillMaxWidth()) { hub.launch { hub.settings.set(Settings.PROFILE_NAME, draft.trim()) }; editing = false }
                }
            }
        }
        item { SectionTitle("English level") }
        item {
            JCard {
                Level.entries.forEach { l ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { hub.launch { hub.settings.set(Settings.ENGLISH_LEVEL, l.title) } }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(level == l, { hub.launch { hub.settings.set(Settings.ENGLISH_LEVEL, l.title) } })
                        Column { Text(l.title, color = JX.Text); Text(l.about, color = JX.Text2, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                GhostButton("Retake placement test", Modifier.fillMaxWidth()) { go("placement") }
            }
        }
        item { SectionTitle("Daily target") }
        item { JCard { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(10, 20, 30, 50, 80).forEach { v -> FilterChip(goal == v, { hub.launch { hub.settings.set(Settings.XP_GOAL, v) } }, { Text("$v XP") }) } }; Muted("About 10 XP ≈ one short lesson.") } }
        item { SectionTitle("Jarvis tools") }
        val tools = listOf(
            Triple(Icons.Default.Memory, "AI Models", "models"), Triple(Icons.Default.Shield, "Security", "security"), Triple(Icons.Default.AdminPanelSettings, "Access", "access"),
            Triple(Icons.Default.Folder, "Files", "files"), Triple(Icons.Default.EnhancedEncryption, "Vault", "vault"), Triple(Icons.Default.Dns, "Server", "server"),
            Triple(Icons.Default.Checklist, "To-do", "todo"), Triple(Icons.Default.Calculate, "Quick Tools", "quick"), Triple(Icons.Default.MonitorHeart, "Health", "health"),
            Triple(Icons.Default.Psychology, "Memory", "memory"), Triple(Icons.Default.Backup, "Backup", "backup"), Triple(Icons.Default.Call, "Calls & SMS", "calls"),
            Triple(Icons.Default.Notifications, if (com.jarvisx.tools.PhoneFeatures.direct) "Notifications" else "Focus Mode", "notifications"), Triple(Icons.Default.History, "Activity", "logs/all"), Triple(Icons.Default.Info, "About", "about"),
        )
        items(tools.chunked(3)) { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { (i, t, r) -> Tile(i, t, "", Modifier.weight(1f), JX.Primary) { go(r) } } } }
        item { PrimaryButton("Settings", Modifier.fillMaxWidth(), icon = Icons.Default.Settings) { go("settings") } }
    }
}
