package com.cleanguard.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/** Optional weekly background scan. Shows a notification only if something risky is found. */
public class ScanJob extends JobService {
    static final int ID = 4712;

    static void set(Context c, boolean on) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        js.cancel(ID);
        if (on) js.schedule(new JobInfo.Builder(ID, new ComponentName(c, ScanJob.class))
                .setPeriodic(7L * 24 * 3600 * 1000).setPersisted(true).build());
    }

    @Override
    public boolean onStartJob(final JobParameters p) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    if (Defs.prefs(ScanJob.this).getBoolean("auto", true)) Defs.update(ScanJob.this);
                    int[] counts = new int[2];
                    List<Finding> l = Scanner.scanApps(ScanJob.this, counts);
                    int high = 0, med = 0;
                    StringBuilder names = new StringBuilder();
                    for (Finding f : l) {
                        if (f.level >= Finding.HIGH) { high++; if (names.length() < 120) names.append(f.title).append(", "); }
                        else if (f.level == Finding.MED) med++;
                    }
                    if (high + med > 0) notifyUser(high, med, names.toString());
                } catch (Throwable ignored) { }
                jobFinished(p, false);
            }
        }).start();
        return true;
    }

    void notifyUser(int high, int med, String names) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("alerts", "Security alerts", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(this, "alerts");
        } else b = new Notification.Builder(this);
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        b.setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("CleanGuard: " + high + " high-risk, " + med + " medium app(s)")
                .setContentText(names.isEmpty() ? "Open CleanGuard to review." : names)
                .setContentIntent(pi).setAutoCancel(true);
        nm.notify(1, b.build());
    }

    @Override
    public boolean onStopJob(JobParameters p) { return true; }
}
