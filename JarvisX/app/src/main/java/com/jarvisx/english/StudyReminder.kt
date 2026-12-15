package com.jarvisx.english

import android.content.Context
import androidx.work.*
import com.jarvisx.core.prefs.Settings
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Optional daily study reminder. Off by default; only notifies if you haven't studied today. */
class StudyReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val s = Settings(applicationContext)
        if (!s.get(Settings.REMIND_ON, false)) return Result.success()
        if (s.get(Settings.LAST_STUDY_DAY, "") == LocalDate.now().toString()) return Result.success()
        val nm = applicationContext.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("study", "Study reminders", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val open = android.app.PendingIntent.getActivity(applicationContext, 7,
            android.content.Intent(applicationContext, com.jarvisx.MainActivity::class.java).putExtra(com.jarvisx.MainActivity.EXTRA_ROUTE, "learn"),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val n = androidx.core.app.NotificationCompat.Builder(applicationContext, "study").setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("Time for English practice").setContentText("A 5-minute lesson keeps your streak going.").setContentIntent(open).setAutoCancel(true).build()
        if (androidx.core.content.ContextCompat.checkSelfPermission(applicationContext, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) nm.notify(43, n)
        return Result.success()
    }

    companion object {
        private const val NAME = "study_reminder"
        fun schedule(ctx: Context, on: Boolean, hour: Int) {
            val wm = WorkManager.getInstance(ctx)
            if (!on) { wm.cancelUniqueWork(NAME); return }
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(hour.coerceIn(0, 23), 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = Duration.between(now, next).toMinutes()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<StudyReminderWorker>(1, TimeUnit.DAYS).setInitialDelay(delay, TimeUnit.MINUTES).build())
        }
    }
}
