package com.jarvisx.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.ds by preferencesDataStore("jarvis_settings")

/** App-level capabilities the user grants to Jarvis (separate from Android system permissions). */
enum class Capability(val title: String, val why: String) {
    MICROPHONE("Microphone", "Voice commands and English speaking practice"),
    CONTACTS("Contacts", "Find a contact by name to call or message"),
    PHONE("Phone calls", "Place, answer or reject calls when you ask"),
    SMS("SMS", "Read messages and send replies you confirm"),
    NOTIFICATIONS("Notifications", "Read and summarise notifications of apps you choose"),
    FILES("Files", "Browse folders you picked; changes need your approval"),
    CAMERA("Camera / flashlight", "Flashlight shortcut only; the camera is never opened by Jarvis"),
    LOCATION("Location", "Navigation shortcuts"),
    INTERNET("Internet", "Model downloads and web search that you start"),
    LAN("Local network server", "Let other devices on your Wi-Fi use Jarvis"),
    MEMORY("AI memory", "Remember notes and learning progress"),
}

@Singleton
class Settings @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val store get() = ctx.ds

    val data: Flow<Preferences> = ctx.ds.data

    fun capKey(c: Capability) = booleanPreferencesKey("cap_${c.name}")
    fun capEnabled(p: Preferences, c: Capability) = p[capKey(c)] ?: (c == Capability.MEMORY)
    suspend fun isCapEnabled(c: Capability) = capEnabled(store.data.first(), c)
    suspend fun setCap(c: Capability, on: Boolean) { store.edit { it[capKey(c)] = on }; store.edit { it[stringPreferencesKey("cap_changed_${c.name}")] = System.currentTimeMillis().toString() } }

    suspend fun <T> get(k: Preferences.Key<T>, def: T): T = store.data.first()[k] ?: def
    suspend fun <T> set(k: Preferences.Key<T>, v: T) { store.edit { it[k] = v } }
    fun <T> flow(k: Preferences.Key<T>, def: T): Flow<T> = store.data.map { it[k] ?: def }
    suspend fun remove(k: Preferences.Key<*>) { store.edit { it.remove(k) } }

    companion object {
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC = booleanPreferencesKey("biometric")
        val LOCK_TIMEOUT_S = intPreferencesKey("lock_timeout_s")
        val FAILED = intPreferencesKey("failed_attempts")
        val LOCKED_UNTIL = longPreferencesKey("locked_until")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val SIGNER = stringPreferencesKey("signer_sha256")
        val ACTIVE_MODEL = stringPreferencesKey("active_model")
        val CTX = intPreferencesKey("llm_ctx")
        val THREADS = intPreferencesKey("llm_threads")
        val TEMP = floatPreferencesKey("llm_temp")
        val MAX_TOKENS = intPreferencesKey("llm_max_tokens")
        val PERSONA = stringPreferencesKey("persona")
        val CUSTOM_INSTR = stringPreferencesKey("custom_instructions")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_VOICE = stringPreferencesKey("tts_voice")
        val SPEECH_LANG = stringPreferencesKey("speech_lang")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val CONTINUOUS = booleanPreferencesKey("continuous")
        val LISTEN_SECONDS = intPreferencesKey("listen_seconds")
        val SERVER_PORT = intPreferencesKey("server_port")
        val SERVER_IDLE_MIN = intPreferencesKey("server_idle_min")
        val ENGLISH_LEVEL = stringPreferencesKey("english_level")
        val NOTIF_APPS = stringSetPreferencesKey("notif_apps")
        val NOTIF_SPEAK = booleanPreferencesKey("notif_speak")
        val NOTIF_HIDE_CONTENT = booleanPreferencesKey("notif_hide")
        val NOTIF_BLOCKED = stringSetPreferencesKey("notif_blocked")
        val FOCUS_ON = booleanPreferencesKey("focus_on")
        val FOCUS_UNTIL = longPreferencesKey("focus_until")
        val FOLDERS = stringSetPreferencesKey("folders") // "uri|caps" entries
        val DAILY_GOAL = intPreferencesKey("daily_goal")
        val THEME = stringPreferencesKey("theme_mode")           // system | dark | light
        val HINDI_HELP = booleanPreferencesKey("hindi_help")
        val XP_GOAL = intPreferencesKey("daily_xp_goal")
        val PROFILE_NAME = stringPreferencesKey("profile_name")
        val REMIND_ON = booleanPreferencesKey("study_reminder_on")
        val REMIND_HOUR = intPreferencesKey("study_reminder_hour")
        val PLACEMENT_DONE = booleanPreferencesKey("placement_done")
        val LAST_STUDY_DAY = stringPreferencesKey("last_study_day")
        val CONFIG_HASH = stringPreferencesKey("config_hash")
    }
}
