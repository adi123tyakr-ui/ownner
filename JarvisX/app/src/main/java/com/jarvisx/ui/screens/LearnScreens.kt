package com.jarvisx.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.jarvisx.core.db.Mistake
import com.jarvisx.core.db.VocabProgress
import com.jarvisx.core.prefs.Settings
import com.jarvisx.english.*
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import kotlinx.coroutines.flow.first
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

@Composable
fun rememberLevel(hub: Hub): Level {
    val s by hub.settings.flow(Settings.ENGLISH_LEVEL, "Beginner").collectAsState("Beginner")
    return Level.of(s)
}

/** Learn tab: every learning section in one place. */
@Composable
fun LearnHubScreen(hub: Hub, go: (String) -> Unit) {
    val level = rememberLevel(hub)
    val stats by hub.learning.stats.collectAsState(null)
    val placed by hub.settings.flow(Settings.PLACEMENT_DONE, false).collectAsState(true)
    Screen("Learn", null) {
        if (!placed) item {
            JCard(onClick = { go("placement") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Quiz, null, tint = JX.Violet); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text("Find your level", style = MaterialTheme.typography.titleMedium, color = JX.Text); Muted("12 quick questions · about 3 minutes") }
                    Icon(Icons.Default.ChevronRight, null, tint = JX.Text2)
                }
            }
        }
        item {
            JCard(onClick = { go("path") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Lesson path", style = MaterialTheme.typography.titleLarge, color = JX.Text)
                        Muted("${level.title} · ${stats?.lessonsCompleted ?: 0} of ${Curriculum.path.size} lessons done")
                    }
                    Pill(level.title, JX.Primary)
                }
                LinearProgressIndicator(progress = { (stats?.lessonsCompleted ?: 0).toFloat() / Curriculum.path.size }, Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = JX.Green, trackColor = JX.Line)
                PrimaryButton("Continue path", Modifier.fillMaxWidth()) { go("path") }
            }
        }
        item { SectionTitle("Skills") }
        val tiles = listOf(
            Triple(Icons.Default.Translate, "Vocabulary", "vocab") to "${stats?.wordsDue ?: 0} words to review",
            Triple(Icons.Default.MenuBook, "Grammar", "grammar_topics") to "${Curriculum.grammar.size} topics",
            Triple(Icons.Default.RecordVoiceOver, "Speaking", "speaking") to "Say sentences aloud",
            Triple(Icons.Default.Headphones, "Listening", "listening") to "${Curriculum.listening.size} dialogues & stories",
            Triple(Icons.Default.EditNote, "Writing", "writing") to "${Curriculum.writing.size} tasks",
            Triple(Icons.Default.TheaterComedy, "Roleplay", "roleplays") to "${Curriculum.roleplays.size} real-life scenes",
            Triple(Icons.Default.ErrorOutline, "My mistakes", "mistakes") to "Notebook & practice",
            Triple(Icons.Default.Spellcheck, "Grammar check", "grammar") to "Check any sentence",
        )
        val colors = listOf(JX.Cyan, JX.Violet, JX.Green, JX.Amber, JX.Primary, JX.Orange, JX.Red, JX.Violet)
        items(tiles.chunked(2).withIndex().toList()) { (row, pair) ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { i, (t, sub) -> Tile(t.first, t.second, sub, Modifier.weight(1f), colors[row * 2 + i]) { go(t.third) } }
            }
        }
        item { SectionTitle("Free conversation with the AI teacher") }
        items(EnglishContent.modes.take(6)) { m -> JCard(onClick = { go("english/${m.id}") }) { Text(m.title, style = MaterialTheme.typography.titleMedium, color = JX.Text); Muted(m.opener) } }
    }
}

@Composable
fun DailyChallengeScreen(hub: Hub, back: () -> Unit) {
    val level by hub.settings.flow(Settings.ENGLISH_LEVEL, "").collectAsState("")
    val events by hub.learning.events.collectAsState(null)
    val loaded = events
    if (level.isEmpty() || loaded == null) return
    val today = remember { LocalDate.now() }
    // Fixed on entry: finishing must not turn this run into a "repeat" halfway through.
    val repeat = remember { loaded.any { it.kind == "daily" && it.ref == today.toString() } }
    val ex = remember { DailyChallenge.forDay(today.toEpochDay(), Level.of(level)) }
    ExercisePlayer(hub, "Daily challenge", if (repeat) "Practice run: today's bonus is already counted." else "8 mixed questions with a bonus 10 XP.",
        ex, if (repeat) "practice" else "daily", today.toString(), "Grammar", back)
}

// ---------------- Path ----------------

@Composable
fun PathScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val level = rememberLevel(hub)
    val events by hub.learning.events.collectAsState(emptyList())
    val done = remember(events) { hub.learning.completedLessons(events) }
    var shown by remember(level) { mutableStateOf(level) }
    Screen("Lesson path", back) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Level.entries.forEach { l -> FilterChip(shown == l, { shown = l }, { Text(l.title, maxLines = 1, style = MaterialTheme.typography.labelSmall) }) }
            }
        }
        item { Muted(shown.about) }
        items(Curriculum.lessons(shown)) { l ->
            val open = Curriculum.unlocked(l.id, done)
            val isDone = l.id in done
            JCard(onClick = if (open) ({ go("lesson/${l.id}") }) else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(when { isDone -> JX.Green; open -> JX.Primary; else -> JX.Line }), contentAlignment = Alignment.Center) {
                        Icon(when { isDone -> Icons.Default.Check; open -> Icons.Default.PlayArrow; else -> Icons.Default.Lock }, null, tint = if (isDone || open) JX.OnPrimary else JX.Muted)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.title, style = MaterialTheme.typography.titleMedium, color = if (open) JX.Text else JX.Muted)
                        Text(if (open) l.objective else "Complete the previous lesson to unlock", color = JX.Text2, style = MaterialTheme.typography.bodySmall)
                    }
                    if (isDone) Pill("Done", JX.Green)
                }
            }
        }
    }
}

@Composable
fun LessonScreen(hub: Hub, id: String, back: () -> Unit) {
    val l = Curriculum.lesson(id) ?: run { Screen("Lesson", back) { item { EmptyState(Icons.Default.School, "Lesson not found", "Go back and choose a lesson.") } }; return }
    ExercisePlayer(hub, l.title, l.objective, l.exercises, "lesson", l.id, "Grammar", back)
}

@Composable
fun PlacementScreen(hub: Hub, back: () -> Unit) {
    var result by remember { mutableStateOf<Level?>(null) }
    val r = result
    if (r == null) ExercisePlayer(hub, "Placement test", "Answer what you can. It's fine to get some wrong.", Curriculum.placement, "placement", "placement", "Grammar", back,
        onFinished = { c, _ -> val lv = Curriculum.placementLevel(c); hub.settings.set(Settings.ENGLISH_LEVEL, lv.title); hub.settings.set(Settings.PLACEMENT_DONE, true); result = lv })
    else Screen("Your level", back) {
        item {
            JCard {
                Text("Suggested level", color = JX.Text2, style = MaterialTheme.typography.labelSmall)
                Text(r.title, style = MaterialTheme.typography.headlineMedium, color = JX.Primary)
                Text(r.about, color = JX.Text)
                Muted("This is a rough guide from 12 questions. You can change your level any time in Profile.")
                PrimaryButton("Start learning", Modifier.fillMaxWidth()) { back() }
            }
        }
    }
}

// ---------------- Vocabulary ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VocabScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val vocab by hub.db.english().vocabFlow().collectAsState(emptyList())
    val hindi by hub.settings.flow(Settings.HINDI_HELP, true).collectAsState(true)
    val byWord = vocab.associateBy { it.word }
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    val today = LocalDate.now().toEpochDay()
    val daily = remember(today) { (0 until 5).map { EnglishContent.wordOfTheDay(today * 5 + it) }.distinctBy { it.word } }
    val due = EnglishContent.words.filter { w -> byWord[w.word]?.let { it.due <= today } ?: false }
    val list = EnglishContent.words.filter { w ->
        val p = byWord[w.word]
        (q.isBlank() || w.word.contains(q, true) || w.meaning.contains(q, true) || w.hindi.contains(q)) && when (filter) {
            "Favourites" -> p?.favorite == true; "Difficult" -> p != null && Srs.difficult(p); "Learned" -> p != null && Srs.learned(p)
            "Beginner", "Intermediate", "Advanced" -> w.level == filter; else -> true
        }
    }
    Screen("Vocabulary", back) {
        item {
            JCard {
                Text("Review", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                Muted("${due.size} words due · ${vocab.count(Srs::learned)} learned · spaced repetition shows hard words more often")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Flashcards", Modifier.weight(1f), icon = Icons.Default.Style) { go("flashcards") }
                    GhostButton("Quiz", Modifier.weight(1f)) { go("vocabquiz") }
                }
            }
        }
        item { SectionTitle("Today's words") }
        items(daily) { w -> WordCard(hub, w, byWord[w.word], hindi) }
        item { SectionTitle("All words") }
        item { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search words, meanings or Hindi") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(16.dp)) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("All", "Favourites", "Difficult", "Learned", "Beginner", "Intermediate", "Advanced").forEach { f -> FilterChip(filter == f, { filter = f }, { Text(f) }) }
            }
        }
        if (list.isEmpty()) item { EmptyState(Icons.Default.SearchOff, "No words", "Try another search or filter.") }
        items(list, key = { it.word }) { w -> WordCard(hub, w, byWord[w.word], hindi) }
    }
}

@Composable
fun WordCard(hub: Hub, w: Word, p: VocabProgress?, hindi: Boolean) {
    JCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(w.word, style = MaterialTheme.typography.titleLarge, color = JX.Text)
                Text(w.level + (p?.let { " · " + if (Srs.learned(it)) "learned" else "learning" } ?: ""), color = JX.Text2, style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = { hub.speak("${w.word}. ${w.example}") }) { Icon(Icons.Default.VolumeUp, "Pronounce ${w.word}", tint = JX.Primary) }
            IconButton(onClick = { hub.launch { hub.learning.toggleFavorite(w.word) } }) { Icon(if (p?.favorite == true) Icons.Default.Star else Icons.Default.StarBorder, "Favourite", tint = JX.Amber) }
        }
        Text(w.meaning, color = JX.Text)
        if (hindi) Text("हिंदी: ${w.hindi}", color = JX.Text2)
        Text("“${w.example}”", color = JX.Text2, fontWeight = FontWeight.Light)
        if (w.synonyms.isNotEmpty()) Muted("Similar: ${w.synonyms}")
    }
}

@Composable
fun FlashcardsScreen(hub: Hub, back: () -> Unit) {
    val hindi by hub.settings.flow(Settings.HINDI_HELP, true).collectAsState(true)
    val today = LocalDate.now().toEpochDay()
    val deck = remember {
        mutableStateListOf<Word>().also { d ->
            hub.launch {
                val all = hub.db.english().allVocab().associateBy { it.word }
                val dueW = EnglishContent.words.filter { all[it.word]?.let { p -> p.due <= today } ?: false }
                val fresh = EnglishContent.words.filter { it.word !in all }.take((10 - dueW.size).coerceAtLeast(3))
                d.addAll((dueW + fresh).take(15))
            }
        }
    }
    var i by remember { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(false) }
    var known by remember { mutableIntStateOf(0) }
    val start = remember { System.currentTimeMillis() }
    var saved by remember { mutableStateOf(false) }
    Screen("Flashcards", back) {
        val w = deck.getOrNull(i)
        if (w == null) {
            if (deck.isNotEmpty() && !saved) { saved = true; hub.launch { hub.learning.record("vocab", "flashcards", known, deck.size, ((System.currentTimeMillis() - start) / 1000).toInt()) } }
            item { EmptyState(Icons.Default.Celebration, if (deck.isEmpty()) "Loading…" else "Review done!", if (deck.isEmpty()) "" else "You knew $known of ${deck.size} words. Words you missed come back sooner.") }
            if (deck.isNotEmpty()) item { PrimaryButton("Done", Modifier.fillMaxWidth()) { back() } }
            return@Screen
        }
        item { Muted("Card ${i + 1} of ${deck.size}") }
        item {
            JCard(Modifier.fillMaxWidth().heightIn(min = 240.dp), onClick = { flipped = !flipped }) {
                Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(w.word, style = MaterialTheme.typography.displaySmall, color = JX.Text)
                    if (!flipped) Muted("Tap to see the meaning")
                    else {
                        Text(w.meaning, style = MaterialTheme.typography.titleMedium, color = JX.Text)
                        if (hindi) Text(w.hindi, color = JX.Text2)
                        Text("“${w.example}”", color = JX.Text2)
                    }
                }
            }
        }
        item { GhostButton("Listen", Modifier.fillMaxWidth()) { hub.speak(w.word) } }
        if (flipped) item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("I didn't know", Modifier.weight(1f), color = JX.Red) { hub.launch { hub.learning.reviewWord(w.word, false) }; flipped = false; i++ }
                PrimaryButton("I knew it", Modifier.weight(1f)) { known++; hub.launch { hub.learning.reviewWord(w.word, true) }; flipped = false; i++ }
            }
        }
    }
}

@Composable
fun VocabQuizScreen(hub: Hub, back: () -> Unit) {
    val ex = remember {
        EnglishContent.words.shuffled().take(8).map { w ->
            val wrong = EnglishContent.words.filter { it.word != w.word }.shuffled().take(3).map { it.meaning }
            val opts = (wrong + w.meaning).shuffled()
            Ex.Choice("What does “${w.word}” mean?", opts, opts.indexOf(w.meaning), "${w.word}: ${w.meaning}. Example: ${w.example}") to w.word
        }
    }
    ExercisePlayer(hub, "Word quiz", "", ex.map { it.first }, "vocab", "quiz", "Vocabulary", back,
        onCorrect = { idx -> hub.learning.reviewWord(ex[idx].second, true) })
}

// ---------------- Grammar ----------------

@Composable
fun GrammarTopicsScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val events by hub.learning.events.collectAsState(emptyList())
    val best = events.filter { it.kind == "grammar" && it.total > 0 }.groupBy { it.ref }.mapValues { (_, l) -> l.maxOf { it.correct * 100 / it.total } }
    Screen("Grammar", back) {
        item { Muted("Each topic has a short explanation, examples and a practice quiz. Mistakes go to your notebook.") }
        items(Curriculum.grammar) { t ->
            JCard(onClick = { go("gtopic/${t.id}") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(t.title, style = MaterialTheme.typography.titleMedium, color = JX.Text); Muted("${t.practice.size} practice questions") }
                    best[t.id]?.let { Pill("Best $it%", if (it >= 60) JX.Green else JX.Amber) }
                }
            }
        }
    }
}

@Composable
fun GrammarTopicScreen(hub: Hub, id: String, back: () -> Unit) {
    val t = Curriculum.grammar.firstOrNull { it.id == id }
    val hindiPref by hub.settings.flow(Settings.HINDI_HELP, true).collectAsState(true)
    var hindi by remember(hindiPref) { mutableStateOf(hindiPref) }
    var practising by remember { mutableStateOf(false) }
    if (t == null) { Screen("Grammar", back) { item { EmptyState(Icons.Default.MenuBook, "Topic not found", "") } }; return }
    if (practising) { ExercisePlayer(hub, t.title, "", t.practice, "grammar", t.id, "Grammar", back = { practising = false }); return }
    Screen(t.title, back) {
        item {
            JCard {
                Text("Explanation", color = JX.Text2, style = MaterialTheme.typography.labelSmall)
                Text(t.explanation, color = JX.Text)
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(hindi, { hindi = it }); Spacer(Modifier.width(8.dp)); Text("Show Hindi explanation", color = JX.Text2) }
                if (hindi) Text(t.hindi, color = JX.Text)
            }
        }
        item { SectionTitle("Examples") }
        items(t.examples) { e -> JCard(onClick = { hub.speak(e) }) { Row(verticalAlignment = Alignment.CenterVertically) { Text(e, color = JX.Text, modifier = Modifier.weight(1f)); Icon(Icons.Default.VolumeUp, "Listen", tint = JX.Primary) } } }
        item { PrimaryButton("Practise (${t.practice.size} questions)", Modifier.fillMaxWidth()) { practising = true } }
    }
}

// ---------------- Speaking ----------------

@Composable
fun SpeakingScreen(hub: Hub, back: () -> Unit) {
    val level = rememberLevel(hub)
    var shown by remember(level) { mutableStateOf(level) }
    val list = Curriculum.speaking[shown].orEmpty()
    var i by remember(shown) { mutableIntStateOf(0) }
    var ok by remember(shown) { mutableIntStateOf(0) }
    val history = remember { mutableStateListOf<Pair<String, String>>() }
    Screen("Speaking practice", back) {
        item { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Level.entries.forEach { l -> FilterChip(shown == l, { shown = l }, { Text(l.title, style = MaterialTheme.typography.labelSmall) }) } } }
        item { Muted("Listen, then say the sentence. The app checks which words the speech recogniser understood. Needs microphone permission; recognition may use Google's service depending on your phone.") }
        val s = list.getOrNull(i)
        if (s == null) {
            item { EmptyState(Icons.Default.Celebration, "Set finished", "$ok of ${list.size} sentences fully recognised.") }
            item { PrimaryButton("Practise again", Modifier.fillMaxWidth()) { i = 0; ok = 0 } }
        } else item {
            key(shown, i) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Muted("Sentence ${i + 1} of ${list.size}")
                    var tried by remember { mutableStateOf(false) }
                    SpeakTask(hub, s, enabled = true, onResult = { all, heard ->
                        tried = true; history.add(0, s to heard)
                        hub.launch { hub.learning.record("speak", "s_${shown.name}_$i", if (all) 1 else 0, 1, 20) }
                        if (all) ok++ else hub.launch { hub.learning.saveMistake(heard, s, "Some words were not recognised. Listen again and speak slowly.", "Speaking") }
                    })
                    if (tried) PrimaryButton("Next sentence", Modifier.fillMaxWidth()) { i++ }
                }
            }
        }
        if (history.isNotEmpty()) { item { SectionTitle("This session") }; items(history.take(10)) { (t, h) -> JCard { Text(t, color = JX.Text); Muted("Heard: $h") } } }
    }
}

// ---------------- Listening ----------------

@Composable
fun ListeningListScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val events by hub.learning.events.collectAsState(emptyList())
    val done = events.filter { it.kind == "listen" && it.correct > 0 }.map { it.ref }.toSet()
    Screen("Listening", back) {
        item { Muted("Uses your phone's text-to-speech voice (works offline if an English voice is installed).") }
        Level.entries.forEach { l ->
            val its = Curriculum.listening.filter { it.level == l }
            if (its.isNotEmpty()) { item { SectionTitle(l.title) }; items(its) { it2 ->
                JCard(onClick = { go("listen/${it2.id}") }) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Headphones, null, tint = JX.Cyan); Spacer(Modifier.width(12.dp)); Text(it2.title, color = JX.Text, modifier = Modifier.weight(1f)); if (it2.id in done) Pill("Done", JX.Green) } }
            } }
        }
    }
}

@Composable
fun ListeningScreen(hub: Hub, id: String, back: () -> Unit) {
    val li = Curriculum.listening.firstOrNull { it.id == id } ?: run { back(); return }
    var speed by remember { mutableFloatStateOf(1f) }
    var answered by remember { mutableStateOf<Boolean?>(null) }
    var plays by remember { mutableIntStateOf(0) }
    val start = remember { System.currentTimeMillis() }
    DisposableEffect(Unit) { onDispose { hub.voice.stopSpeaking() } }
    Screen(li.title, back) {
        item {
            JCard {
                Text("Listen carefully", style = MaterialTheme.typography.titleMedium, color = JX.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(if (plays == 0) "Play" else "Play again", Modifier.weight(1f), icon = Icons.Default.PlayArrow) { plays++; hub.speak(li.transcript, speed) }
                    GhostButton("Stop", Modifier.weight(0.6f)) { hub.voice.stopSpeaking() }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Speed", color = JX.Text2)
                    listOf(0.6f, 0.8f, 1f, 1.2f).forEach { s -> FilterChip(speed == s, { speed = s }, { Text("${s}x") }) }
                }
            }
        }
        item { Text(li.question, style = MaterialTheme.typography.titleMedium, color = JX.Text) }
        if (answered == null) item {
            ChoiceList(li.options, enabled = plays > 0) { i ->
                val ok = i == li.answer; answered = ok
                hub.launch {
                    hub.learning.record("listen", li.id, if (ok) 1 else 0, 1, ((System.currentTimeMillis() - start) / 1000).toInt())
                    if (!ok) hub.learning.saveMistake("${li.question} → ${li.options[i]}", li.options[li.answer], "Listen again and read the transcript.", "Listening")
                }
            }
            if (plays == 0) Muted("Play the audio first.")
        } else {
            item { Pill(if (answered == true) "Correct" else "Answer: ${li.options[li.answer]}", if (answered == true) JX.Green else JX.Red) }
            item { JCard { Text("Transcript", color = JX.Text2, style = MaterialTheme.typography.labelSmall); Text(li.transcript, color = JX.Text) } }
            item { SectionTitle("Useful words") }
            items(li.words) { (w, m) -> JCard(onClick = { hub.speak(w) }) { Text(w, color = JX.Text, fontWeight = FontWeight.SemiBold); Muted(m) } }
            item { GhostButton("Try again", Modifier.fillMaxWidth()) { answered = null } }
        }
    }
}

// ---------------- Writing ----------------

@Composable
fun WritingListScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    Screen("Writing", back) {
        item { Muted("Write, then get corrections sentence by sentence. Your original text is always kept.") }
        items(Curriculum.writing) { t -> JCard(onClick = { go("write/${t.id}") }) { Pill(t.type, JX.Violet); Text(t.prompt, color = JX.Text); Muted("At least ${t.minWords} words") } }
    }
}

@Composable
fun WritingScreen(hub: Hub, id: String, back: () -> Unit) {
    val task = Curriculum.writing.firstOrNull { it.id == id } ?: run { back(); return }
    var text by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GrammarResult>?>(null) }
    var ai by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    val llm by hub.llm.state.collectAsState()
    val start = remember { System.currentTimeMillis() }
    val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
    Screen(task.type, back) {
        item { JCard { Text(task.prompt, color = JX.Text, style = MaterialTheme.typography.titleMedium); Muted("Tip: ${task.hint}") } }
        item {
            OutlinedTextField(text, { text = it.take(4000); results = null }, Modifier.fillMaxWidth().heightIn(min = 180.dp), label = { Text("Your writing") }, shape = RoundedCornerShape(16.dp))
            Muted("$words / ${task.minWords} words")
        }
        item {
            PrimaryButton("Check my writing", Modifier.fillMaxWidth(), enabled = words > 0) {
                val sentences = text.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
                val r = sentences.map { GrammarChecker.check(it) }; results = r
                val bad = r.filter { it.hasErrors }
                hub.launch {
                    bad.forEach { g -> g.issues.firstOrNull()?.let { hub.learning.saveMistake(g.original, g.corrected, it.explanation, "Writing") } }
                    hub.learning.record("write", task.id, r.size - bad.size, r.size, ((System.currentTimeMillis() - start) / 1000).toInt(), completed = words >= task.minWords)
                }
            }
        }
        results?.let { r ->
            item { SectionTitle("Your original") }
            item { JCard { Text(text, color = JX.Text) } }
            item { SectionTitle("Corrected version") }
            item { JCard { Text(r.joinToString(" ") { it.corrected }, color = JX.Green, fontWeight = FontWeight.SemiBold) } }
            val bad = r.filter { it.hasErrors }
            item { SectionTitle(if (bad.isEmpty()) "No rule-based mistakes found" else "Explanations (${bad.size})") }
            items(bad) { CorrectionCard(it) }
            if (words < task.minWords) item { Muted("Try to write at least ${task.minWords} words to complete this task.") }
            item {
                JCard {
                    Text("Improved version (AI)", color = JX.Text2, style = MaterialTheme.typography.labelSmall)
                    if (llm !is com.jarvisx.ai.LlmState.Ready) Muted("Load an AI model in Models to get a rewritten, more natural version. Rule-based corrections above work without it.")
                    else if (ai.isEmpty()) GhostButton(if (aiBusy) "Writing…" else "Suggest an improved version", enabled = !aiBusy) {
                        aiBusy = true
                        hub.launch {
                            try { hub.llm.generate(listOf(com.jarvisx.ai.Turn("system", "You are a kind English writing teacher. Rewrite the learner's text in clear, natural English at the same length. Output only the rewritten text."), com.jarvisx.ai.Turn("user", text))).collect { ai += it } }
                            catch (e: Exception) { hub.say("AI error: ${e.message}") } finally { aiBusy = false }
                        }
                    } else Text(ai.trim(), color = JX.Text)
                }
            }
        }
    }
}

// ---------------- Roleplay ----------------

@Composable
fun RoleplaysScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val icons = mapOf("rp_food" to Icons.Default.Restaurant, "rp_shop" to Icons.Default.ShoppingBag, "rp_airport" to Icons.Default.Flight, "rp_hotel" to Icons.Default.Hotel,
        "rp_interview" to Icons.Default.Work, "rp_office" to Icons.Default.Business, "rp_phone" to Icons.Default.Phone, "rp_directions" to Icons.Default.Map, "rp_support" to Icons.Default.SupportAgent)
    Screen("Roleplay", back) {
        item { Muted("Practise real situations with the AI teacher. End the scene to get a feedback report. A loaded AI model gives full conversations; without one you still get grammar corrections.") }
        items(Curriculum.roleplays) { r ->
            JCard(onClick = { go("english/${r.id}") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icons[r.id] ?: Icons.Default.Forum, null, tint = JX.Orange); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(r.title, style = MaterialTheme.typography.titleMedium, color = JX.Text); Muted("Useful: ${r.phrases.first()}") }
                }
            }
        }
    }
}

// ---------------- Mistakes ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MistakesScreen(hub: Hub, back: () -> Unit, go: (String) -> Unit) {
    val all by hub.db.english().mistakes().collectAsState(emptyList())
    val cats = listOf("All", "Grammar", "Vocabulary", "Sentence formation", "Spelling", "Listening", "Speaking", "Writing")
    var cat by remember { mutableStateOf("All") }
    var confirm by remember { mutableStateOf(false) }
    fun group(m: Mistake) = when {
        m.category in cats -> m.category
        m.category.contains("spell", true) -> "Spelling"
        m.category.contains("vocab", true) || m.category.contains("word", true) -> "Vocabulary"
        else -> "Grammar"
    }
    val shown = all.filter { cat == "All" || group(it) == cat }
    Screen("Mistake notebook", back, actions = { if (all.isNotEmpty()) IconButton(onClick = { confirm = true }) { Icon(Icons.Default.DeleteSweep, "Delete all mistakes", tint = JX.Text) } }) {
        item { PrimaryButton("Practise my mistakes", Modifier.fillMaxWidth(), enabled = all.isNotEmpty(), icon = Icons.Default.FitnessCenter) { go("mistakepractice") } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { cats.forEach { c -> val n = if (c == "All") all.size else all.count { group(it) == c }; FilterChip(cat == c, { cat = c }, { Text("$c ($n)") }) } } }
        if (shown.isEmpty()) item { EmptyState(Icons.Default.CheckCircle, "No mistakes here", "Mistakes from lessons, chats and writing are saved here automatically.") }
        items(shown, key = { it.id }) { m ->
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(group(m), JX.Violet); Spacer(Modifier.width(8.dp))
                    Text("×${m.count}", color = JX.Text2); Spacer(Modifier.weight(1f))
                    Pill(if (m.reviewed > 0) "Reviewed ${m.reviewed}" else "Not reviewed", if (m.reviewed > 0) JX.Green else JX.Amber)
                    IconButton(onClick = { hub.launch { hub.db.english().deleteMistake(m) } }) { Icon(Icons.Default.Delete, "Delete", tint = JX.Text2) }
                }
                Text(m.wrong, color = JX.Red, textDecoration = TextDecoration.LineThrough)
                Text(m.right, color = JX.Green, fontWeight = FontWeight.SemiBold)
                Text(m.rule, color = JX.Text2)
                Muted(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(m.time)))
            }
        }
    }
    if (confirm) ConfirmDialog("Delete all mistakes?", "This removes your whole mistake history. It can't be undone.", "Delete", danger = true, onDismiss = { confirm = false }) { confirm = false; hub.launch { hub.db.english().clearMistakes() } }
}

@Composable
fun MistakePracticeScreen(hub: Hub, back: () -> Unit) {
    var items by remember { mutableStateOf<List<Mistake>?>(null) }
    LaunchedEffect(Unit) { items = hub.db.learn().mistakesToPractise(10) }
    val l = items ?: return
    if (l.isEmpty()) { Screen("Practise mistakes", back) { item { EmptyState(Icons.Default.CheckCircle, "Nothing to practise", "You have no saved mistakes.") } }; return }
    val ex = remember(l) { l.map { m -> Ex.Fix("Rewrite the sentence correctly", m.wrong.substringAfter(" → ").ifBlank { m.wrong }, listOf(m.right), m.rule) } }
    ExercisePlayer(hub, "Practise my mistakes", "Fix sentences you got wrong before.", ex, "mistakes", "practice", "Grammar", back,
        onCorrect = { idx -> val m = l[idx]; hub.db.english().updateMistake(m.copy(reviewed = m.reviewed + 1)) })
}
