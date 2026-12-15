package com.jarvisx.comms

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import com.jarvisx.voice.VoiceController
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

data class Notif(val key: String, val pkg: String, val app: String, val title: String, val text: String, val time: Long)
data class Sms(val address: String, val body: String, val date: Long, val incoming: Boolean)

/** Notifications are kept in memory only (never written to disk) and only for apps the user selected. */
@Singleton
class NotificationHub @Inject constructor() {
    private val _items = MutableStateFlow<List<Notif>>(emptyList())
    val items: StateFlow<List<Notif>> = _items
    val connected = MutableStateFlow(false)
    fun add(n: Notif) { _items.value = (listOf(n) + _items.value.filterNot { it.key == n.key }).take(100) }
    fun remove(key: String) { _items.value = _items.value.filterNot { it.key == key } }
    fun clear() { _items.value = emptyList() }
    fun summary(): String {
        val l = _items.value
        if (l.isEmpty()) return "You have no new notifications from the apps you selected."
        return "You have ${l.size} notifications. " + l.groupBy { it.app }.entries.joinToString(". ") { (app, n) -> "${n.size} from $app" } + "."
    }
}

@AndroidEntryPoint
class JarvisNotificationListener : NotificationListenerService() {
    @Inject lateinit var hub: NotificationHub
    @Inject lateinit var settings: Settings
    @Inject lateinit var voice: VoiceController
    @Inject lateinit var focus: FocusMode
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onListenerConnected() { hub.connected.value = true }
    override fun onListenerDisconnected() { hub.connected.value = false }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        scope.launch {
            if (!settings.isCapEnabled(Capability.NOTIFICATIONS)) return@launch
            if (!sbn.isOngoing && sbn.isClearable && sbn.packageName != packageName && focus.shouldBlock(sbn.packageName)) {
                cancelNotification(sbn.key); focus.blockedCount.value++; return@launch
            }
            val allowed = settings.get(Settings.NOTIF_APPS, emptySet())
            if (sbn.packageName !in allowed || sbn.isOngoing) return@launch
            val ex = sbn.notification.extras
            val hide = settings.get(Settings.NOTIF_HIDE_CONTENT, true)
            val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault(sbn.packageName)
            val title = ex.getCharSequence("android.title")?.toString() ?: ""
            val text = if (hide) "" else ex.getCharSequence("android.text")?.toString()?.take(300) ?: ""
            hub.add(Notif(sbn.key, sbn.packageName, app, title, text, sbn.postTime))
            if (settings.get(Settings.NOTIF_SPEAK, false)) { voice.initTts(); voice.speak("New notification from $app" + if (title.isNotBlank() && !hide) ": $title" else "") }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) { hub.remove(sbn.key) }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

@Singleton
class PhoneComms @Inject constructor(@ApplicationContext private val ctx: Context, private val settings: Settings) {
    private fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    suspend fun recentSms(limit: Int = 50): Result<List<Sms>> {
        if (!com.jarvisx.tools.PhoneFeatures.direct) return Result.failure(UnsupportedOperationException("Reading SMS is only in the Full build"))
        if (!settings.isCapEnabled(Capability.SMS)) return Result.failure(SecurityException("SMS access is off in the Access Control Center"))
        if (!has(Manifest.permission.READ_SMS)) return Result.failure(SecurityException("Android READ_SMS permission not granted"))
        val out = mutableListOf<Sms>()
        ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE), null, null, "${Telephony.Sms.DATE} DESC")?.use { c ->
            while (c.moveToNext() && out.size < limit) out += Sms(c.getString(0) ?: "", c.getString(1) ?: "", c.getLong(2), c.getInt(3) == Telephony.Sms.MESSAGE_TYPE_INBOX)
        }
        return Result.success(out)
    }

    /** Works for third-party apps on Android 9+ with ANSWER_PHONE_CALLS; the system dialer still shows the call. */
    @SuppressLint("MissingPermission")
    suspend fun answerRinging(): String {
        if (!com.jarvisx.tools.PhoneFeatures.direct) return "Answering calls is only in the Full build"
        if (!settings.isCapEnabled(Capability.PHONE)) return "Phone access is off in the Access Control Center"
        if (!has(Manifest.permission.ANSWER_PHONE_CALLS)) return "Android ANSWER_PHONE_CALLS permission not granted"
        @Suppress("DEPRECATION") ctx.getSystemService(TelecomManager::class.java).acceptRingingCall()
        return "Answering"
    }

    @SuppressLint("MissingPermission")
    suspend fun rejectOrEnd(): String {
        if (!com.jarvisx.tools.PhoneFeatures.direct) return "Ending calls is only in the Full build"
        if (!settings.isCapEnabled(Capability.PHONE)) return "Phone access is off in the Access Control Center"
        if (!has(Manifest.permission.ANSWER_PHONE_CALLS)) return "Android ANSWER_PHONE_CALLS permission not granted"
        @Suppress("DEPRECATION") val ok = ctx.getSystemService(TelecomManager::class.java).endCall()
        return if (ok) "Call ended" else "No call to end"
    }
}

/** Announces the caller's name for incoming calls (driving mode). Needs READ_PHONE_STATE + READ_CALL_LOG for the number. */
@AndroidEntryPoint
class CallAnnouncer : android.content.BroadcastReceiver() {
    @Inject lateinit var settings: Settings
    @Inject lateinit var voice: VoiceController
    @Inject lateinit var contacts: com.jarvisx.tools.Contacts

    override fun onReceive(ctx: Context, intent: android.content.Intent) {
        if (intent.getStringExtra(android.telephony.TelephonyManager.EXTRA_STATE) != android.telephony.TelephonyManager.EXTRA_STATE_RINGING) return
        @Suppress("DEPRECATION") val number = intent.getStringExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                if (settings.isCapEnabled(Capability.PHONE) && settings.get(DRIVING, false)) {
                    val name = contacts.find(number).firstOrNull()?.name
                    voice.initTts { }
                    delay(400)
                    voice.speak("Incoming call from ${name ?: "an unknown number"}")
                }
            } finally { pending.finish() }
        }
    }

    companion object { val DRIVING = androidx.datastore.preferences.core.booleanPreferencesKey("driving_mode") }
}
