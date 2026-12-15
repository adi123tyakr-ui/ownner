package com.jarvisx.tools

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings as SysSettings
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.db.AppDatabase
import com.jarvisx.core.db.Memory
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidPermissionGate @Inject constructor(@ApplicationContext private val ctx: Context, private val settings: Settings) : PermissionGate {
    override suspend fun capabilityEnabled(c: Capability) = settings.isCapEnabled(c)
    override fun androidGranted(permission: String) = ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED
}

data class Contact(val name: String, val number: String)

@Singleton
class Contacts @Inject constructor(@ApplicationContext private val ctx: Context) {
    fun find(query: String): List<Contact> {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val out = mutableListOf<Contact>()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%${query.replace("%", "")}%"), null
        )?.use { c -> while (c.moveToNext() && out.size < 10) out += Contact(c.getString(0) ?: "", c.getString(1) ?: "") }
        return out.sortedBy { if (it.name.equals(query, true)) 0 else 1 }
    }

    fun resolve(who: String): Contact? {
        val digits = who.filter { it.isDigit() || it == '+' }
        if (digits.length >= 3 && digits.length >= who.count { !it.isWhitespace() } - 1) return Contact(digits, digits)
        return find(who).firstOrNull()
    }
}

class ReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val n = NotificationCompat.Builder(applicationContext, "reminders").setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Jarvis reminder").setContentText(inputData.getString("text")).setAutoCancel(true).build()
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || android.os.Build.VERSION.SDK_INT < 33)
            nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
        return Result.success()
    }
}

@Singleton
class AndroidToolBackend @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val contacts: Contacts,
    private val db: AppDatabase,
) : ToolBackend {
    private fun start(i: Intent) { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    override fun describe(call: ToolCall): String = when (call.name) {
        "call_contact" -> contacts.resolve(call.args["who"] as String)?.let { "Call ${it.name} (${it.number})?" } ?: "Call ${call.args["who"]}? (no matching contact found)"
        "send_sms" -> contacts.resolve(call.args["who"] as String)?.let { "Send to ${it.name} (${it.number}):\n\"${call.args["text"]}\"" } ?: "Send to ${call.args["who"]}: \"${call.args["text"]}\"? (no matching contact found)"
        else -> "Run ${call.name}?"
    }

    @SuppressLint("MissingPermission")
    override suspend fun run(call: ToolCall): String {
        val a = call.args
        return when (call.name) {
            "battery_status" -> {
                val bm = ctx.getSystemService(BatteryManager::class.java)
                "Battery is at ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%" + if (bm.isCharging) " and charging." else "."
            }
            "storage_status" -> { val s = StatFs(ctx.filesDir.path); "Free storage: ${s.availableBytes / 1_000_000_000} GB of ${s.totalBytes / 1_000_000_000} GB." }
            "time_now" -> "It is ${DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date())}."
            "open_app" -> {
                val name = (a["name"] as String).lowercase()
                val pm = ctx.packageManager
                val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == name } ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(name) }
                    ?: error("No app named \"${a["name"]}\" found")
                start(pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: error("App cannot be opened"))
                "Opening ${hit.loadLabel(pm)}."
            }
            "set_alarm" -> {
                start(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, a["hour"] as Int).putExtra(AlarmClock.EXTRA_MINUTES, a["minute"] as Int)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, (a["label"] as String?) ?: "Jarvis alarm").putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                "Alarm set for %02d:%02d in your clock app.".format(a["hour"], a["minute"])
            }
            "set_timer" -> { start(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, a["seconds"] as Int).putExtra(AlarmClock.EXTRA_SKIP_UI, true)); "Timer started for ${a["seconds"]} seconds." }
            "set_reminder" -> {
                WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay((a["minutes"] as Int).toLong(), TimeUnit.MINUTES)
                    .setInputData(workDataOf("text" to a["text"])).build())
                "I'll remind you in ${a["minutes"]} minutes."
            }
            "open_settings" -> {
                start(Intent(when (a["page"]) {
                    "wifi" -> SysSettings.ACTION_WIFI_SETTINGS; "bluetooth" -> SysSettings.ACTION_BLUETOOTH_SETTINGS; "display" -> SysSettings.ACTION_DISPLAY_SETTINGS
                    "sound" -> SysSettings.ACTION_SOUND_SETTINGS; "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY; "apps" -> SysSettings.ACTION_APPLICATION_SETTINGS
                    "location" -> SysSettings.ACTION_LOCATION_SOURCE_SETTINGS; "security" -> SysSettings.ACTION_SECURITY_SETTINGS; else -> SysSettings.ACTION_SETTINGS
                })); "Opening ${a["page"]} settings."
            }
            "flashlight" -> {
                val cm = ctx.getSystemService(CameraManager::class.java)
                val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: error("This phone has no flashlight")
                cm.setTorchMode(id, a["on"] as Boolean); "Flashlight ${if (a["on"] as Boolean) "on" else "off"}."
            }
            "volume" -> {
                val am = ctx.getSystemService(AudioManager::class.java)
                val dir = when (a["direction"]) { "up" -> AudioManager.ADJUST_RAISE; "down" -> AudioManager.ADJUST_LOWER; "mute" -> AudioManager.ADJUST_MUTE; else -> AudioManager.ADJUST_UNMUTE }
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI); "Volume ${a["direction"]}."
            }
            "media" -> {
                val am = ctx.getSystemService(AudioManager::class.java)
                val key = when (a["action"]) { "play" -> KeyEvent.KEYCODE_MEDIA_PLAY; "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS }
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)); "Sent ${a["action"]} to the media player."
            }
            "navigate" -> { start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a["destination"] as String)))); "Opening maps to ${a["destination"]}." }
            "web_search" -> { start(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(a["query"] as String)))); "Searching the web for \"${a["query"]}\" in your browser." }
            "emergency" -> { start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))); "Dialer opened with 112. Press call if you need help." }
            "call_contact" -> {
                val c = contacts.resolve(a["who"] as String) ?: error("No contact named \"${a["who"]}\"")
                start(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(c.number)))); "Calling ${c.name}."
            }
            "send_sms" -> {
                val c = contacts.resolve(a["who"] as String) ?: error("No contact named \"${a["who"]}\"")
                val sms = ctx.getSystemService(SmsManager::class.java)
                val parts = sms.divideMessage(a["text"] as String)
                sms.sendMultipartTextMessage(c.number, null, parts, null, null)
                "Message handed to the SMS app for ${c.name}."
            }
            "remember" -> { db.memory().upsert(Memory(kind = "note", text = a["text"] as String)); "Saved to memory." }
            else -> error("Not supported")
        }
    }
}

@Singleton
class Tools @Inject constructor(gate: AndroidPermissionGate, backend: AndroidToolBackend, log: ActivityLog) {
    val executor = ToolExecutor(gate, backend) { msg, ok -> log.log("tool", msg, ok) }
}
