package com.jarvisx.ui.screens

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.jarvisx.backup.BackupPart
import com.jarvisx.backup.BackupPayload
import com.jarvisx.backup.BackupReminderWorker
import com.jarvisx.comms.CallAnnouncer
import com.jarvisx.comms.JarvisNotificationListener
import com.jarvisx.comms.Sms
import com.jarvisx.core.db.Memory
import com.jarvisx.core.db.VaultItem
import com.jarvisx.core.prefs.Settings
import com.jarvisx.device.Reading
import com.jarvisx.english.GrammarChecker
import com.jarvisx.files.*
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

fun size(b: Long) = when { b < 1024 -> "$b B"; b < 1_048_576 -> "${b / 1024} KB"; b < 1_073_741_824 -> "%.1f MB".format(b / 1_048_576.0); else -> "%.2f GB".format(b / 1_073_741_824.0) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(hub: Hub, back: () -> Unit) {
    val folders by hub.files.folders.collectAsState(emptyList())
    var root by remember { mutableStateOf<GrantedFolder?>(null) }
    val stack = remember { mutableStateListOf<Pair<Uri, String>>() }
    var entries by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("name") }
    var confirmDel by remember { mutableStateOf<Entry?>(null) }
    var renaming by remember { mutableStateOf<Entry?>(null) }
    var newName by remember { mutableStateOf("") }
    var mkdir by remember { mutableStateOf(false) }
    var analysis by remember { mutableStateOf<FileAccess.Analysis?>(null) }
    var info by remember { mutableStateOf<Entry?>(null) }
    var copying by remember { mutableStateOf<Entry?>(null) }
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) hub.launch { hub.files.addFolder(uri) } }
    fun reload() { val r = root ?: return; val cur = stack.lastOrNull()?.first ?: r.uri; hub.launch { entries = hub.files.list(r, cur) } }
    LaunchedEffect(root, stack.size) { reload() }
    val shown = entries.filter { query.isBlank() || it.name.contains(query, true) }.let { l ->
        when (sort) { "size" -> l.sortedByDescending { it.size }; "date" -> l.sortedByDescending { it.modified }; "type" -> l.sortedBy { it.name.substringAfterLast('.', "") }; else -> l }
    }
    val r = root
    Screen(if (r == null) "Files" else (stack.lastOrNull()?.second ?: r.name), { if (r == null) back() else if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else { root = null; analysis = null } }) {
        if (r == null) {
            item { Muted("Jarvis can only see folders you pick here (Android's folder picker). Each folder starts read-only; turn on extra rights below.") }
            items(folders) { f ->
                JCard(onClick = { root = f; stack.clear() }) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Folder, null, tint = JX.Cyan); Spacer(Modifier.width(8.dp)); Text(f.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { hub.launch { hub.files.removeFolder(f) } }) { Icon(Icons.Default.LinkOff, "Remove access", tint = JX.Red) } }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FileCap.entries.forEach { c -> FilterChip(c in f.caps, { if (c != FileCap.READ) hub.launch { hub.files.setCaps(f, if (c in f.caps) f.caps - c else f.caps + c) } }, { Text(c.name.lowercase()) }) }
                    }
                }
            }
            item { PrimaryButton("Add folder", Modifier.fillMaxWidth(), icon = Icons.Default.CreateNewFolder) { pick.launch(null) } }
        } else {
            item {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Filter this folder") }, singleLine = true, trailingIcon = {
                    IconButton(onClick = { hub.launch { entries = hub.files.search(r, query) } }, enabled = query.isNotBlank()) { Icon(Icons.Default.Search, "Search all subfolders") }
                })
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("name", "size", "date", "type").forEach { s -> FilterChip(sort == s, { sort = s }, { Text(s) }) }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { mkdir = true; newName = "" }) { Icon(Icons.Default.CreateNewFolder, "New folder") }
                    IconButton(onClick = { hub.launch { hub.say("Analysing…"); analysis = hub.files.analyse(r) } }) { Icon(Icons.Default.PieChart, "Storage analysis") }
                }
            }
            analysis?.let { a -> item {
                JCard {
                    Text("Storage analysis", style = MaterialTheme.typography.titleMedium)
                    KV("Files", a.files.toString()); KV("Total", size(a.totalBytes))
                    a.byType.forEach { (t, b) -> KV(".$t", size(b)) }
                    Text("Largest", color = JX.Muted, style = MaterialTheme.typography.labelSmall); a.large.take(5).forEach { Muted("${it.name} · ${size(it.size)}") }
                    Text("Duplicates (${a.duplicates.size} groups)", color = JX.Muted, style = MaterialTheme.typography.labelSmall); a.duplicates.take(5).forEach { g -> Muted(g.joinToString { it.name } + " · ${size(g.first().size)}") }
                }
            } }
            if (shown.isEmpty()) item { EmptyState(Icons.Default.FolderOpen, "Empty", "No files here.") }
            items(shown, key = { it.uri.toString() }) { e ->
                JCard(onClick = { if (e.isDir) stack.add(e.uri to e.name) else info = e }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (e.isDir) Icons.Default.Folder else iconFor(e.name), null, tint = if (e.isDir) JX.Cyan else JX.Muted)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(e.name, maxLines = 1); Muted((if (e.isDir) "Folder" else size(e.size)) + " · " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(e.modified))) }
                        if (FileCap.RENAME in r.caps) IconButton(onClick = { renaming = e; newName = e.name }) { Icon(Icons.Default.Edit, "Rename") }
                        if (FileCap.DELETE in r.caps) IconButton(onClick = { confirmDel = e }) { Icon(Icons.Default.Delete, "Delete", tint = JX.Red) }
                    }
                }
            }
        }
    }
    info?.let { e ->
        val bmp = remember(e) { if (e.mime?.startsWith("image/") == true && e.size < 20_000_000) runCatching { ctx.contentResolver.openInputStream(e.uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) } }.getOrNull() else null }
        val text = remember(e) { if ((e.mime?.startsWith("text/") == true || e.name.endsWith(".txt") || e.name.endsWith(".md")) && e.size < 200_000) runCatching { ctx.contentResolver.openInputStream(e.uri)?.use { String(it.readBytes()).take(3000) } }.getOrNull() else null }
        AlertDialog(onDismissRequest = { info = null }, containerColor = JX.Card2, title = { Text(e.name) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 240.dp)) }
                text?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                KV("Size", size(e.size)); KV("Type", e.mime ?: e.name.substringAfterLast('.', "unknown")); KV("Modified", DateFormat.getDateTimeInstance().format(Date(e.modified)))
            }
        }, confirmButton = {
            Row {
                TextButton(onClick = { val rr = r ?: return@TextButton; hub.launch { hub.files.checkShare(rr); ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(e.mime ?: "*/*").putExtra(Intent.EXTRA_STREAM, e.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share")) } }) { Text("Share") }
                TextButton(onClick = { val rr = r ?: return@TextButton; hub.launch { hub.files.open(rr, e); ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(e.uri, e.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } }) { Text("Open") }
                TextButton(onClick = { copying = e; info = null }) { Text("Copy/Move") }
                TextButton(onClick = { info = null }) { Text("Close") }
            }
        })
    }
    copying?.let { e ->
        AlertDialog(onDismissRequest = { copying = null }, containerColor = JX.Card2, title = { Text("Copy or move ${e.name} to…") }, text = {
            Column { folders.filter { it.uri != r?.uri }.forEach { d -> Row(verticalAlignment = Alignment.CenterVertically) { Text(d.name, Modifier.weight(1f))
                TextButton(onClick = { val rr = r!!; copying = null; hub.launch { hub.files.copyTo(rr, e, d, false); hub.say("Copied") } }) { Text("Copy") }
                TextButton(onClick = { val rr = r!!; copying = null; hub.launch { hub.files.copyTo(rr, e, d, true); hub.say("Moved"); reload() } }) { Text("Move") } } }
                if (folders.size < 2) Muted("Add another folder first.") }
        }, confirmButton = { TextButton(onClick = { copying = null }) { Text("Cancel") } })
    }
    confirmDel?.let { e -> ConfirmDialog("Delete ${e.name}?", "This permanently deletes it from ${r?.name}. Android does not keep a recycle bin for this.", "Delete", true, { confirmDel = null }) { confirmDel = null; hub.launch { hub.files.delete(r!!, e); reload() } } }
    renaming?.let { e -> AlertDialog(onDismissRequest = { renaming = null }, containerColor = JX.Card2, title = { Text("Rename") }, text = { OutlinedTextField(newName, { newName = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { renaming = null; hub.launch { hub.files.rename(r!!, e, newName.trim()); reload() } }) { Text("Rename") } }, dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }) }
    if (mkdir) AlertDialog(onDismissRequest = { mkdir = false }, containerColor = JX.Card2, title = { Text("New folder") }, text = { OutlinedTextField(newName, { newName = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { mkdir = false; val rr = r!!; hub.launch { hub.files.mkdir(rr, stack.lastOrNull()?.first ?: rr.uri, newName.trim()); reload() } }) { Text("Create") } }, dismissButton = { TextButton(onClick = { mkdir = false }) { Text("Cancel") } })
}

fun iconFor(n: String) = when (n.substringAfterLast('.').lowercase()) {
    "jpg", "jpeg", "png", "webp", "gif", "heic" -> Icons.Default.Image; "mp4", "mkv", "mov", "3gp" -> Icons.Default.Movie; "mp3", "m4a", "wav", "ogg", "flac" -> Icons.Default.MusicNote
    "pdf" -> Icons.Default.PictureAsPdf; "zip", "rar", "7z" -> Icons.Default.FolderZip; "apk" -> Icons.Default.Android; "txt", "md", "doc", "docx" -> Icons.Default.Description; else -> Icons.Default.InsertDriveFile
}

@Composable
fun VaultScreen(hub: Hub, back: () -> Unit) {
    val items by hub.vault.items().collectAsState(emptyList())
    val ctx = LocalContext.current
    val activity = ctx as FragmentActivity
    var exportItem by remember { mutableStateOf<VaultItem?>(null) }
    var del by remember { mutableStateOf<VaultItem?>(null) }
    var preview by remember { mutableStateOf<Pair<VaultItem, android.graphics.Bitmap?>?>(null) }
    var unlockedAt by remember { mutableLongStateOf(0L) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> hub.launch { uris.forEach { hub.vault.import(it) }; if (uris.isNotEmpty()) hub.say("${uris.size} file(s) encrypted into the vault. You can now delete the originals.") } }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri -> val it = exportItem; exportItem = null; if (uri != null && it != null) hub.launch { hub.vault.export(it, uri); hub.say("Exported") } }
    // Vault auto-locks after 2 minutes; opening needs a fresh unlock.
    val open = System.currentTimeMillis() - unlockedAt < 120_000
    LaunchedEffect(unlockedAt) { if (unlockedAt > 0) { delay(120_000); unlockedAt = 0 } }
    fun reauth(then: () -> Unit) {
        if (hub.auth.biometricAvailable()) hub.auth.biometricPrompt(activity, "Open the vault") { ok, _ -> if (ok) { unlockedAt = System.currentTimeMillis(); then() } }
        else if (hub.auth.recentlyAuthenticated()) { unlockedAt = System.currentTimeMillis(); then() } else { hub.auth.lock() }
    }
    Screen("Private Vault", back) {
        item { Muted("Files you import are encrypted with AES-256-GCM using a key held in Android's Keystore. The vault protects only files inside it, not the rest of the phone. Uninstalling Jarvis or clearing its data destroys the key: make encrypted backups.") }
        if (!open) item {
            JCard { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Lock, null, tint = JX.Cyan); Spacer(Modifier.width(10.dp)); Text("${items.size} encrypted file(s)", Modifier.weight(1f)); PrimaryButton("Unlock") { reauth { } } } }
        } else {
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PrimaryButton("Import files", Modifier.weight(1f), icon = Icons.Default.Add) { importer.launch(arrayOf("*/*")) }; GhostButton("Lock", Modifier.weight(1f)) { unlockedAt = 0; hub.vault.clearPreviews() } } }
            if (items.isEmpty()) item { EmptyState(Icons.Default.EnhancedEncryption, "Vault is empty", "Import photos, videos or documents to encrypt them.") }
            items(items, key = { it.id }) { v ->
                JCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(iconFor(v.name), null, tint = JX.Cyan); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(v.name, maxLines = 1); Muted("${size(v.size)} · ${DateFormat.getDateInstance(DateFormat.SHORT).format(Date(v.added))}") }
                    }
                    Row {
                        TextButton(onClick = { hub.launch { val f = hub.vault.previewFile(v); val b = if (v.mime.startsWith("image/")) BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 }) else null; f.delete(); preview = v to b } }) { Text("Preview") }
                        TextButton(onClick = { hub.launch { hub.say(if (hub.vault.verify(v)) "Integrity OK" else "Integrity FAILED") } }) { Text("Verify") }
                        TextButton(onClick = { reauth { exportItem = v; exporter.launch(v.name) } }) { Text("Export") }
                        TextButton(onClick = { del = v }) { Text("Delete", color = JX.Red) }
                    }
                }
            }
        }
    }
    preview?.let { (v, b) -> AlertDialog(onDismissRequest = { preview = null }, containerColor = JX.Card2, title = { Text(v.name) }, text = {
        Column { if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxWidth()) else Muted("Preview is available for images. Export the file to open it in another app.") ; KV("SHA-256", v.sha256.take(24) + "…") } },
        confirmButton = { TextButton(onClick = { preview = null }) { Text("Close") } }) }
    del?.let { v -> ConfirmDialog("Delete ${v.name}?", "The encrypted file is erased from the vault. This cannot be undone.", "Delete", true, { del = null }) { del = null; hub.launch { hub.vault.delete(v) } } }
}

@Composable
fun HealthScreen(hub: Hub, back: () -> Unit) {
    var r by remember { mutableStateOf<List<Reading>>(emptyList()) }
    val server by hub.server.state.collectAsState()
    val llm by hub.llm.state.collectAsState()
    val nl by hub.notifications.connected.collectAsState()
    LaunchedEffect(Unit) { while (true) { r = hub.health.readings(); delay(3000) } }
    Screen("Device Health", back) {
        item { JCard { r.forEach { KV(it.label, it.value, it.note) } } }
        item { JCard {
            Text("Jarvis", style = MaterialTheme.typography.titleMedium)
            KV("App version", com.jarvisx.BuildConfig.VERSION_NAME); KV("AI model", llmLabel(llm))
            KV("Server", if (server.running) "Running (${if (server.lan) "LAN" else "localhost"})" else "Stopped")
            KV("Notification listener", if (nl) "Connected" else "Not connected")
            KV("Speech recognition", if (hub.voice.recognitionAvailable()) (if (hub.voice.onDeviceAvailable()) "On-device available" else "Available (may need internet)") else null)
        } }
        item { Muted("\"Not available\" means Android does not give this information to apps; nothing is estimated.") }
    }
}

@Composable
fun MemoryScreen(hub: Hub, back: () -> Unit) {
    val mems by hub.db.memory().flow().collectAsState(emptyList())
    val convs by hub.db.chat().conversations().collectAsState(emptyList())
    var edit by remember { mutableStateOf<Memory?>(null) }
    var text by remember { mutableStateOf("") }
    var clearAll by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> if (uri != null) hub.launch {
        hub.exportText(uri, mems.joinToString("\n") { "[${it.kind}] ${it.text}" }); hub.say("Memory exported")
    } }
    Screen("AI Memory", back) {
        item { Muted("Notes and instructions Jarvis uses when answering. Stored encrypted on this phone. Passwords, PINs and codes are never saved.") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PrimaryButton("Add", Modifier.weight(1f)) { edit = Memory(kind = "note", text = ""); text = "" }; GhostButton("Export", Modifier.weight(1f)) { exporter.launch("jarvis-memory.txt") } } }
        if (mems.isEmpty()) item { EmptyState(Icons.Default.Psychology, "No memories", "Say \"Remember that …\" or add one here.") }
        items(mems, key = { it.id }) { m ->
            JCard {
                Row(verticalAlignment = Alignment.CenterVertically) { Pill(m.kind, JX.Violet); Spacer(Modifier.weight(1f))
                    IconButton(onClick = { edit = m; text = m.text }) { Icon(Icons.Default.Edit, "Edit") }
                    IconButton(onClick = { hub.launch { hub.db.memory().delete(m) } }) { Icon(Icons.Default.Delete, "Delete", tint = JX.Red) } }
                Text(m.text)
            }
        }
        item { SectionTitle("Conversations") }
        items(convs) { c -> Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(c.conversation.replace("english:", "English · ")); Muted("${c.n} messages") }
            IconButton(onClick = { hub.launch { hub.db.chat().clear(c.conversation) } }) { Icon(Icons.Default.Delete, "Delete conversation", tint = JX.Red) } } }
        item { GhostButton("Clear all AI memory and chats", Modifier.fillMaxWidth(), color = JX.Red) { clearAll = true } }
    }
    edit?.let { m -> AlertDialog(onDismissRequest = { edit = null }, containerColor = JX.Card2, title = { Text(if (m.id == 0L) "New memory" else "Edit memory") }, text = { OutlinedTextField(text, { text = it }, minLines = 3) },
        confirmButton = { TextButton(onClick = {
            if (Regex("(?i)(password|passcode|\\bpin\\b|otp|cvv)").containsMatchIn(text)) { hub.say("Passwords and codes can't be stored in memory"); return@TextButton }
            edit = null; hub.launch { hub.db.memory().upsert(m.copy(text = text.trim().take(500))) } }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { edit = null }) { Text("Cancel") } }) }
    if (clearAll) ConfirmDialog("Clear everything?", "Deletes all memories and conversations. English progress is kept.", "Clear", true, { clearAll = false }) { clearAll = false; hub.launch { hub.db.memory().clear(); hub.db.chat().clearAll(); hub.log.log("security", "AI memory cleared by user") } }
}

@Composable
fun BackupScreen(hub: Hub, back: () -> Unit) {
    var parts by remember { mutableStateOf(BackupPart.entries.toSet() - BackupPart.VAULT) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var restorePw by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<BackupPayload, com.jarvisx.backup.BackupInfo>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val reminder by hub.settings.flow(androidx.datastore.preferences.core.intPreferencesKey("backup_days"), 0).collectAsState(0)
    val ctx = LocalContext.current
    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) { busy = true; val p = pw.toCharArray(); pw = ""; pw2 = ""
        hub.launch { try { hub.backup.create(uri, p, parts, com.jarvisx.BuildConfig.VERSION_NAME); hub.say("Backup saved and verified") } finally { busy = false } } } }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { busy = true; val p = restorePw.toCharArray()
        hub.launch { try { pending = hub.backup.inspect(uri, p) } finally { busy = false; p.fill('\u0000') } } } }
    Screen("Backup & Recovery", back) {
        item { Muted("Backups are encrypted with your backup password (AES-256-GCM) and saved only where you choose. Nothing is uploaded. Forgetting the password means the backup cannot be opened.") }
        item { JCard {
            Text("Create backup", style = MaterialTheme.typography.titleMedium)
            BackupPart.entries.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(p in parts, { parts = if (p in parts) parts - p else parts + p }); Text(p.title) } }
            Muted("Settings and the PIN are not included: you set them again on a new phone.")
            OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), label = { Text("Backup password (8+ chars)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), singleLine = true)
            OutlinedTextField(pw2, { pw2 = it }, Modifier.fillMaxWidth(), label = { Text("Repeat password") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), singleLine = true)
            PrimaryButton(if (busy) "Working…" else "Save encrypted backup", Modifier.fillMaxWidth(), enabled = !busy && parts.isNotEmpty() && pw.length >= 8 && pw == pw2) {
                if (!hub.auth.recentlyAuthenticated(600_000)) { hub.auth.lock(); return@PrimaryButton }
                creator.launch("jarvis-backup-${java.time.LocalDate.now()}.jxb")
            }
        } }
        item { JCard {
            Text("Restore", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(restorePw, { restorePw = it }, Modifier.fillMaxWidth(), label = { Text("Backup password") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), singleLine = true)
            GhostButton("Choose backup file", Modifier.fillMaxWidth(), enabled = !busy && restorePw.isNotEmpty()) { opener.launch(arrayOf("*/*")) }
        } }
        item { JCard {
            Text("Reminder", style = MaterialTheme.typography.titleMedium)
            Muted("Jarvis can remind you to back up. It never backs up by itself because it does not store your backup password.")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0 to "Off", 7 to "Weekly", 30 to "Monthly").forEach { (d, l) -> FilterChip(reminder == d, { hub.launch { hub.settings.set(androidx.datastore.preferences.core.intPreferencesKey("backup_days"), d); BackupReminderWorker.schedule(ctx, d) } }, { Text(l) }) } }
        } }
    }
    pending?.let { (p, info) -> ConfirmDialog("Restore this backup?", "Created ${DateFormat.getDateTimeInstance().format(Date(info.created))} by version ${info.appVersion}.\nContains: ${info.counts}.\nThe included categories on this phone will be REPLACED.", "Restore", true, { pending = null }) {
        pending = null; restorePw = ""; hub.launch { hub.backup.restore(p); hub.say("Restore complete") } } }
}

@Composable
fun CallsScreen(hub: Hub, back: () -> Unit) {
    var who by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var sms by remember { mutableStateOf<List<Sms>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<com.jarvisx.tools.ToolCall, String>?>(null) }
    val driving by hub.settings.flow(CallAnnouncer.DRIVING, false).collectAsState(false)
    val corrected = remember(msg) { if (msg.isBlank()) null else GrammarChecker.check(msg) }
    fun run(call: com.jarvisx.tools.ToolCall, ok: Boolean = false) = hub.launch {
        when (val r = hub.tools.executor.execute(call, ok)) {
            is com.jarvisx.tools.ToolOutcome.NeedsConfirmation -> confirm = r.call to r.prompt
            is com.jarvisx.tools.ToolOutcome.Done -> hub.say(r.message); is com.jarvisx.tools.ToolOutcome.Rejected -> hub.say(r.reason); is com.jarvisx.tools.ToolOutcome.Failed -> hub.say(r.reason)
        }
    }
    Screen("Calls & SMS", back) {
        item { JCard {
            Text("Call", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(who, { who = it }, Modifier.fillMaxWidth(), label = { Text("Contact name or number") }, singleLine = true)
            PrimaryButton("Call", Modifier.fillMaxWidth(), enabled = who.isNotBlank(), icon = Icons.Default.Call) { run(com.jarvisx.tools.ToolCall("call_contact", mapOf("who" to who))) }
            if (!com.jarvisx.tools.PhoneFeatures.direct) Muted("Safe build: calls open your dialer and messages open your messaging app, pre-filled; you press Call/Send. Answering calls, reading SMS and caller announcements are only in the Full build, because those permissions make Google Play Protect block sideloaded apps.")
            if (com.jarvisx.tools.PhoneFeatures.direct) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GhostButton("Answer ringing call", Modifier.weight(1f)) { hub.launch { hub.say(hub.phone.answerRinging()) } }; GhostButton("Reject / end", Modifier.weight(1f), color = JX.Red) { hub.launch { hub.say(hub.phone.rejectOrEnd()) } } }
            if (com.jarvisx.tools.PhoneFeatures.direct) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Driving mode"); Muted("Announce incoming callers by name") }; Switch(driving, { v -> hub.launch { hub.settings.set(CallAnnouncer.DRIVING, v) } }) }
            Muted("Speakerphone and call audio can only be controlled by the default phone app; Android does not allow other apps to do it.")
        } }
        item { JCard {
            Text("Message", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(msg, { msg = it }, Modifier.fillMaxWidth(), label = { Text("Message") }, minLines = 2)
            corrected?.takeIf { it.hasErrors }?.let { c -> Muted("Suggested: ${c.corrected}"); TextButton(onClick = { msg = c.corrected }) { Text("Use corrected English") } }
            PrimaryButton(if (com.jarvisx.tools.PhoneFeatures.direct) "Send SMS…" else "Open in messaging app…", Modifier.fillMaxWidth(), enabled = who.isNotBlank() && msg.isNotBlank()) { run(com.jarvisx.tools.ToolCall("send_sms", mapOf("who" to who, "text" to msg))) }
        } }
        if (com.jarvisx.tools.PhoneFeatures.direct) item { GhostButton("Show recent messages", Modifier.fillMaxWidth()) { hub.launch { hub.phone.recentSms().onSuccess { sms = it; err = null }.onFailure { err = it.message } } } }
        err?.let { item { Text(it, color = JX.Amber) } }
        items(sms) { s -> JCard { Row { Text(s.address, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)); Pill(if (s.incoming) "IN" else "OUT", if (s.incoming) JX.Cyan else JX.Muted) }; Text(s.body); Muted(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.date))) } }
    }
    confirm?.let { (c, p) -> ConfirmDialog("Please confirm", p, "Yes", true, { confirm = null }) { confirm = null; run(c, true) } }
}

@Composable
fun NotificationsScreen(hub: Hub, back: () -> Unit) {
    val ctx = LocalContext.current
    val full = com.jarvisx.tools.PhoneFeatures.direct
    val items by hub.notifications.items.collectAsState()
    val connected by hub.notifications.connected.collectAsState()
    val allowed by hub.settings.flow(Settings.NOTIF_APPS, emptySet()).collectAsState(emptySet())
    val speak by hub.settings.flow(Settings.NOTIF_SPEAK, false).collectAsState(false)
    val hide by hub.settings.flow(Settings.NOTIF_HIDE_CONTENT, true).collectAsState(true)
    val blocked by hub.settings.flow(Settings.NOTIF_BLOCKED, emptySet()).collectAsState(emptySet())
    val focusOn by hub.settings.flow(Settings.FOCUS_ON, false).collectAsState(false)
    val focusUntil by hub.settings.flow(Settings.FOCUS_UNTIL, 0L).collectAsState(0L)
    val blockedCount by hub.focus.blockedCount.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) { val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh++ }; owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) } }
    val granted = remember(refresh) { if (full) hub.focus.listenerGranted() else hub.focus.dndGranted() }
    val apps = remember { ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName to it.loadLabel(ctx.packageManager).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() } }
    val setFocus: (Boolean, Int?) -> Unit = { on, mins -> if (on && !granted) { hub.say(if (full) "Grant notification access first" else "Allow Do Not Disturb access for Jarvis X"); ctx.startActivity(Intent(hub.focus.accessSettingsAction())) } else hub.launch { hub.focus.set(on, mins) } }
    Screen(if (full) "Notifications" else "Focus Mode", back) {
        item { JCard {
            Text("Focus Mode", style = MaterialTheme.typography.titleMedium)
            Muted(if (full) "While on, notifications from the apps you block below are removed as they arrive. Calls, alarms and other ongoing notifications cannot be blocked by apps."
                  else "Turns on your phone's Do Not Disturb (priority only), so your own exceptions for calls, alarms and starred contacts still apply. Choose those exceptions in Android's Do Not Disturb settings.")
            KV(if (full) "Notification access" else "Do Not Disturb access", if (granted) "Granted" else "Not granted")
            if (!granted) GhostButton("Grant in Android settings", Modifier.fillMaxWidth()) { ctx.startActivity(Intent(hub.focus.accessSettingsAction())) }
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(if (focusOn) "On" + (if (focusUntil > 0) " until ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(focusUntil))}" else "") else "Off"); if (full) Muted("Blocked this session: $blockedCount") }
                Switch(focusOn, { v -> setFocus(v, null) }) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(30, 60, 120).forEach { mins -> FilterChip(false, { setFocus(true, mins) }, { Text(if (mins < 60) "$mins min" else "${mins / 60} h") }) } }
        } }
        if (!full) item { Muted("Reading and blocking individual apps' notifications needs Android notification access. Google Play Protect blocks sideloaded apps that request it, so that part is only in the Full build.") }
        if (full) {
            item { JCard {
                KV("Listener", if (connected) "Connected" else "Not connected")
                GhostButton(if (granted) "Revoke in Android settings" else "Grant in Android settings", Modifier.fillMaxWidth()) { ctx.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Read aloud new notifications", Modifier.weight(1f)); Switch(speak, { v -> hub.launch { hub.settings.set(Settings.NOTIF_SPEAK, v) } }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Hide message content"); Muted("Only app and title are kept") }; Switch(hide, { v -> hub.launch { hub.settings.set(Settings.NOTIF_HIDE_CONTENT, v) } }) }
                Muted("Notifications are kept in memory only while Jarvis runs, never saved to disk, and only for apps you tick below. The Notifications switch in Access Control must also be on.")
            } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PrimaryButton("Read summary", Modifier.weight(1f)) { hub.launch { hub.voice.initTts { }; delay(300); hub.voice.speak(hub.notifications.summary()) } }; GhostButton("Clear", Modifier.weight(1f)) { hub.notifications.clear() } } }
            items(items) { n -> JCard { Text(n.app, color = JX.Cyan, style = MaterialTheme.typography.labelSmall); Text(n.title, style = MaterialTheme.typography.titleMedium); if (n.text.isNotEmpty()) Text(n.text) } }
            item { SectionTitle("Apps to block in Focus Mode (${blocked.size})") }
            items(apps, key = { "b_" + it.first }) { (pkg, label) -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(pkg in blocked, { c -> hub.launch { hub.settings.set(Settings.NOTIF_BLOCKED, if (c) blocked + pkg else blocked - pkg) } }); Text(label) } }
            item { SectionTitle("Apps Jarvis may read (${allowed.size})") }
            items(apps, key = { "r_" + it.first }) { (pkg, label) -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(pkg in allowed, { c -> hub.launch { hub.settings.set(Settings.NOTIF_APPS, if (c) allowed + pkg else allowed - pkg) } }); Text(label) } }
        }
    }
}
