package com.ramguard.app;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;

public class CleanService extends Service {
    private static final String CH = "ramguard";
    private Handler handler;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            new Thread(() -> {
                long f = Cleaner.clean(CleanService.this);
                notifyState("Last clean freed " + f + " MB");
            }).start();
            long mins = Cleaner.prefs(CleanService.this).getInt("interval", 2);
            handler.postDelayed(this, mins * 60_000L);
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
