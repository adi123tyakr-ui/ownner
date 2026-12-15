package com.jarvisx.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.jarvisx.core.prefs.Settings
import com.jarvisx.core.security.PinResult
import com.jarvisx.ui.Hub
import com.jarvisx.ui.components.*
import com.jarvisx.ui.theme.JX
import kotlinx.coroutines.delay

@Composable
fun SplashScreen() {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Orb(180.dp, active = true)
        Spacer(Modifier.height(24.dp))
        Text("JARVIS X", style = MaterialTheme.typography.headlineLarge, color = JX.Cyan, letterSpacing = 6.sp)
        Muted("Private · Offline · Yours")
    }
}

@Composable
fun WelcomeScreen(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(16.dp))
        Orb(120.dp, active = false)
        Text("Welcome to Jarvis X", style = MaterialTheme.typography.headlineLarge)
        Muted("Your assistant and English coach that runs on this phone.")
        JCard {
            listOf(
                "🔒  AI runs on-device after you install a model. Chats are not uploaded.",
                "🛡  You decide what Jarvis can touch: every area has its own switch.",
                "✅  Calls, messages and file changes always ask you first.",
                "🔐  Data is encrypted with keys kept in Android's secure Keystore.",
                "⚠  No app can make a phone impossible to hack. Jarvis tells you what it can and can't protect.",
            ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton("Set up security", Modifier.fillMaxWidth(), onClick = onNext)
    }
}

@Composable
private fun PinPad(pin: String, onChange: (String) -> Unit, onDone: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 16.dp)) {
        repeat(maxOf(4, pin.length)) { i -> Surface(Modifier.size(14.dp), shape = CircleShape, color = if (i < pin.length) JX.Cyan else JX.Line) {} }
    }
    val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "bio", "0", "del")
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.widthIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(keys) { k ->
            when (k) {
                "bio" -> Box(Modifier.height(64.dp), contentAlignment = Alignment.Center) { extra?.invoke() }
                "del" -> IconButton(onClick = { onChange(pin.dropLast(1)) }, Modifier.height(64.dp)) { Icon(Icons.Default.Backspace, "Delete") }
                else -> FilledTonalButton(onClick = { if (pin.length < 12) { val n = pin + k; onChange(n) } }, Modifier.height(64.dp), shape = CircleShape) { Text(k, fontSize = 24.sp) }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    PrimaryButton("OK", Modifier.widthIn(min = 200.dp), enabled = pin.length >= 4, onClick = onDone)
}

@Composable
fun SecuritySetupScreen(hub: Hub, onDone: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("Create a 4-12 digit PIN for Jarvis") }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Security setup", style = MaterialTheme.typography.headlineSmall)
        Muted(msg, Modifier.padding(top = 8.dp))
        PinPad(pin, { pin = it }, {
            if (first == null) {
                if (pin.toSet().size == 1 || "0123456789".contains(pin) || "9876543210".contains(pin)) { msg = "Too easy to guess. Choose a less obvious PIN."; pin = ""; return@PinPad }
                first = pin; pin = ""; msg = "Enter the same PIN again"
            } else if (first == pin) {
                hub.launch {
                    hub.auth.setPin(pin.toCharArray())
                    hub.settings.set(Settings.BIOMETRIC, hub.auth.biometricAvailable())
                    hub.auth.markUnlocked()
                    onDone()
                }
            } else { first = null; pin = ""; msg = "PINs didn't match. Start again." }
        })
        Spacer(Modifier.height(12.dp))
        Muted("The PIN is stored only as a salted PBKDF2 hash. If you forget it, the only recovery is to clear app data and restore an encrypted backup.", Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
fun LockScreen(hub: Hub, activity: FragmentActivity) {
    var pin by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("Enter your PIN") }
    var lockedUntil by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val bioEnabled by hub.settings.flow(Settings.BIOMETRIC, false).collectAsState(false)
    LaunchedEffect(bioEnabled) { if (bioEnabled && hub.auth.biometricAvailable()) hub.auth.biometricPrompt(activity, "Unlock Jarvis X") { _, _ -> } }
    LaunchedEffect(lockedUntil) { while (lockedUntil > System.currentTimeMillis()) { now = System.currentTimeMillis(); delay(1000) }; now = System.currentTimeMillis() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        Orb(96.dp, active = false)
        Text("Jarvis X is locked", style = MaterialTheme.typography.headlineSmall)
        val wait = ((lockedUntil - now) / 1000).coerceAtLeast(0)
        Text(if (wait > 0) "Too many attempts. Try again in ${wait}s" else msg, color = if (wait > 0) JX.Red else JX.Muted, textAlign = TextAlign.Center)
        PinPad(pin, { if (wait == 0L) pin = it }, {
            val p = pin; pin = ""
            hub.launch {
                when (val r = hub.auth.verifyPin(p.toCharArray())) {
                    is PinResult.Ok -> {}
                    is PinResult.Wrong -> msg = "Wrong PIN. ${r.attemptsLeft} tries before a timed lock."
                    is PinResult.LockedOut -> lockedUntil = r.untilMs
                }
            }
        }) {
            if (bioEnabled && hub.auth.biometricAvailable()) IconButton(onClick = { hub.auth.biometricPrompt(activity, "Unlock Jarvis X") { _, e -> if (e != null) msg = e } }, Modifier.size(64.dp)) {
                Icon(Icons.Default.Fingerprint, "Use fingerprint", tint = JX.Cyan, modifier = Modifier.size(36.dp))
            }
        }
    }
}
