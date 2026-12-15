package com.jarvisx.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvisx.english.*
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import com.jarvisx.voice.MicState

/** The text shown as "correct answer" for an exercise. */
fun answerText(e: Ex): String = when (e) {
    is Ex.Choice -> e.options[e.answer]
    is Ex.Fill -> e.accepted.first()
    is Ex.Translate -> e.accepted.first()
    is Ex.Arrange -> e.sentence
    is Ex.Listen -> e.options[e.answer]
    is Ex.Speak -> e.sentence
    is Ex.Match -> e.pairs.joinToString(" · ") { "${it.first} = ${it.second}" }
    is Ex.Fix -> e.accepted.first()
}

fun questionText(e: Ex): String = when (e) {
    is Ex.Fix -> e.wrong
    is Ex.Listen -> e.audio
    is Ex.Speak -> e.sentence
    is Ex.Arrange -> e.sentence
    else -> e.prompt
}

private fun categoryOf(e: Ex, fallback: String) = when (e) {
    is Ex.Listen -> "Listening"; is Ex.Speak -> "Speaking"; is Ex.Match -> "Vocabulary"; is Ex.Arrange -> "Sentence formation"
    is Ex.Translate -> "Sentence formation"; else -> fallback
}

/**
 * Plays a list of exercises with instant feedback, explanations and a retry option, then saves the result.
 * [kind]/[ref] identify the activity in the progress data. Wrong answers go to the Mistake Notebook.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePlayer(
    hub: Hub, title: String, objective: String, exercises: List<Ex>, kind: String, ref: String, mistakeCategory: String, back: () -> Unit,
    onCorrect: suspend (Int) -> Unit = {}, onFinished: suspend (correct: Int, total: Int) -> Unit = { _, _ -> },
) {
    var round by remember { mutableIntStateOf(0) }
    var index by remember(round) { mutableIntStateOf(0) }
    var correct by remember(round) { mutableIntStateOf(0) }
    var skipped by remember(round) { mutableIntStateOf(0) }
    var feedback by remember(round) { mutableStateOf<Pair<Boolean, String>?>(null) }
    var tries by remember(round) { mutableIntStateOf(0) }
    var started by remember(round) { mutableLongStateOf(System.currentTimeMillis()) }
    var result by remember(round) { mutableStateOf<Triple<Int, Int, Int>?>(null) } // correct, total, xp
    val ex = exercises.getOrNull(index)

    fun finish() {
        val total = exercises.size - skipped
        val secs = ((System.currentTimeMillis() - started) / 1000).toInt()
        hub.launch {
            val xp = hub.learning.record(kind, ref, correct, total, secs, completed = total > 0 && correct * 10 >= total * 6)
            onFinished(correct, total)
            result = Triple(correct, total, xp)
        }
    }
    fun submit(ok: Boolean, given: String) {
        val e = ex ?: return
        tries++
        if (ok) { if (tries == 1) correct++; hub.launch { onCorrect(index) } }
        else hub.launch { hub.learning.saveMistake(if (e is Ex.Fix) e.wrong else "${e.prompt} → $given", answerText(e), e.explain, categoryOf(e, mistakeCategory)) }
        feedback = ok to e.explain
    }
    fun next() { feedback = null; tries = 0; if (index + 1 >= exercises.size) finish() else index++ }

    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(title = { Column { Text(title, style = MaterialTheme.typography.titleMedium); if (result == null) Text("${(index + 1).coerceAtMost(exercises.size)} of ${exercises.size}", style = MaterialTheme.typography.bodySmall, color = JX.Text2) } },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.Default.Close, "Close lesson") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = JX.Text, navigationIconContentColor = JX.Text))
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 20.dp)) {
            LinearProgressIndicator(progress = { if (result != null) 1f else index.toFloat() / exercises.size }, Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)), color = JX.Green, trackColor = JX.Line)
            Spacer(Modifier.height(16.dp))
            val r = result
            if (r != null) { ResultView(r.first, r.second, r.third, onRetry = { round++ }, onDone = back); return@Column }
            if (ex == null) { EmptyState(Icons.Default.School, "Nothing here", "This activity has no exercises."); return@Column }
            if (index == 0 && objective.isNotEmpty()) Text("Goal: $objective", color = JX.Text2, style = MaterialTheme.typography.bodyMedium)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                key(index, round) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        ExerciseView(hub, ex, enabled = feedback == null, onSubmit = ::submit, onSkip = { skipped++; next() })
                    }
                }
            }
            feedback?.let { (ok, why) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(18.dp)).background((if (ok) JX.Green else JX.Red).copy(alpha = 0.12f))
                    .border(1.dp, (if (ok) JX.Green else JX.Red).copy(alpha = 0.6f), RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Cancel, null, tint = if (ok) JX.Green else JX.Red)
                        Spacer(Modifier.width(8.dp))
                        Text(if (ok) (if (tries == 1) "Correct!" else "Correct now (not counted for score)") else "Not quite", color = JX.Text, fontWeight = FontWeight.Bold)
                    }
                    if (!ok) Text("Correct answer: ${answerText(ex)}", color = JX.Text)
                    Text(why, color = JX.Text2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!ok) GhostButton("Try again", Modifier.weight(1f)) { feedback = null }
                        PrimaryButton("Continue", Modifier.weight(1f)) { next() }
                    }
                }
            } ?: Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ResultView(correct: Int, total: Int, xp: Int, onRetry: () -> Unit, onDone: () -> Unit) {
    val pct = if (total == 0) 0 else correct * 100 / total
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (pct >= 60) Icons.Default.EmojiEvents else Icons.Default.Replay, null, tint = if (pct >= 60) JX.Amber else JX.Primary, modifier = Modifier.size(72.dp))
        Text(if (pct >= 60) "Lesson complete!" else "Keep practising", style = MaterialTheme.typography.headlineSmall, color = JX.Text)
        Text("$correct of $total correct on the first try ($pct%)", color = JX.Text2)
        Pill("+$xp XP", JX.Green)
        if (pct < 60) Muted("Score 60% or more to complete this lesson and unlock the next one.")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Retry", Modifier.weight(1f)) { onRetry() }
            PrimaryButton("Done", Modifier.weight(1f)) { onDone() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseView(hub: Hub, ex: Ex, enabled: Boolean, onSubmit: (Boolean, String) -> Unit, onSkip: () -> Unit) {
    Text(when (ex) { is Ex.Translate -> "Translate into English"; is Ex.Fix -> "Rewrite the sentence correctly"; else -> ex.prompt }, style = MaterialTheme.typography.titleLarge, color = JX.Text)
    when (ex) {
        is Ex.Choice -> ChoiceList(ex.options, enabled) { i -> onSubmit(i == ex.answer, ex.options[i]) }
        is Ex.Fill -> TypeAnswer(enabled, "Your answer") { onSubmit(Answers.matches(it, ex.accepted), it) }
        is Ex.Translate -> { BigQuote(ex.prompt); TypeAnswer(enabled, "English sentence") { onSubmit(Answers.matches(it, ex.accepted), it) } }
        is Ex.Fix -> { BigQuote(ex.wrong, JX.Red); TypeAnswer(enabled, "Correct sentence", initial = ex.wrong) { onSubmit(Answers.matches(it, ex.accepted), it) } }
        is Ex.Arrange -> ArrangeWords(ex.sentence, enabled) { onSubmit(Answers.matches(it, listOf(ex.sentence)), it) }
        is Ex.Listen -> {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Play", icon = Icons.Default.PlayArrow) { hub.speak(ex.audio) }
                GhostButton("Slow") { hub.speak(ex.audio, 0.6f) }
            }
            LaunchedEffect(ex) { hub.speak(ex.audio) }
            ChoiceList(ex.options, enabled) { i -> onSubmit(i == ex.answer, ex.options[i]) }
        }
        is Ex.Speak -> SpeakTask(hub, ex.sentence, enabled, onResult = { ok, heard -> onSubmit(ok, heard) }, onSkip = onSkip)
        is Ex.Match -> MatchPairs(ex.pairs, enabled) { mistakes -> onSubmit(mistakes == 0, "$mistakes wrong matches") }
    }
}

@Composable
private fun BigQuote(t: String, color: Color = JX.Text) {
    Text("“$t”", style = MaterialTheme.typography.titleLarge, color = color, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(JX.Card2).padding(16.dp))
}

@Composable
fun ChoiceList(options: List<String>, enabled: Boolean, onPick: (Int) -> Unit) {
    var sel by remember(options) { mutableIntStateOf(-1) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEachIndexed { i, o ->
            val on = sel == i
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(if (on) JX.Primary.copy(alpha = 0.14f) else JX.Card)
                .border(if (on) 2.dp else 1.dp, if (on) JX.Primary else JX.Line, RoundedCornerShape(16.dp)).clickable(enabled = enabled) { sel = i }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) { Text(o, color = JX.Text, style = MaterialTheme.typography.bodyLarge) }
        }
        PrimaryButton("Check", Modifier.fillMaxWidth(), enabled = enabled && sel >= 0) { onPick(sel) }
    }
}

@Composable
private fun TypeAnswer(enabled: Boolean, label: String, initial: String = "", onCheck: (String) -> Unit) {
    var t by remember(initial, label) { mutableStateOf(initial) }
    OutlinedTextField(t, { t = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(label) }, enabled = enabled, shape = RoundedCornerShape(16.dp), minLines = 2)
    PrimaryButton("Check", Modifier.fillMaxWidth(), enabled = enabled && t.isNotBlank()) { onCheck(t) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArrangeWords(sentence: String, enabled: Boolean, onCheck: (String) -> Unit) {
    val words = remember(sentence) { sentence.split(' ').mapIndexed { i, w -> i to w }.shuffled().let { s -> if (s.map { it.first } == s.indices.toList() && s.size > 1) s.asReversed().toList() else s } }
    val picked = remember(sentence) { mutableStateListOf<Pair<Int, String>>() }
    Text(if (picked.isEmpty()) "Tap the words below" else picked.joinToString(" ") { it.second }, style = MaterialTheme.typography.titleMedium, color = if (picked.isEmpty()) JX.Muted else JX.Text,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp)).background(JX.Card2).clickable(enabled = enabled && picked.isNotEmpty()) { picked.removeAt(picked.lastIndex) }.padding(16.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        words.filter { it !in picked }.forEach { w ->
            Text(w.second, color = JX.Text, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(JX.Card).border(1.dp, JX.Line, RoundedCornerShape(12.dp))
                .clickable(enabled = enabled) { picked += w }.padding(horizontal = 14.dp, vertical = 10.dp))
        }
    }
    Muted("Tap the sentence to remove the last word.")
    PrimaryButton("Check", Modifier.fillMaxWidth(), enabled = enabled && picked.size == words.size) { onCheck(picked.joinToString(" ") { it.second }) }
}

@Composable
private fun MatchPairs(pairs: List<Pair<String, String>>, enabled: Boolean, onDone: (Int) -> Unit) {
    val rights = remember(pairs) { pairs.map { it.second }.shuffled() }
    var left by remember(pairs) { mutableStateOf<String?>(null) }
    val done = remember(pairs) { mutableStateListOf<String>() }
    var mistakes by remember(pairs) { mutableIntStateOf(0) }
    var wrongFlash by remember(pairs) { mutableStateOf<String?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pairs.forEach { (l, _) -> MatchCell(l, selected = left == l, done = l in done, wrong = false, enabled = enabled) { left = l } }
        }
        Column(Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rights.forEach { r ->
                val owner = pairs.first { it.second == r }.first
                MatchCell(r, selected = false, done = owner in done, wrong = wrongFlash == r, enabled = enabled && left != null) {
                    val l = left ?: return@MatchCell
                    if (pairs.any { it.first == l && it.second == r }) { done += l; left = null; wrongFlash = null; if (done.size == pairs.size) onDone(mistakes) }
                    else { mistakes++; wrongFlash = r }
                }
            }
        }
    }
    if (mistakes > 0) Muted("Wrong matches: $mistakes")
}

@Composable
private fun MatchCell(t: String, selected: Boolean, done: Boolean, wrong: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = when { done -> JX.Green; wrong -> JX.Red; selected -> JX.Primary; else -> JX.Line }
    Text(t, color = if (done) JX.Text2 else JX.Text, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(if (done) JX.Green.copy(alpha = 0.10f) else JX.Card)
            .border(if (selected || wrong) 2.dp else 1.dp, c, RoundedCornerShape(14.dp)).clickable(enabled = enabled && !done, onClick = onClick).padding(12.dp))
}

/** Say a sentence; compares recognised words with the target. Shown as word matching, never as a pronunciation score. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeakTask(hub: Hub, sentence: String, enabled: Boolean, onResult: (Boolean, String) -> Unit, onSkip: (() -> Unit)? = null) {
    val mic by hub.voice.state.collectAsState()
    val partial by hub.voice.partial.collectAsState()
    var match by remember(sentence) { mutableStateOf<SpeechMatch.Result?>(null) }
    var heard by remember(sentence) { mutableStateOf("") }
    val start = rememberMicStarter(hub) {
        hub.voice.listen("en-IN", 10, { h -> if (h != null) { heard = h.text; val m = SpeechMatch.compare(sentence, h.text); match = m; onResult(m.allMatched, h.text) } else hub.say("I didn't hear anything. Try again.") }, { hub.say(it) })
    }
    DisposableEffect(sentence) { onDispose { hub.voice.stopListening() } }
    BigQuote(sentence)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GhostButton("Listen", Modifier.weight(1f)) { hub.speak(sentence) }
        GhostButton("Slow", Modifier.weight(1f)) { hub.speak(sentence, 0.6f) }
    }
    val listening = mic == MicState.LISTENING
    PrimaryButton(if (listening) "Listening… tap to stop" else "Tap and speak", Modifier.fillMaxWidth().height(56.dp), enabled = enabled || match != null, icon = if (listening) Icons.Default.Stop else Icons.Default.Mic) {
        if (listening) hub.voice.stopListening() else start()
    }
    if (listening && partial.isNotEmpty()) Muted("Hearing: $partial")
    match?.let { m ->
        Text("Recognised words (${m.matched}/${m.total})", color = JX.Text2, style = MaterialTheme.typography.labelSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            m.target.forEach { t -> Pill(t.word, if (t.ok) JX.Green else JX.Red) }
        }
        if (m.extra.isNotEmpty()) Muted("Also heard: ${m.extra.joinToString(" ")}")
        Muted("This checks which words the speech recogniser understood. It is not a pronunciation score.")
    }
    if (onSkip != null && enabled) TextButton(onClick = onSkip) { Text("Can't speak now — skip", color = JX.Text2) }
}
