package com.jarvisx.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvisx.ai.Assistant
import com.jarvisx.ai.LlmEngine
import com.jarvisx.ai.ModelManager
import com.jarvisx.backup.BackupManager
import com.jarvisx.comms.NotificationHub
import com.jarvisx.comms.PhoneComms
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.db.AppDatabase
import com.jarvisx.core.prefs.Settings
import com.jarvisx.core.security.AuthManager
import com.jarvisx.core.security.SecurityMonitor
import com.jarvisx.device.DeviceHealth
import com.jarvisx.english.EnglishTutor
import com.jarvisx.files.FileAccess
import com.jarvisx.server.LocalServer
import com.jarvisx.tools.Contacts
import com.jarvisx.tools.Tools
import com.jarvisx.vault.Vault
import com.jarvisx.voice.VoiceController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Activity-scoped access point to the app's services for the UI layer. Screen state lives in each
 * screen; business logic lives in the injected services (unit-tested separately).
 */
@HiltViewModel
class Hub @Inject constructor(
    val settings: Settings, val auth: AuthManager, val security: SecurityMonitor, val db: AppDatabase, val log: ActivityLog,
    val llm: LlmEngine, val models: ModelManager, val assistant: Assistant, val tutor: EnglishTutor, val voice: VoiceController,
    val server: LocalServer, val files: FileAccess, val vault: Vault, val backup: BackupManager, val health: DeviceHealth,
    val notifications: NotificationHub, val phone: PhoneComms, val tools: Tools, val contacts: Contacts,
    val focus: com.jarvisx.comms.FocusMode,
    val learning: com.jarvisx.english.LearningRepo,
) : ViewModel() {
    val scope: CoroutineScope get() = viewModelScope
    val toast = MutableStateFlow<String?>(null)
    fun say(msg: String) { toast.value = msg }
    fun launch(block: suspend CoroutineScope.() -> Unit) = viewModelScope.launch {
        try { block() } catch (e: Exception) { toast.value = e.message ?: "Something went wrong" }
    }
    suspend fun exportText(uri: android.net.Uri, text: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        files.contentResolver().openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
    }
    /** Speaks English text, initialising text-to-speech first if needed. */
    fun speak(text: String, rate: Float? = null) { voice.initTts { launch { voice.speak(text, "en-US", rate) } } }
    init { launch { llm.loadActiveIfAny() } }
}
