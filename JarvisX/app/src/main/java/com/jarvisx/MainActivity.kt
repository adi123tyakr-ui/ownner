package com.jarvisx

import android.content.ComponentCallbacks2
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.filled.*
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.jarvisx.core.prefs.Settings
import com.jarvisx.ui.Hub
import com.jarvisx.ui.screens.*
import com.jarvisx.ui.theme.JX
import com.jarvisx.ui.theme.JarvisTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val hub: Hub by viewModels()
    private val routeReq = mutableStateOf<String?>(null)

    private fun routeFrom(i: android.content.Intent?) = i?.getStringExtra(EXTRA_ROUTE)?.takeIf { it in ROUTES }

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); routeFrom(intent)?.let { routeReq.value = it } }

    companion object {
        const val EXTRA_ROUTE = "com.jarvisx.ROUTE"
        /** Only these screens may be opened from outside (tile, shortcuts); everything else is ignored. */
        val ROUTES = setOf("assistant", "todo", "quick", "english", "grammar", "learn")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sensitive app: hide content from screenshots, screen recording and the recent-apps preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        routeReq.value = routeFrom(intent)
        val shared = intent?.takeIf { it.action == android.content.Intent.ACTION_SEND }?.getStringExtra(android.content.Intent.EXTRA_TEXT)?.take(2000)
        val initialTheme = kotlinx.coroutines.runBlocking { runCatching { hub.settings.get(Settings.THEME, "system") }.getOrDefault("system") }
        setContent {
            val themeName by hub.settings.flow(Settings.THEME, initialTheme).collectAsState(initialTheme)
            val mode = when (themeName) { "dark" -> com.jarvisx.ui.theme.ThemeMode.DARK; "light" -> com.jarvisx.ui.theme.ThemeMode.LIGHT; else -> com.jarvisx.ui.theme.ThemeMode.SYSTEM }
            JarvisTheme(mode) {
                val unlocked by hub.auth.unlocked.collectAsState()
                var stage by remember { mutableStateOf("splash") }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(700)
                    stage = when {
                        !hub.settings.get(Settings.ONBOARDED, false) -> "welcome"
                        !hub.auth.hasPin() -> "setup"
                        else -> "main"
                    }
                }
                val snack = remember { SnackbarHostState() }
                val toast by hub.toast.collectAsState()
                LaunchedEffect(toast) { toast?.let { snack.showSnackbar(it); hub.toast.value = null } }
                Box(Modifier.fillMaxSize().background(JX.bg)) {
                    when {
                        stage == "splash" -> SplashScreen()
                        stage == "welcome" -> WelcomeScreen { stage = "setup" }
                        stage == "setup" -> SecuritySetupScreen(hub) { lifecycleScope.launch { hub.settings.set(Settings.ONBOARDED, true) }; stage = "main" }
                        !unlocked -> LockScreen(hub, this@MainActivity)
                        else -> AppNav(hub, shared, routeReq)
                    }
                    SnackbarHost(snack, Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
                    CrashReportDialog()
                }
            }
        }
    }

    override fun onUserInteraction() { super.onUserInteraction(); hub.auth.touch() }
    override fun onResume() { super.onResume(); lifecycleScope.launch { hub.auth.checkTimeout() } }
    override fun onStop() { super.onStop(); hub.voice.stopListening(); hub.vault.clearPreviews() }

    @Deprecated("Deprecated in Java")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) hub.llm.onLowMemory()
    }
}

@androidx.compose.runtime.Composable
private fun MainActivity.CrashReportDialog() {
    val f = JarvisApp.crashFile(application)
    var text by remember { mutableStateOf(if (f.exists()) runCatching { f.readText() }.getOrNull() else null) }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    text?.let { t ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { },
            title = { androidx.compose.material3.Text("Jarvis X closed unexpectedly last time") },
            text = { androidx.compose.foundation.layout.Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                androidx.compose.material3.Text("This report stays on your phone. Send a screenshot or copy it to the developer to get it fixed.")
                androidx.compose.material3.Text(t, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = JX.Muted)
            } },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(t)) }) { androidx.compose.material3.Text("Copy") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { f.delete(); text = null }) { androidx.compose.material3.Text("Dismiss") } },
        )
    }
}

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val TABS = listOf(
    Tab("home", "Home", androidx.compose.material.icons.Icons.Default.Home),
    Tab("learn", "Learn", androidx.compose.material.icons.Icons.Default.School),
    Tab("assistant", "AI Chat", androidx.compose.material.icons.Icons.Default.AutoAwesome),
    Tab("progress", "Progress", androidx.compose.material.icons.Icons.Default.Insights),
    Tab("profile", "Profile", androidx.compose.material.icons.Icons.Default.Person),
)

@androidx.compose.runtime.Composable
fun AppNav(hub: Hub, shared: String?, routeReq: androidx.compose.runtime.MutableState<String?>) {
    val nav = rememberNavController()
    val back: () -> Unit = { if (!nav.popBackStack()) nav.navigate("home") }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    val tabGo: (String) -> Unit = { r -> nav.navigate(r) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } }
    androidx.compose.runtime.LaunchedEffect(routeReq.value) { routeReq.value?.let { r -> routeReq.value = null; go(if (r == "english") "learn" else r) } }
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (current in TABS.map { it.route }) NavigationBar(containerColor = JX.Card, tonalElevation = 0.dp) {
                TABS.forEach { t ->
                    NavigationBarItem(selected = current == t.route, onClick = { tabGo(t.route) }, icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = JX.OnPrimary, selectedTextColor = JX.Primary, indicatorColor = JX.Primary, unselectedIconColor = JX.Text2, unselectedTextColor = JX.Text2))
                }
            }
        }) { pad ->
    NavHost(nav, startDestination = if (shared != null) "grammar" else "home", modifier = Modifier.padding(pad).consumeWindowInsets(pad)) {
        composable("home") { HomeScreen(hub, go) }
        composable("learn") { LearnHubScreen(hub, go) }
        composable("progress") { ProgressScreen(hub, go) }
        composable("profile") { ProfileScreen(hub, go) }
        composable("tools") { DashboardScreen(hub, go) }
        composable("assistant") { AssistantScreen(hub, back) }
        composable("english") { LearnHubScreen(hub, go) }
        composable("english/{mode}") { EnglishChatScreen(hub, it.arguments?.getString("mode") ?: "daily", back) }
        composable("grammar") { GrammarScreen(hub, back, shared) }
        composable("daily") { DailyChallengeScreen(hub, back) }
        composable("path") { PathScreen(hub, back, go) }
        composable("lesson/{id}") { LessonScreen(hub, it.arguments?.getString("id") ?: "", back) }
        composable("placement") { PlacementScreen(hub, back) }
        composable("vocab") { VocabScreen(hub, back, go) }
        composable("flashcards") { FlashcardsScreen(hub, back) }
        composable("vocabquiz") { VocabQuizScreen(hub, back) }
        composable("grammar_topics") { GrammarTopicsScreen(hub, back, go) }
        composable("gtopic/{id}") { GrammarTopicScreen(hub, it.arguments?.getString("id") ?: "", back) }
        composable("speaking") { SpeakingScreen(hub, back) }
        composable("listening") { ListeningListScreen(hub, back, go) }
        composable("listen/{id}") { ListeningScreen(hub, it.arguments?.getString("id") ?: "", back) }
        composable("writing") { WritingListScreen(hub, back, go) }
        composable("write/{id}") { WritingScreen(hub, it.arguments?.getString("id") ?: "", back) }
        composable("roleplays") { RoleplaysScreen(hub, back, go) }
        composable("mistakes") { MistakesScreen(hub, back, go) }
        composable("mistakepractice") { MistakePracticeScreen(hub, back) }
        composable("models") { ModelsScreen(hub, back) }
        composable("server") { ServerScreen(hub, back, go) }
        composable("logs/{cat}") { LogsScreen(hub, it.arguments?.getString("cat") ?: "all", back) }
        composable("access") { AccessScreen(hub, back, go) }
        composable("security") { SecurityScreen(hub, back, go) }
        composable("files") { FilesScreen(hub, back) }
        composable("vault") { VaultScreen(hub, back) }
        composable("health") { HealthScreen(hub, back) }
        composable("memory") { MemoryScreen(hub, back) }
        composable("backup") { BackupScreen(hub, back) }
        composable("calls") { CallsScreen(hub, back) }
        composable("notifications") { NotificationsScreen(hub, back) }
        composable("settings") { SettingsScreen(hub, back, go) }
        composable("about") { AboutScreen(hub, back) }
        composable("todo") { TodoScreen(hub, back) }
        composable("quick") { QuickToolsScreen(hub, back) }
    }
    }
}
