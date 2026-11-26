package com.ramguard.app;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;

public class CleanService extends Service {
    private static final String CH = "ramguard";
    private Handler handler;
    private long lastClean = 0;
    private String lastFg = null;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            final android.content.SharedPreferences p = Cleaner.prefs(CleanService.this);
            final long now = System.currentTimeMillis();
            final long every = p.getInt("interval", 2) * 60_000L;
            final boolean gameMode = p.getBoolean("gameMode", true);
            final String fg = gameMode ? Cleaner.foreground(CleanService.this) : null;
            final boolean gaming = fg != null && Cleaner.isGamePkg(CleanService.this, fg);
            final boolean launched = gaming && !fg.equals(lastFg);
            lastFg = fg;
            if (launched || now - lastClean >= every) {
                lastClean = now;
                final int mode = launched ? Cleaner.FORCE : (gaming ? Cleaner.GAME : Cleaner.NORMAL);
                new Thread(() -> {
                    long f = Cleaner.clean(CleanService.this, mode, fg);
                    notifyState((gaming ? "Game mode: " : "") + "Last clean freed " + f + " MB");
                }).start();
            }
            handler.postDelayed(this, 10_000L);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "RamGuard", NotificationManager.IMPORTANCE_LOW));
    }

    private Notification build(String text) {
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH).setContentTitle("RamGuard active")
                .setContentText(text).setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentIntent(pi).setOngoing(true).build();
    }

    private void notifyState(String text) {
        getSystemService(NotificationManager.class).notify(1, build(text));
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, build("Running"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, build("Running"));
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_STICKY;
    }

    @Override public void onDestroy() { handler.removeCallbacks(tick); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
