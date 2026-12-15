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
import androidx.compose.ui.Modifier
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
        val ROUTES = setOf("assistant", "todo", "quick", "english", "grammar")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sensitive app: hide content from screenshots, screen recording and the recent-apps preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        routeReq.value = routeFrom(intent)
        val shared = intent?.takeIf { it.action == android.content.Intent.ACTION_SEND }?.getStringExtra(android.content.Intent.EXTRA_TEXT)?.take(2000)
        setContent {
            JarvisTheme {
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
fun AppNav(hub: Hub, shared: String?, routeReq: androidx.compose.runtime.MutableState<String?>) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    androidx.compose.runtime.LaunchedEffect(routeReq.value) { routeReq.value?.let { r -> routeReq.value = null; go(r) } }
    NavHost(nav, startDestination = if (shared != null) "grammar" else "home") {
        composable("home") { DashboardScreen(hub, go) }
        composable("assistant") { AssistantScreen(hub, back) }
        composable("english") { EnglishHomeScreen(hub, back, go) }
        composable("english/{mode}") { EnglishChatScreen(hub, it.arguments?.getString("mode") ?: "daily", back) }
        composable("grammar") { GrammarScreen(hub, back, shared) }
        composable("learn") { LearningScreen(hub, back) }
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
