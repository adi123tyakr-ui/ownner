package com.jarvisx.comms

import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Focus Mode: while on, notifications from the apps the user picked are removed as soon as they arrive.
 * Uses the notification-listener access the user granted; ongoing (non-dismissible) notifications such as
 * calls, navigation or music players cannot be removed by any app and are left alone.
 */
@Singleton
class FocusMode @Inject constructor(private val settings: Settings, private val log: ActivityLog) {
    val blockedCount = MutableStateFlow(0)

    suspend fun active(now: Long = System.currentTimeMillis()): Boolean {
        if (!settings.get(Settings.FOCUS_ON, false)) return false
        val until = settings.get(Settings.FOCUS_UNTIL, 0L)
        if (until > 0 && now >= until) { set(false, null); return false }
        return true
    }

    suspend fun set(on: Boolean, minutes: Int?) {
        settings.set(Settings.FOCUS_ON, on)
        settings.set(Settings.FOCUS_UNTIL, if (on && minutes != null) System.currentTimeMillis() + minutes * 60_000L else 0L)
        if (on) blockedCount.value = 0
        log.log("notifications", if (on) "Focus Mode on" + (minutes?.let { " for $it min" } ?: "") else "Focus Mode off (${blockedCount.value} notifications blocked)")
    }

    suspend fun shouldBlock(pkg: String): Boolean = active() && pkg in settings.get(Settings.NOTIF_BLOCKED, emptySet())
}
