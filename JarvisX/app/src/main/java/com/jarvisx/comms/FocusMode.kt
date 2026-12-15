package com.jarvisx.comms

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import androidx.work.*
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Settings
import com.jarvisx.tools.PhoneFeatures
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Focus Mode.
 * - Safe build: switches the phone's own Do Not Disturb to "priority only" (needs the user to allow
 *   Do Not Disturb access once). The user's DND exceptions (alarms, starred callers…) still apply.
 * - Full build: additionally removes notifications from apps the user picked, via notification access.
 * A timed Focus Mode is ended by [FocusEndWorker], even if Jarvis is closed.
 */
@Singleton
class FocusMode @Inject constructor(@ApplicationContext private val ctx: Context, private val settings: Settings, private val log: ActivityLog) {
    val blockedCount = MutableStateFlow(0)
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    fun dndGranted() = nm.isNotificationPolicyAccessGranted
    fun listenerGranted() = (android.provider.Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: "")
        .contains(ComponentName(ctx, JarvisNotificationListener::class.java).flattenToString())
    fun accessSettingsAction(): String = if (PhoneFeatures.direct) android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS else android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS

    suspend fun active(now: Long = System.currentTimeMillis()): Boolean {
        if (!settings.get(Settings.FOCUS_ON, false)) return false
        val until = settings.get(Settings.FOCUS_UNTIL, 0L)
        if (until > 0 && now >= until) { set(false, null); return false }
        return true
    }

    suspend fun set(on: Boolean, minutes: Int?) {
        if (!PhoneFeatures.direct) {
            if (!dndGranted()) throw IllegalStateException("Allow Do Not Disturb access for Jarvis X in Android settings first")
            nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        }
        settings.set(Settings.FOCUS_ON, on)
        settings.set(Settings.FOCUS_UNTIL, if (on && minutes != null) System.currentTimeMillis() + minutes * 60_000L else 0L)
        val wm = WorkManager.getInstance(ctx)
        if (on && minutes != null) wm.enqueueUniqueWork(FocusEndWorker.NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<FocusEndWorker>().setInitialDelay(minutes.toLong(), TimeUnit.MINUTES).build())
        else wm.cancelUniqueWork(FocusEndWorker.NAME)
        if (on) blockedCount.value = 0
        log.log("notifications", if (on) "Focus Mode on" + (minutes?.let { " for $it min" } ?: "") else "Focus Mode off")
    }

    suspend fun shouldBlock(pkg: String): Boolean = active() && pkg in settings.get(Settings.NOTIF_BLOCKED, emptySet())
}

class FocusEndWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val s = Settings(applicationContext)
        if (!s.get(Settings.FOCUS_ON, false)) return Result.success()
        s.set(Settings.FOCUS_ON, false); s.set(Settings.FOCUS_UNTIL, 0L)
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (!PhoneFeatures.direct && nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        return Result.success()
    }
    companion object { const val NAME = "focus_end" }
}
