package com.airdrive.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Foreground service that owns the FileServer so it keeps running with the screen off. */
public class ServerService extends Service {
    public static final String STOP = "com.airdrive.app.STOP";
    static final String CH = "server";
    static volatile FileServer server;
    static volatile String password = "";
    static volatile String error;
    static volatile long stopAt;
    static final List<String> LOG = new ArrayList<>();

    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable autoStop = new Runnable() { public void run() { addLog("Auto-stop timer reached"); stopSelf(); } };

    static void addLog(String s) {
        synchronized (LOG) {
            LOG.add(0, new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + s);
            while (LOG.size() > 300) LOG.remove(LOG.size() - 1);
        }
    }

    static String newPassword() {
        String abc = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(abc.charAt(r.nextInt(abc.length())));
        return sb.toString();
    }

    static File rootFor(String choice) {
        File base = Environment.getExternalStorageDirectory();
        if (choice == null || choice.equals("All storage")) return base;
        File f = new File(base, choice);
        return f.isDirectory() ? f : base;
    }

    private String asset(String name) throws IOException {
        InputStream in = getAssets().open(name);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int k;
            while ((k = in.read(b)) > 0) bo.write(b, 0, k);
            return bo.toString("UTF-8");
        } finally { in.close(); }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, notif("Starting…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(1, notif("Starting…"));
        if (server != null && server.isRunning()) return START_NOT_STICKY;
        SharedPreferences p = getSharedPreferences("ad", MODE_PRIVATE);
        error = null;
        try {
            password = newPassword();
            FileServer fs = new FileServer(rootFor(p.getString("root", "All storage")), password, asset("login.html"), asset("index.html"),
                    new FileServer.Log() { public void line(String s) { addLog(s); } });
            fs.setWrite(p.getBoolean("write", false));
            int port = p.getInt("port", 8080);
            IOException last = null;
            for (int i = 0; i < 10; i++) {
                try { fs.start(port + i, true); last = null; break; } catch (IOException e) { last = e; }
            }
            if (last != null) throw last;
            int mins = p.getInt("auto", 60);
            stopAt = mins > 0 ? System.currentTimeMillis() + mins * 60000L : 0;
            fs.setAutoStopAt(stopAt);
            if (mins > 0) h.postDelayed(autoStop, mins * 60000L);
            server = fs;
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "airdrive:server");
            wake.acquire(mins > 0 ? mins * 60000L : 6 * 3600000L);
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) { wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "airdrive"); wifi.acquire(); }
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, notif("Sharing on port " + fs.port() + (fs.isWrite() ? " · changes allowed" : " · read-only")));
        } catch (Exception e) {
            error = "Could not start: " + e.getMessage();
            addLog(error);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Notification notif(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CH, "File server", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CH);
        } else b = new Notification.Builder(this);
        int fl = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), fl);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ServerService.class).setAction(STOP), fl);
        b.setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("AirDrive server is ON").setContentText(text)
                .setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null, "Stop", stop).build());
        return b.build();
    }

    @Override
    public void onDestroy() {
        h.removeCallbacks(autoStop);
        if (server != null) server.stop();
        server = null;
        password = "";
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (RuntimeException ignored) { }
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (RuntimeException ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
