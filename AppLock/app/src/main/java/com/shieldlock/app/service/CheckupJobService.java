package com.shieldlock.app.service;

import android.Manifest;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.Notifier;
import com.shieldlock.app.core.Policies;
import com.shieldlock.app.core.Settings;
import com.shieldlock.app.core.SimMonitor;

import java.util.List;

/**
 * Daily automatic security checkup via JobScheduler (battery-aware: only when battery is not
 * low; Android batches it with other work). No permanent background service is used.
 */
public class CheckupJobService extends JobService {
    private static final int JOB_ID = 4401;

    public static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        if (!Settings.bool(c, Settings.DAILY_CHECKUP, true)) { js.cancel(JOB_ID); return; }
        JobInfo ji = new JobInfo.Builder(JOB_ID, new ComponentName(c, CheckupJobService.class))
                .setPeriodic(24L * 3600_000L, 6L * 3600_000L)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .build();
        js.schedule(ji);
    }

    @Override public boolean onStartJob(final JobParameters p) {
        new Thread(new Runnable() {
            @Override public void run() {
                try { CheckupJobService.run(CheckupJobService.this); } finally { jobFinished(p, false); }
            }
        }, "checkup").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    public static int run(Context c) {
        if (!Auth.isSetUp(c)) return 0;
        SimMonitor.check(c);
        String sig = DeviceSecurity.signatureProblem(c);
        if (sig != null) {
            EventLog.add(c, EventLog.TAMPER, sig);
            Notifier.alert(c, Notifier.ID_TAMPER, "App integrity warning", sig, "protection");
        }
        if (!DeviceSecurity.accessibilityEnabled(c) && Settings.bool(c, "svc_ever_on", false)) {
            Notifier.protectionOff(c, "The app-lock service is not enabled.");
        }
        // Permission removal detection (only permissions the owner granted earlier)
        String[][] perms = {{Manifest.permission.CAMERA, Settings.INTRUDER_PHOTO, "Camera (intruder photo)"},
                {Manifest.permission.SEND_SMS, Settings.SMS_ALERTS, "SMS (emergency alerts)"}};
        for (String[] pm : perms) {
            if (Settings.bool(c, pm[1], false) && c.checkSelfPermission(pm[0]) != PackageManager.PERMISSION_GRANTED) {
                EventLog.add(c, EventLog.PERMISSION_LOST, pm[2] + " permission was removed — feature turned off");
                Settings.set(c, pm[1], false);
            }
        }
        if (Settings.bool(c, "notif_was_allowed", false) && !Notifier.canPost(c)) {
            EventLog.add(c, EventLog.PERMISSION_LOST, "Notification permission was removed");
            Settings.set(c, "notif_was_allowed", false);
        }
        List<Policies.Check> checks = DeviceSecurity.checks(c);
        int score = Policies.score(checks);
        int prev = Settings.integer(c, "last_score", -1);
        Settings.set(c, "last_score", score);
        Settings.set(c, "last_checkup", System.currentTimeMillis());
        EventLog.add(c, EventLog.CHECKUP, "Automatic security checkup: score " + score + "/100");
        if (prev >= 0 && score < prev - 5) {
            Notifier.status(c, Notifier.ID_CHECKUP, "Security score dropped to " + score,
                    "Open ShieldLock to see what changed.", "reports");
        }
        return score;
    }
}
