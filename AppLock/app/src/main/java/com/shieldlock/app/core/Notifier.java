package com.shieldlock.app.core;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import com.shieldlock.app.R;
import com.shieldlock.app.service.ActionReceiver;
import com.shieldlock.app.ui.MainActivity;

/** All user-visible notifications. Respects the "private notifications" privacy setting. */
public final class Notifier {
    private Notifier() {}

    public static final String CH_ALERTS = "alerts";
    public static final String CH_STATUS = "status";
    public static final int ID_BREAK_IN = 10, ID_PROTECTION = 11, ID_EMERGENCY = 12, ID_SIM = 13,
            ID_TAMPER = 14, ID_ADMIN = 15, ID_CHECKUP = 16, ID_NEW_APP_BASE = 1000;

    public static void createChannels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel a = new NotificationChannel(CH_ALERTS, "Security alerts", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("Break-in attempts, protection turned off, SIM changes, tampering");
        a.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        NotificationChannel s = new NotificationChannel(CH_STATUS, "Status & suggestions", NotificationManager.IMPORTANCE_DEFAULT);
        s.setDescription("Emergency mode status, new-app suggestions, security checkups");
        s.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(a);
        nm.createNotificationChannel(s);
    }

    public static boolean canPost(Context c) {
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return nm != null && nm.areNotificationsEnabled();
    }

    private static PendingIntent open(Context c, String screen) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (screen != null) i.putExtra(MainActivity.EXTRA_SCREEN, screen);
        return PendingIntent.getActivity(c, screen == null ? 0 : screen.hashCode(), i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Notification.Builder base(Context c, String channel, String title, String text, String screen) {
        Notification.Builder b = new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setColor(0xFF2563EB)
                .setContentIntent(open(c, screen));
        if (Settings.bool(c, Settings.PRIVATE_NOTIFICATIONS, true)) {
            b.setVisibility(Notification.VISIBILITY_PRIVATE);
            b.setPublicVersion(new Notification.Builder(c, channel)
                    .setSmallIcon(R.drawable.ic_stat_shield)
                    .setContentTitle("ShieldLock")
                    .setContentText("Security notification")
                    .build());
        }
        return b;
    }

    public static void post(Context c, int id, Notification.Builder b) {
        if (!canPost(c)) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        try {
            nm.notify(id, b.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void cancel(Context c, int id) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(id);
    }

    public static void alert(Context c, int id, String title, String text, String screen) {
        post(c, id, base(c, CH_ALERTS, title, text, screen));
    }

    public static void status(Context c, int id, String title, String text, String screen) {
        post(c, id, base(c, CH_STATUS, title, text, screen));
    }

    public static void maybeBreakIn(Context c, int failures, String where) {
        if (!Settings.bool(c, Settings.BREAK_IN_ALERTS, true)) return;
        if (failures < Settings.intruderThreshold(c)) return;
        alert(c, ID_BREAK_IN, "Break-in attempt detected",
                failures + " wrong attempts on " + where + ". Open the Intruder screen for details.", "intruder");
    }

    public static void protectionOff(Context c, String what) {
        alert(c, ID_PROTECTION, "Protection is OFF",
                what + " Your locked apps are not protected until you turn it back on.", "protection");
    }

    public static void emergencyActive(Context c) {
        Notification.Builder b = base(c, CH_STATUS, "Emergency lock is active",
                "All protected apps relock on every exit. Tap to manage.", "emergency")
                .setOngoing(true).setAutoCancel(false);
        post(c, ID_EMERGENCY, b);
    }

    public static void newApp(Context c, String pkg) {
        Intent lock = new Intent(c, ActionReceiver.class).setAction(ActionReceiver.ACTION_LOCK_APP).putExtra("pkg", pkg);
        PendingIntent pi = PendingIntent.getBroadcast(c, pkg.hashCode(), lock,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = base(c, CH_STATUS, "New app installed",
                AppLabels.label(c, pkg) + " was installed. Do you want to lock it?", "apps")
                .addAction(new Notification.Action.Builder(null, "Lock it", pi).build());
        post(c, ID_NEW_APP_BASE + (pkg.hashCode() & 0xfff), b);
    }
}
