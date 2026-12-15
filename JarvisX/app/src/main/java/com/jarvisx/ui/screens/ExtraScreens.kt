package com.jarvisx.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarvisx.core.db.Memory
import com.jarvisx.tools.Calc
import com.jarvisx.tools.ToolCall
import com.jarvisx.tools.ToolOutcome
import com.jarvisx.tools.Units
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX

@Composable
fun TodoScreen(hub: Hub, back: () -> Unit) {
    val items by hub.db.memory().flowByKind("todo").collectAsState(emptyList())
    var text by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }
    Screen("To-do", back) {
        item { Muted("Stored encrypted on this phone. Voice: \"add milk to my list\", \"what's on my list\", \"mark milk done\".") }
        item { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(text, { text = it.take(120) }, Modifier.weight(1f), singleLine = true, label = { Text("New item") })
            PrimaryButton("Add", enabled = text.isNotBlank()) { val t = text.trim(); text = ""; hub.launch { hub.db.memory().upsert(Memory(kind = "todo", text = t)) } }
        } }
        if (items.isEmpty()) item { EmptyState(Icons.Default.Checklist, "Nothing to do", "Add an item above or ask Jarvis.") }
        items(items, key = { it.id }) { m -> JCard { Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(false, { hub.launch { hub.db.memory().delete(m); hub.say("Done: ${m.text}") } })
            Text(m.text, Modifier.weight(1f))
            IconButton(onClick = { hub.launch { hub.db.memory().delete(m) } }) { Icon(Icons.Default.Delete, "Delete", tint = JX.Red) }
        } } }
        if (items.isNotEmpty()) item { GhostButton("Clear list", Modifier.fillMaxWidth(), color = JX.Red) { clear = true } }
    }
    if (clear) ConfirmDialog("Clear the to-do list?", "All ${items.size} items are deleted.", "Clear", true, { clear = false }) { clear = false; hub.launch { hub.db.memory().clearKind("todo") } }
}

@Composable
fun QuickToolsScreen(hub: Hub, back: () -> Unit) {
    var expr by remember { mutableStateOf("") }
    var calcOut by remember { mutableStateOf<String?>(null) }
    var value by remember { mutableStateOf("1") }
    var from by remember { mutableStateOf("km") }
    var to by remember { mutableStateOf("miles") }
    var convOut by remember { mutableStateOf<String?>(null) }
    var brief by remember { mutableStateOf<String?>(null) }
    Screen("Quick Tools", back) {
        item { JCard {
            Text("Daily briefing", style = MaterialTheme.typography.titleMedium)
            Muted("Time, battery, to-dos, notifications (if allowed), Focus Mode and an English word of the day. Say \"good morning\" to Jarvis.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Show", Modifier.weight(1f)) { hub.launch { brief = (hub.tools.executor.execute(ToolCall("briefing", emptyMap())) as? ToolOutcome.Done)?.message } }
                GhostButton("Read aloud", Modifier.weight(1f)) { hub.launch {
                    val b = brief ?: (hub.tools.executor.execute(ToolCall("briefing", emptyMap())) as? ToolOutcome.Done)?.message ?: return@launch
                    brief = b; hub.voice.initTts { }; kotlinx.coroutines.delay(300); hub.voice.speak(b) } }
            }
            brief?.let { Text(it) }
        } }
        item { JCard {
            Text("Calculator", style = MaterialTheme.typography.titleMedium)
            Muted("Works offline. Try: 15% of 2400, sqrt of 144, (12+8)*3, 2^10, 25 times 4.")
            OutlinedTextField(expr, { expr = it.take(100); calcOut = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Expression") })
            PrimaryButton("=", Modifier.fillMaxWidth(), enabled = expr.isNotBlank()) {
                calcOut = try { Calc.format(Calc.eval(Calc.normalise(expr))) } catch (e: Exception) { "Error: ${e.message}" }
            }
            calcOut?.let { Text(it, style = MaterialTheme.typography.headlineSmall, color = if (it.startsWith("Error")) JX.Red else JX.Cyan) }
        } }
        item { JCard {
            Text("Unit converter", style = MaterialTheme.typography.titleMedium)
            Muted("km, miles, m, ft, inch, kg, lb, g, oz, l, ml, gallon, cup, kmph, mph, m/s, MB, GB, TB, seconds…days, °C, °F, K")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value, { value = it.take(20); convOut = null }, Modifier.weight(1f), singleLine = true, label = { Text("Value") })
                OutlinedTextField(from, { from = it.take(20); convOut = null }, Modifier.weight(1f), singleLine = true, label = { Text("From") })
                OutlinedTextField(to, { to = it.take(20); convOut = null }, Modifier.weight(1f), singleLine = true, label = { Text("To") })
            }
            PrimaryButton("Convert", Modifier.fillMaxWidth()) {
                convOut = try { Units.convert(value.toDoubleOrNull() ?: error("Value must be a number"), from, to) } catch (e: Exception) { "Error: ${e.message}" }
            }
            convOut?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = if (it.startsWith("Error")) JX.Red else JX.Cyan) }
        } }
    }
}
