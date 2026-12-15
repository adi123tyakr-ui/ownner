package com.jarvisx.ui.screens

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
fun EnglishHomeScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val level by hub.settings.flow(Settings.ENGLISH_LEVEL, "Beginner").collectAsState("Beginner")
    val days by hub.db.english().days().collectAsState(emptyList())
    val today = days.firstOrNull { it.day == LocalDate.now().toString() }
    val goal by hub.settings.flow(Settings.DAILY_GOAL, 10).collectAsState(10)
    val word = EnglishContent.wordOfTheDay(LocalDate.now().toEpochDay())
    Screen("English Coach", back) {
        item {
            JCard {
                Text("Today's goal", style = MaterialTheme.typography.titleMedium)
                val done = today?.sentences ?: 0
                LinearProgressIndicator(progress = { (done.toFloat() / goal).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = JX.Green, trackColor = JX.Line)
                Muted("$done / $goal sentences spoken or written · ${today?.corrections ?: 0} corrections · streak ${streak(days.map { it.day })} day(s)")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Beginner", "Intermediate", "Advanced").forEach { l ->
                    FilterChip(level == l, { hub.launch { hub.settings.set(Settings.ENGLISH_LEVEL, l) } }, { Text(l) })
                }
            }
        }
        item {
            JCard {
                Text("Word of the day", color = JX.Cyan, style = MaterialTheme.typography.labelSmall)
                Text(word.word, style = MaterialTheme.typography.headlineSmall)
                Text("${word.meaning} · ${word.hindi}")
                Muted("Synonyms: ${word.synonyms}" + if (word.antonyms.isNotEmpty()) " · Opposites: ${word.antonyms}" else "")
                Text("“${word.example}”", fontWeight = FontWeight.Light)
                TextButton(onClick = { hub.launch { hub.voice.initTts { }; hub.voice.speak("${word.word}. ${word.example}", "en-US") } }) { Icon(Icons.Default.VolumeUp, null); Spacer(Modifier.width(6.dp)); Text("Listen") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(Icons.Default.Spellcheck, "Grammar", "Check any sentence", Modifier.weight(1f), JX.Violet) { go("grammar") }
                Tile(Icons.Default.School, "Learn", "Lessons, quiz, words", Modifier.weight(1f), JX.Green) { go("learn") }
            }
        }
        item { SectionTitle("Conversation practice") }
        items(EnglishContent.modes) { m ->
            JCard(onClick = { go("english/${m.id}") }) { Text(m.title, style = MaterialTheme.typography.titleMedium); Muted(m.opener) }
        }
    }
}

fun streak(days: List<String>): Int {
    val set = days.toSet(); var d = LocalDate.now(); var n = 0
    if (d.toString() !in set) d = d.minusDays(1)
    while (d.toString() in set) { n++; d = d.minusDays(1) }
    return n
}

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
    val mode = EnglishContent.modes.firstOrNull { it.id == modeId } ?: EnglishContent.modes.first()
    val lines = remember { mutableStateListOf(ChatLine("assistant", mode.opener)) }
    val mic by hub.voice.state.collectAsState()
    val partial by hub.voice.partial.collectAsState()
    var input by remember { mutableStateOf("") }
    var streaming by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { hub.voice.initTts { hub.launch { hub.voice.speak(mode.opener, "en-US") } } }
    LaunchedEffect(lines.size, streaming) { list.animateScrollToItem(lines.size) }
    DisposableEffect(Unit) { onDispose { hub.voice.stopListening(); hub.voice.stopSpeaking() } }

    fun submit(text: String, conf: Float?) {
        if (text.isBlank() || busy) return
        busy = true; lines += ChatLine("user", text)
        hub.launch {
            try {
                hub.tutor.turn(mode, text, conf).collect { ev ->
                    when (ev) {
                        is TutorEvent.Correction -> if (ev.result.hasErrors) lines += ChatLine("correction", "", ev.result)
                        is TutorEvent.AskRepeat -> { val m = "Sorry, I'm not sure I heard you correctly (\"${ev.heard}\"). Could you say that again a little slower?"; lines += ChatLine("assistant", m); hub.voice.speak(m, "en-US") }
                        is TutorEvent.Token -> streaming += ev.text
                        is TutorEvent.Reply -> { streaming = ""; lines += ChatLine("assistant", ev.text); hub.voice.speak(ev.text, "en-US") }
                        is TutorEvent.NoModel -> { lines += ChatLine("assistant", ev.fallback) }
                        is TutorEvent.Failed -> { streaming = ""; lines += ChatLine("assistant", "AI error: ${ev.message}") }
                    }
                }
            } finally { busy = false }
        }
    }
    val startMic = rememberMicStarter(hub) { hub.voice.listen("en-IN", 15, { h -> if (h != null) submit(h.text, h.confidence ?: 0.8f) }, { hub.say(it) }) }

    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(title = { Column { Text(mode.title); Text("English practice", style = MaterialTheme.typography.labelSmall, color = JX.Muted) } },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lines) { l ->
                    if (l.correction != null) Column {
                        CorrectionCard(l.correction)
                        TextButton(onClick = { hub.launch { hub.voice.speak("Repeat after me. ${l.correction.corrected}", "en-US") } }) { Icon(Icons.Default.RecordVoiceOver, null); Spacer(Modifier.width(6.dp)); Text("Repeat after me") }
                    } else Bubble(l.role, l.text)
                }
                if (streaming.isNotEmpty()) item { Bubble("assistant", streaming) }
            }
            Row(Modifier.padding(horizontal = 16.dp)) { MicStatus(mic); Spacer(Modifier.width(8.dp)); if (mic == MicState.LISTENING) Muted(partial) }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Type or tap the mic") }, shape = RoundedCornerShape(16.dp), maxLines = 3)
                Spacer(Modifier.width(8.dp))
                if (input.isBlank()) FilledIconButton(onClick = { if (mic == MicState.LISTENING) hub.voice.stopListening() else startMic() }, Modifier.size(52.dp)) { Icon(if (mic == MicState.LISTENING) Icons.Default.Stop else Icons.Default.Mic, "Speak") }
                else FilledIconButton(onClick = { submit(input, null); input = "" }, Modifier.size(52.dp), enabled = !busy) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            }
        }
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

@Composable
fun LearningScreen(hub: Hub, back: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Lessons", "Words", "Idioms", "Quiz", "Mistakes", "Speak", "Report")
    val level by hub.settings.flow(Settings.ENGLISH_LEVEL, "Beginner").collectAsState("Beginner")
    val mistakes by hub.db.english().mistakes().collectAsState(emptyList())
    val vocab by hub.db.english().vocabFlow().collectAsState(emptyList())
    val days by hub.db.english().days().collectAsState(emptyList())
    var qi by remember { mutableIntStateOf(0) }
    var picked by remember { mutableIntStateOf(-1) }
    var target by remember { mutableStateOf(EnglishContent.words.first().word) }
    var heard by remember { mutableStateOf<String?>(null) }
    val quiz = remember(level) { EnglishContent.quiz.filter { it.level == level }.ifEmpty { EnglishContent.quiz }.shuffled() }
    val startMic = rememberMicStarter(hub) { hub.voice.listen("en-US", 5, { h -> heard = h?.text ?: "" }, { hub.say(it) }) }
    Screen("Learning", back) {
        item {
            ScrollableTabRow(tab, edgePadding = 0.dp, containerColor = Color.Transparent) { tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
        }
        when (tab) {
            0 -> items(EnglishContent.lessons.filter { it.level == level }) { l -> JCard { Text(l.title, style = MaterialTheme.typography.titleMedium); Text(l.body); l.examples.forEach { Muted("• $it") } } }
            1 -> items(EnglishContent.words.filter { it.level == level }.ifEmpty { EnglishContent.words }) { w ->
                val p = vocab.firstOrNull { it.word == w.word }
                JCard {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text(w.word, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)); if (p != null) Pill("${p.correct}✓ ${p.wrong}✗", JX.Cyan) }
                    Text("${w.meaning} · ${w.hindi}"); Muted("Synonyms: ${w.synonyms}"); if (w.antonyms.isNotEmpty()) Muted("Antonyms: ${w.antonyms}"); Text("“${w.example}”")
                    Row { TextButton(onClick = { hub.launch { hub.db.english().upsertVocab((p ?: VocabProgress(w.word)).let { it.copy(correct = it.correct + 1, lastSeen = System.currentTimeMillis()) }) } }) { Text("I know it") }
                        TextButton(onClick = { hub.launch { hub.db.english().upsertVocab((p ?: VocabProgress(w.word)).let { it.copy(wrong = it.wrong + 1, lastSeen = System.currentTimeMillis()) }) } }) { Text("Still learning") } }
                }
            }
            2 -> items(EnglishContent.idioms) { i -> JCard { Text(i.phrase, style = MaterialTheme.typography.titleMedium); Text(i.meaning); Muted("“${i.example}”") } }
            3 -> item {
                val q = quiz[qi % quiz.size]
                JCard {
                    Text("Question ${qi % quiz.size + 1} of ${quiz.size}", color = JX.Muted, style = MaterialTheme.typography.labelSmall)
                    Text(q.sentence, style = MaterialTheme.typography.titleMedium)
                    q.options.forEachIndexed { i, o ->
                        val color = when { picked < 0 -> JX.Cyan; i == q.answer -> JX.Green; i == picked -> JX.Red; else -> JX.Muted }
                        GhostButton(o, Modifier.fillMaxWidth(), color = color) { if (picked < 0) { picked = i; hub.launch { hub.tutor.recordQuiz(i == q.answer) } } }
                    }
                    if (picked >= 0) { Text(if (picked == q.answer) "Correct!" else "Answer: ${q.options[q.answer]}", color = if (picked == q.answer) JX.Green else JX.Red); Muted(q.why); PrimaryButton("Next") { qi++; picked = -1 } }
                }
            }
            4 -> { if (mistakes.isEmpty()) item { EmptyState(Icons.Default.EmojiEvents, "No saved mistakes", "Mistakes from your practice appear here for revision.") }
                items(mistakes.take(100)) { m -> JCard { Pill(m.category, JX.Amber); Text(m.wrong, textDecoration = TextDecoration.LineThrough, color = JX.Red); Text(m.right, color = JX.Green); Muted(m.rule)
                    Row { TextButton(onClick = { hub.launch { hub.db.english().updateMistake(m.copy(reviewed = m.reviewed + 1)) } }) { Text("Revised (${m.reviewed})") }; TextButton(onClick = { hub.launch { hub.db.english().deleteMistake(m) } }) { Text("Remove", color = JX.Muted) } } } } }
            5 -> item {
                JCard {
                    Text("Pronunciation practice", style = MaterialTheme.typography.titleMedium)
                    Muted("Listen, then say the word. Jarvis compares what the speech recogniser understood with the target word. This checks whether your word was recognised; it is not an accent or fluency score.")
                    Text(target, style = MaterialTheme.typography.headlineSmall, color = JX.Cyan)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton("Listen", Modifier.weight(1f)) { hub.launch { hub.voice.initTts { }; hub.voice.speak(target, "en-US") } }
                        PrimaryButton("Say it", Modifier.weight(1f)) { heard = null; startMic() }
                    }
                    heard?.let { h ->
                        val ok = h.lowercase().split(" ").any { it.trim('.', ',', '!') == target.lowercase() }
                        Text(if (ok) "✓ Recognised as \"$h\"" else "Heard \"$h\". Try again, slowly and clearly.", color = if (ok) JX.Green else JX.Amber)
                    }
                    TextButton(onClick = { target = EnglishContent.words.random().word; heard = null }) { Text("Next word") }
                }
            }
            else -> {
                val week = days.take(7)
                item {
                    JCard {
                        Text("Weekly report", style = MaterialTheme.typography.titleMedium)
                        KV("Sentences practised", week.sumOf { it.sentences }.toString())
                        KV("Corrections received", week.sumOf { it.corrections }.toString())
                        val qt = week.sumOf { it.quizTotal }; KV("Quiz score", if (qt == 0) null else "${week.sumOf { it.quizCorrect } * 100 / qt}% of $qt")
                        KV("Words known", vocab.count { it.correct > it.wrong }.toString())
                        KV("Saved mistakes", mistakes.size.toString())
                        KV("Practice streak", "${streak(days.map { it.day })} days")
                    }
                }
                item {
                    JCard {
                        Text("Your plan", style = MaterialTheme.typography.titleMedium)
                        val top = mistakes.groupBy { it.category }.maxByOrNull { it.value.size }?.key
                        Text(buildString {
                            append("Level: $level. ")
                            if (top != null) append("Your most common mistake type is \"$top\": review the matching lesson and the Mistakes tab. ")
                            append("Each day: one conversation (10 sentences), 5 quiz questions and 3 new words.")
                        })
                    }
                }
            }
        }
    }
}
