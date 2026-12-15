package com.jarvisx.backup

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

/**
 * Scheduled backups cannot run unattended with a password-only key (we never store the backup password).
 * So the scheduled job only reminds the user to make a backup; it never writes data on its own.
 */
class BackupReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val nm = applicationContext.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("backup", "Backup reminders", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val n = androidx.core.app.NotificationCompat.Builder(applicationContext, "backup").setSmallIcon(android.R.drawable.ic_menu_save)
            .setContentTitle("Time for a Jarvis backup").setContentText("Open Backup & recovery to save an encrypted copy.").setAutoCancel(true).build()
        if (androidx.core.content.ContextCompat.checkSelfPermission(applicationContext, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) nm.notify(42, n)
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context, days: Int) {
            val wm = WorkManager.getInstance(ctx)
            if (days <= 0) wm.cancelUniqueWork("backup_reminder")
            else wm.enqueueUniquePeriodicWork("backup_reminder", ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<BackupReminderWorker>(days.toLong(), TimeUnit.DAYS).build())
        }
    }
}
