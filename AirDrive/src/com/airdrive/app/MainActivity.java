package com.airdrive.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int BG = 0xFF0E1020, CARD = 0xFF181B33, PRIMARY = 0xFF6C5CE7, GREEN = 0xFF22D3A6, RED = 0xFFFF5470, MUTED = 0xFF9AA0B8;
    static final String[] ROOTS = {"All storage", "Download", "DCIM", "Pictures", "Documents", "Music", "Movies"};
    static final int[] AUTO = {15, 30, 60, 120, 0};

    SharedPreferences prefs;
    LinearLayout body;
    TextView status, urls, pw, stats, logView;
    Button main;
    boolean showPw = true;
    final Handler h = new Handler(Looper.getMainLooper());
    final Runnable tick = new Runnable() { public void run() { refresh(); h.postDelayed(this, 1000); } };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs = getSharedPreferences("ad", MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        build();
    }

    @Override protected void onResume() { super.onResume(); build(); h.post(tick); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    GradientDrawable bg(int c, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(r)); return g; }

    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }

    Button btn(String s, int color, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(s); x.setAllCaps(false); x.setTextColor(Color.WHITE); x.setTextSize(15);
        x.setBackground(bg(color, 12)); x.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.topMargin = dp(8);
        x.setLayoutParams(lp);
        return x;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(bg(CARD, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        body.addView(c);
        return c;
    }

    static Boolean forceStorageOk; // test hook

    boolean storageOk() {
        if (forceStorageOk != null) return forceStorageOk;
        if (Build.VERSION.SDK_INT >= 30) {
            try { return Environment.isExternalStorageManager(); } catch (RuntimeException e) { return false; }
        }
        return checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED;
    }

    void askStorage() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
        } else requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { build(); }

    static boolean running() { FileServer s = ServerService.server; return s != null && s.isRunning(); }

    void build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(20), dp(16), dp(24));
        sv.addView(body);
        setContentView(sv);

        body.addView(tv("📡 AirDrive", 28, Color.WHITE, true));
        body.addView(tv("Phone file server for your Wi-Fi / hotspot", 14, MUTED, false));

        if (!storageOk()) {
            LinearLayout c = card();
            c.addView(tv("Storage access needed", 17, Color.WHITE, true));
            c.addView(tv("AirDrive needs \"All files access\" to show your phone's files in the browser. Files never leave your local network.", 13, MUTED, false));
            c.addView(btn("Grant access", PRIMARY, new View.OnClickListener() { public void onClick(View v) { askStorage(); } }));
            return;
        }

        LinearLayout s = card();
        status = tv("", 18, Color.WHITE, true);
        s.addView(status);
        main = btn("", PRIMARY, new View.OnClickListener() {
            public void onClick(View v) {
                if (running()) stopService(new Intent(MainActivity.this, ServerService.class));
                else {
                    Intent i = new Intent(MainActivity.this, ServerService.class);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                }
                h.postDelayed(new Runnable() { public void run() { build(); } }, 600);
            }
        });
        main.getLayoutParams().height = dp(58);
        main.setTextSize(18);
        s.addView(main);
        urls = tv("", 16, GREEN, true);
        urls.setTextIsSelectable(true);
        s.addView(urls);
        pw = tv("", 22, Color.WHITE, true);
        pw.setLetterSpacing(0.12f);
        s.addView(pw);
        stats = tv("", 13, MUTED, false);
        s.addView(stats);

        if (running()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button copy = btn("Copy link", 0xFF252849, new View.OnClickListener() {
                public void onClick(View v) {
                    List<String> l = links();
                    if (l.isEmpty()) { toast("Connect to Wi-Fi or turn on hotspot"); return; }
                    ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("AirDrive", l.get(0)));
                    toast("Copied " + l.get(0));
                }
            });
            Button share = btn("Share link", 0xFF252849, new View.OnClickListener() {
                public void onClick(View v) {
                    List<String> l = links();
                    if (l.isEmpty()) { toast("Connect to Wi-Fi or turn on hotspot"); return; }
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, l.get(0)), "Share link"));
                }
            });
            LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(46), 1);
            half.topMargin = dp(8); half.rightMargin = dp(4);
            copy.setLayoutParams(half);
            LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, dp(46), 1);
            half2.topMargin = dp(8); half2.leftMargin = dp(4);
            share.setLayoutParams(half2);
            row.addView(copy); row.addView(share);
            s.addView(row);
            s.addView(btn("🔑 New password (logs everyone out)", 0xFF252849, new View.OnClickListener() {
                public void onClick(View v) {
                    FileServer fs = ServerService.server;
                    if (fs == null) return;
                    ServerService.password = ServerService.newPassword();
                    fs.setPassword(ServerService.password);
                    ServerService.addLog("Password changed, all devices logged out");
                    refresh();
                }
            }));
            s.addView(btn(showPw ? "Hide password" : "Show password", 0xFF252849, new View.OnClickListener() {
                public void onClick(View v) { showPw = !showPw; build(); }
            }));
            s.addView(btn("⛔ Kick all devices", RED, new View.OnClickListener() {
                public void onClick(View v) { FileServer fs = ServerService.server; if (fs != null) { fs.kickAll(); ServerService.addLog("All devices kicked"); toast("Everyone logged out"); } }
            }));
        }

        LinearLayout o = card();
        o.addView(tv("Options", 17, Color.WHITE, true));
        Switch w = new Switch(this);
        w.setText("Allow changes (upload, rename, delete)");
        w.setTextColor(Color.WHITE);
        w.setChecked(prefs.getBoolean("write", false));
        w.setPadding(0, dp(8), 0, dp(8));
        w.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean("write", on).apply();
                FileServer fs = ServerService.server;
                if (fs != null) { fs.setWrite(on); ServerService.addLog(on ? "Changes ALLOWED" : "Read-only mode"); }
            }
        });
        o.addView(w);
        o.addView(tv("Off = visitors can only view and download. Deleted files go to a Trash folder.", 12, MUTED, false));

        final String root = prefs.getString("root", "All storage");
        o.addView(btn("📁 Shared folder: " + root, 0xFF252849, new View.OnClickListener() {
            public void onClick(View v) {
                int i = 0;
                for (int k = 0; k < ROOTS.length; k++) if (ROOTS[k].equals(root)) i = k;
                prefs.edit().putString("root", ROOTS[(i + 1) % ROOTS.length]).apply();
                if (running()) toast("Restart the server to apply");
                build();
            }
        }));
        final int auto = prefs.getInt("auto", 60);
        o.addView(btn("⏱ Auto-stop: " + (auto == 0 ? "never" : auto + " min"), 0xFF252849, new View.OnClickListener() {
            public void onClick(View v) {
                int i = 0;
                for (int k = 0; k < AUTO.length; k++) if (AUTO[k] == auto) i = k;
                prefs.edit().putInt("auto", AUTO[(i + 1) % AUTO.length]).apply();
                if (running()) toast("Applies next start");
                build();
            }
        }));
        LinearLayout pr = new LinearLayout(this);
        pr.setOrientation(LinearLayout.HORIZONTAL);
        pr.setGravity(Gravity.CENTER_VERTICAL);
        pr.addView(tv("Port  ", 15, Color.WHITE, false));
        final EditText port = new EditText(this);
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        port.setText(String.valueOf(prefs.getInt("port", 8080)));
        port.setTextColor(Color.WHITE);
        port.setEms(5);
        pr.addView(port);
        Button save = new Button(this);
        save.setText("Save"); save.setAllCaps(false);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    int p = Integer.parseInt(port.getText().toString().trim());
                    if (p < 1024 || p > 65535) throw new NumberFormatException();
                    prefs.edit().putInt("port", p).apply();
                    toast(running() ? "Saved. Restart to apply." : "Saved");
                } catch (NumberFormatException e) { toast("Use a port from 1024 to 65535"); }
            }
        });
        pr.addView(save);
        o.addView(pr);

        LinearLayout sec = card();
        sec.addView(tv("🛡 Security", 17, Color.WHITE, true));
        sec.addView(tv("• New random password every start, 5 wrong tries = 5 min lock\n• Only devices on your Wi-Fi / hotspot can connect\n• Session cookie tied to the device's IP, 1 h timeout\n• Anti-CSRF token, DNS-rebinding guard, strict CSP\n• Files can't escape the shared folder (symlinks blocked)\n• Read-only by default; deletes go to Trash\n• Share links: one download, expire in 10 min\n• Screen is hidden from screenshots/recorders\n\n⚠ Traffic is plain HTTP: use it only on networks you trust (your own Wi-Fi or hotspot).", 13, MUTED, false));

        LinearLayout lg = card();
        lg.addView(tv("Activity log", 17, Color.WHITE, true));
        logView = tv("", 12, MUTED, false);
        logView.setTypeface(Typeface.MONOSPACE);
        lg.addView(logView);
        lg.addView(btn("Clear log", 0xFF252849, new View.OnClickListener() {
            public void onClick(View v) { synchronized (ServerService.LOG) { ServerService.LOG.clear(); } refresh(); }
        }));
        refresh();
    }

    static List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        String n = ni.getName();
                        String kind = n.startsWith("wlan") ? "Wi-Fi" : (n.startsWith("ap") || n.startsWith("swlan") || n.contains("softap")) ? "Hotspot" : n.startsWith("rndis") || n.startsWith("usb") ? "USB" : n;
                        out.add(a.getHostAddress() + "|" + kind);
                    }
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    List<String> links() {
        List<String> l = new ArrayList<>();
        FileServer fs = ServerService.server;
        if (fs == null) return l;
        for (String a : addresses()) l.add("http://" + a.split("\\|")[0] + ":" + fs.port());
        return l;
    }

    static String size(long b) {
        if (b < 1024) return b + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double d = b;
        int i = -1;
        do { d /= 1024; i++; } while (d >= 1024 && i < 3);
        return String.format(Locale.US, "%.1f %s", d, u[i]);
    }

    void refresh() {
        if (status == null || main == null) return;
        FileServer fs = ServerService.server;
        boolean on = running();
        status.setText(on ? "● Server is ON" : "○ Server is OFF");
        status.setTextColor(on ? GREEN : MUTED);
        main.setText(on ? "Stop server" : "Start server");
        main.setBackground(bg(on ? RED : PRIMARY, 14));
        if (on) {
            StringBuilder sb = new StringBuilder("Open in any browser on the same network:\n");
            List<String> ad = addresses();
            if (ad.isEmpty()) sb.append("(not on Wi-Fi: connect to Wi-Fi or turn on hotspot)");
            for (String a : ad) { String[] p = a.split("\\|"); sb.append("http://").append(p[0]).append(':').append(fs.port()).append("   ").append(p[1]).append('\n'); }
            urls.setText(sb.toString().trim());
            pw.setText("Password: " + (showPw ? ServerService.password : "••••••••"));
            long left = ServerService.stopAt == 0 ? -1 : (ServerService.stopAt - System.currentTimeMillis()) / 60000 + 1;
            stats.setText("Devices logged in: " + fs.sessionCount() + "   •   Sent " + size(fs.bytesOut()) + "   •   Received " + size(fs.bytesIn())
                    + "\n" + (fs.isWrite() ? "Changes allowed" : "Read-only") + (left > 0 ? "   •   auto-stop in " + left + " min" : ""));
        } else {
            urls.setText(ServerService.error == null ? "" : ServerService.error);
            pw.setText("");
            stats.setText("Your phone and the other device must be on the same Wi-Fi, or the other device joins your hotspot.");
        }
        if (logView != null) {
            StringBuilder sb = new StringBuilder();
            synchronized (ServerService.LOG) { for (int i = 0; i < Math.min(40, ServerService.LOG.size()); i++) sb.append(ServerService.LOG.get(i)).append('\n'); }
            logView.setText(sb.length() == 0 ? "No activity yet" : sb.toString().trim());
        }
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
