package com.cleanguard.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.widget.EditText;
import android.text.InputType;
import android.widget.FrameLayout;
import android.view.WindowInsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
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
import android.os.StatFs;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    static int BG = 0xFF0E1020, CARD = 0xFF181B33, PRIMARY = 0xFF6C5CE7, GREEN = 0xFF22D3A6,
            RED = 0xFFFF5470, ORANGE = 0xFFFFB020, YELLOW = 0xFFF1C40F, TEXT = 0xFFFFFFFF, MUTED = 0xFF9AA0B8;
    static int[][] GRAD = {{0xFF6C5CE7, 0xFF8E7CFF}, {0xFF22D3A6, 0xFF1AA3C7}, {0xFFFF7A59, 0xFFFFB020}, {0xFF3B82F6, 0xFF6C5CE7}, {0xFFEC4899, 0xFF8B5CF6}, {0xFF14B8A6, 0xFF22D3A6}};
    static final String[] THEMES = {"Dark", "AMOLED", "Light", "Ocean", "Sunset"};
    static boolean lightTheme;

    static void applyTheme(String name) {
        lightTheme = false;
        GREEN = 0xFF22D3A6; RED = 0xFFFF5470; ORANGE = 0xFFFFB020;
        TEXT = 0xFFFFFFFF; MUTED = 0xFF9AA0B8;
        if ("AMOLED".equals(name)) { BG = 0xFF000000; CARD = 0xFF121216; PRIMARY = 0xFF7C6CFF; }
        else if ("Light".equals(name)) { BG = 0xFFF3F4FA; CARD = 0xFFFFFFFF; PRIMARY = 0xFF5B4BDB; TEXT = 0xFF1B1E32; MUTED = 0xFF6B7088; GREEN = 0xFF10A37F; RED = 0xFFE0334F; ORANGE = 0xFFE08A00; lightTheme = true; }
        else if ("Ocean".equals(name)) { BG = 0xFF071A24; CARD = 0xFF0E2C3A; PRIMARY = 0xFF1AA3C7; }
        else if ("Sunset".equals(name)) { BG = 0xFF1A0F14; CARD = 0xFF2A1820; PRIMARY = 0xFFFF7A59; }
        else { BG = 0xFF0E1020; CARD = 0xFF181B33; PRIMARY = 0xFF6C5CE7; }
        int p = PRIMARY, p2 = (PRIMARY & 0xFF000000) | (Math.min(255, ((PRIMARY >> 16) & 255) + 40) << 16) | (Math.min(255, ((PRIMARY >> 8) & 255) + 40) << 8) | Math.min(255, (PRIMARY & 255) + 40);
        GRAD = new int[][]{{p, p2}, {0xFF22D3A6, 0xFF1AA3C7}, {0xFFFF7A59, 0xFFFFB020}, {0xFF3B82F6, 0xFF6C5CE7}, {0xFFEC4899, 0xFF8B5CF6}, {0xFF14B8A6, 0xFF22D3A6}};
    }

    private LinearLayout body;
    private TextView titleTv;
    private final ArrayDeque<Object[]> stack = new ArrayDeque<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private FileIndex idx;
    private Runnable afterStorage;
    private volatile FileIndex building;
    private List<Finding> lastApps, lastFiles;
    private String newAppsMsg;
    private TextView backTv;
    private LinearLayout navBar;
    private int tab;
    private long lastActive;
    private boolean lockShowing;
    private final String[] TAB_NAMES = {"CleanGuard", "Protect", "Clean & Boost", "More"};

    // ------------------------------------------------------------------ lifecycle
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("cg", MODE_PRIVATE);
        applyTheme(prefs.getString("theme", "Dark"));
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        if (lightTheme) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        if (prefs.getBoolean("secure", false)) getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE);
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in;
            }
        });
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(14), dp(16), dp(10));
        backTv = tv("‹", 30, TEXT, true);
        backTv.setPadding(dp(14), 0, dp(14), dp(4));
        backTv.setVisibility(View.GONE);
        backTv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { onBackPressed(); } });
        header.addView(backTv);
        titleTv = tv("CleanGuard", 22, TEXT, true);
        header.addView(titleTv);
        root.addView(header);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), 0, dp(14), dp(24));
        // Phones use the full width; tablets / landscape get a centred column at most 640dp wide.
        int screenW = getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Math.min(screenW, dp(640)), -2, Gravity.CENTER_HORIZONTAL);
        sv.addView(body, bp);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(CARD);
        String[] icons = {"🏠", "🛡", "🚀", "☰"}, names = {"Home", "Protect", "Clean", "More"};
        for (int i = 0; i < 4; i++) {
            final int k = i;
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(8));
            t.addView(tv(icons[i], 20, TEXT, false));
            TextView n = tv(names[i], 11, MUTED, true);
            n.setGravity(Gravity.CENTER);
            t.addView(n);
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { setTab(k); } });
            navBar.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        root.addView(navBar);
        setContentView(root);
        root.requestApplyInsets();
        UpdateJob.schedule(this);
        checkNewApps();
        if (prefs.getBoolean("auto", true) && Defs.stale(this)) {
            bg.execute(new Runnable() { public void run() { try { Defs.update(MainActivity.this); } catch (Throwable ignored) { } } });
        }
        setTab(0);
        addShortcuts();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
    }

    void handleIntent(Intent i) {
        if (i != null && i.getStringExtra("go") != null) {
            String g = i.getStringExtra("go");
            i.removeExtra("go");
            if (g.equals("boost")) push("Boost", new Runnable() { public void run() { boost(); } });
            else if (g.equals("scan")) push("Full scan", new Runnable() { public void run() { fullScan(); } });
            return;
        }
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String t = i.getStringExtra(Intent.EXTRA_TEXT);
        if (t == null || t.trim().isEmpty()) return;
        java.util.regex.Matcher mt = java.util.regex.Pattern.compile("(?i)https?://\\S+").matcher(t);
        final String link = mt.find() ? mt.group() : t.trim();
        push("Link checker", new Runnable() { public void run() { linkCheck(link); } });
    }

    /** Compares installed apps with the list from the last visit and flags new risky ones. */
    void checkNewApps() {
        bg.execute(new Runnable() {
            public void run() {
                try {
                    PackageManager pm = getPackageManager();
                    java.util.Set<String> now = new java.util.HashSet<>();
                    for (PackageInfo pi : pm.getInstalledPackages(0)) {
                        ApplicationInfo ai = pi.applicationInfo;
                        if (ai != null && (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0) now.add(pi.packageName);
                    }
                    String old = prefs.getString("pkgs", "");
                    prefs.edit().putString("pkgs", Scanner.join(new ArrayList<>(now)).replace(" • ", "\n")).apply();
                    if (old.isEmpty()) return;
                    java.util.Set<String> before = new java.util.HashSet<>(java.util.Arrays.asList(old.split("\\n")));
                    List<String> fresh = new ArrayList<>();
                    for (String p : now) if (!before.contains(p)) fresh.add(p);
                    if (fresh.isEmpty()) return;
                    List<Finding> l = Scanner.scanApps(MainActivity.this, null);
                    StringBuilder sb = new StringBuilder("New app(s) since your last visit: ");
                    int flagged = 0;
                    for (String p : fresh) {
                        String label = p;
                        try { label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0))); } catch (Exception ignored) { }
                        boolean bad = false;
                        for (Finding f : l) if (p.equals(f.pkg)) bad = true;
                        if (bad) flagged++;
                        sb.append(label).append(bad ? " (⚠ risky)" : "").append(", ");
                    }
                    final String msg = sb.toString().replaceAll(", $", "") + (flagged > 0 ? "\nOpen 'Scan apps' to review." : "\nNothing risky found.");
                    ui.post(new Runnable() { public void run() { newAppsMsg = msg; if (stack.size() == 1) render("CleanGuard", new Runnable() { public void run() { home(); } }); } });
                } catch (Throwable ignored) { }
            }
        });
    }

    @Override
    protected void onPause() {
        lastActive = System.currentTimeMillis();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pinSet() && !lockShowing && System.currentTimeMillis() - lastActive > 30000) showLock();
        if (afterStorage != null && storageOk()) {
            Runnable r = afterStorage;
            afterStorage = null;
            r.run();
        }
    }

    @Override
    public void onBackPressed() {
        if (stack.size() > 1) {
            stack.pop();
            Object[] top = stack.peek();
            render((String) top[0], (Runnable) top[1]);
        } else if (tab != 0) setTab(0);
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (building != null) building.cancelled = true;
        bg.shutdownNow();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ ui helpers
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    TextView tv(String t, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    GradientDrawable bgOf(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(bgOf(CARD, 16));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(10);
        l.setLayoutParams(p);
        return l;
    }

    Button btn(String t, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(color == CARD ? TEXT : 0xFFFFFFFF);
        b.setBackground(bgOf(color, 12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(8);
        b.setLayoutParams(p);
        return b;
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    int levelColor(int l) { return l >= Finding.HIGH ? RED : l == Finding.MED ? ORANGE : l == Finding.LOW ? YELLOW : GREEN; }

    String levelName(int l) { return l >= Finding.HIGH ? "HIGH RISK" : l == Finding.MED ? "MEDIUM" : l == Finding.LOW ? "LOW" : "OK"; }

    void push(String title, Runnable build) {
        stack.push(new Object[]{title, build});
        render(title, build);
    }

    void render(String title, Runnable build) {
        titleTv.setText(title);
        backTv.setVisibility(stack.size() > 1 ? View.VISIBLE : View.GONE);
        body.removeAllViews();
        build.run();
    }

    void loading(String msg) {
        body.removeAllViews();
        LinearLayout c = card();
        c.setGravity(Gravity.CENTER);
        c.addView(new ProgressBar(this));
        TextView t = tv(msg, 15, MUTED, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(10), 0, 0);
        c.addView(t);
        body.addView(c);
    }

    /** Runs work on a background thread, then shows the result on the UI thread (only if screen is still the same). */
    void work(String msg, final Runnable job, final Runnable done) {
        final Object[] mine = stack.peek();
        loading(msg);
        bg.execute(new Runnable() {
            public void run() {
                try { job.run(); } catch (final Throwable t) {
                    ui.post(new Runnable() { public void run() { toast("Error: " + t); } });
                }
                ui.post(new Runnable() {
                    public void run() {
                        if (isFinishing() || stack.peek() != mine) return;
                        body.removeAllViews();
                        done.run();
                    }
                });
            }
        });
    }

    boolean storageOk() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { return Environment.isExternalStorageManager(); } catch (RuntimeException e) { return false; }
        }
        return checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED;
    }

    void needStorage(final Runnable then) {
        if (storageOk()) { then.run(); return; }
        new AlertDialog.Builder(this).setTitle("Allow file access")
                .setMessage("To find junk, large files, duplicates and APK files, CleanGuard needs access to your phone storage. Files are only read on the phone. Nothing is uploaded (the app has no internet permission). Nothing is deleted without your confirmation.")
                .setPositiveButton("Allow", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        afterStorage = then;
                        if (Build.VERSION.SDK_INT >= 30) {
                            try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); }
                            catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
                        } else {
                            requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE"}, 7);
                        }
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == 11 && r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) { render("Wi-Fi safety", new Runnable() { public void run() { wifi(); } }); return; }
        if (afterStorage != null && storageOk()) { Runnable x = afterStorage; afterStorage = null; x.run(); }
    }

    /** Builds (or reuses) the storage index on a worker, then calls then with it. */
    void withIndex(final String msg, final boolean fresh, final IndexUser then) {
        needStorage(new Runnable() {
            public void run() {
                if (idx != null && !fresh) { body.removeAllViews(); then.use(idx); return; }
                work(msg, new Runnable() {
                    public void run() { building = FileIndex.build(); idx = building; building = null; }
                }, new Runnable() { public void run() { then.use(idx); } });
            }
        });
    }

    interface IndexUser { void use(FileIndex ix); }

    // ------------------------------------------------------------------ home
    int[] last() { return new int[]{prefs.getInt("high", -1), prefs.getInt("med", 0), prefs.getInt("low", 0)}; }

    void setTab(int i) {
        tab = i;
        for (int k = 0; k < navBar.getChildCount(); k++) {
            LinearLayout t = (LinearLayout) navBar.getChildAt(k);
            ((TextView) t.getChildAt(1)).setTextColor(k == i ? PRIMARY : MUTED);
            t.setAlpha(k == i ? 1f : 0.75f);
        }
        stack.clear();
        final int which = i;
        push(TAB_NAMES[i], new Runnable() {
            public void run() {
                if (which == 0) home(); else if (which == 1) tabProtect(); else if (which == 2) tabClean(); else tabMore();
            }
        });
    }

    View tile(String emoji, String label, String sub, int g, final Runnable r, final String title) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, GRAD[g % GRAD.length]);
        gd.setCornerRadius(dp(18));
        t.setBackground(gd);
        t.setPadding(dp(14), dp(14), dp(14), dp(14));
        t.addView(tv(emoji, 26, TEXT, false));
        TextView l = tv(label, 14, TEXT, true);
        l.setPadding(0, dp(6), 0, 0);
        t.addView(l);
        if (sub != null) t.addView(tv(sub, 11, 0xCCFFFFFF, false));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { push(title, r); } });
        return t;
    }

    /** Lays tiles out two per row. */
    void grid(View... tiles) {
        for (int i = 0; i < tiles.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = dp(10);
            body.addView(row, rp);
            for (int j = 0; j < 2; j++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f);
                p.leftMargin = j == 1 ? dp(5) : 0;
                p.rightMargin = j == 0 ? dp(5) : 0;
                if (i + j < tiles.length) row.addView(tiles[i + j], p); else row.addView(new View(this), p);
            }
        }
    }

    void sectionTitle(String t) {
        TextView v = tv(t, 13, MUTED, true);
        v.setPadding(dp(4), dp(18), 0, 0);
        body.addView(v);
    }

    void home() {
        int[] l = last();
        LinearLayout s = card();
        s.setGravity(Gravity.CENTER_HORIZONTAL);
        ScoreRing ring = new ScoreRing(this);
        if (l[0] < 0) {
            ring.set(-1, "not scanned");
            s.addView(ring);
            s.addView(tv("Run a scan to see your safety score", 14, MUTED, false));
        } else {
            int score = Math.max(0, 100 - l[0] * 15 - l[1] * 7 - l[2] * 2);
            ring.set(score, score >= 80 ? "protected" : score >= 50 ? "needs attention" : "at risk");
            s.addView(ring);
            TextView st = tv(l[0] + " high • " + l[1] + " medium • " + l[2] + " low", 14, TEXT, true);
            st.setPadding(0, dp(6), 0, 0);
            s.addView(st);
            s.addView(tv("Last scan: " + new Date(prefs.getLong("time", 0)), 12, MUTED, false));
        }
        s.addView(btn("⚡  Scan now", PRIMARY, new View.OnClickListener() { public void onClick(View v) { push("Full scan", new Runnable() { public void run() { fullScan(); } }); } }));
        body.addView(s);
        if (newAppsMsg != null) {
            LinearLayout nb = card();
            nb.addView(tv(newAppsMsg, 13, newAppsMsg.contains("risky)") ? ORANGE : GREEN, false));
            body.addView(nb);
        }
        grid(tile("🚀", "Boost RAM", "free up memory", 2, new Runnable() { public void run() { boost(); } }, "Boost"),
                tile("🧹", "Clean junk", "free up storage", 1, new Runnable() { public void run() { junk(); } }, "Junk cleaner"),
                tile("🔗", "Link check", "spot phishing", 3, new Runnable() { public void run() { linkCheck(null); } }, "Link checker"),
                tile("🔐", "Device check", "settings audit", 4, new Runnable() { public void run() { device(); } }, "Device security"));
        sectionTitle("PHONE STATUS");
        addBar("Storage", Environment.getExternalStorageDirectory());
        addRam();
    }

    void addRam() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            LinearLayout rc = card();
            rc.addView(tv("Memory (RAM)", 15, TEXT, true));
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(1000);
            pb.setProgress((int) ((mi.totalMem - mi.availMem) * 1000 / Math.max(mi.totalMem, 1)));
            rc.addView(pb);
            rc.addView(tv(Util.size(mi.totalMem - mi.availMem) + " used of " + Util.size(mi.totalMem) + " • " + Util.size(mi.availMem) + " free", 12, MUTED, false));
            body.addView(rc);
        } catch (Exception ignored) { }
    }

    void tabProtect() {
        body.addView(btn("⚡  Full scan (apps + files + device)", PRIMARY, new View.OnClickListener() { public void onClick(View v) { push("Full scan", new Runnable() { public void run() { fullScan(); } }); } }));
        grid(tile("🛡", "Scan apps", "risky behaviour", 0, new Runnable() { public void run() { appScan(); } }, "Apps"),
                tile("🦠", "Scan files", "APKs & test files", 4, new Runnable() { public void run() { fileScan(); } }, "File scan"),
                tile("📄", "Check a file", "hash lookup", 3, new Runnable() { public void run() { pickFile(); } }, "Check a file"),
                tile("🔗", "Link checker", "phishing signs", 2, new Runnable() { public void run() { linkCheck(null); } }, "Link checker"),
                tile("🔐", "Device security", "settings audit", 1, new Runnable() { public void run() { device(); } }, "Device security"),
                tile("🔒", "Quarantine", "isolated files", 5, new Runnable() { public void run() { quarantine(); } }, "Quarantine"),
                tile("🔑", "Permissions", "who sees what", 0, new Runnable() { public void run() { permissions(); } }, "Permissions"),
                tile("📶", "Wi-Fi safety", "open / weak networks", 2, new Runnable() { public void run() { wifi(); } }, "Wi-Fi safety"),
                tile("📋", "Clipboard guard", "OTP, cards, links", 4, new Runnable() { public void run() { clipboard(); } }, "Clipboard guard"),
                tile("🕵️", "Tracker detector", "ad & analytics SDKs", 5, new Runnable() { public void run() { trackers(); } }, "Tracker detector"),
                tile("🌐", "Threat lists", "auto-updating", 3, new Runnable() { public void run() { defsScreen(); } }, "Threat definitions"));
    }

    void tabClean() {
        body.addView(btn("🚀  Boost RAM now", PRIMARY, new View.OnClickListener() { public void onClick(View v) { push("Boost", new Runnable() { public void run() { boost(); } }); } }));
        grid(tile("🧹", "Junk cleaner", "temp & empty files", 1, new Runnable() { public void run() { junk(); } }, "Junk cleaner"),
                tile("💬", "Chat media", "WhatsApp, Telegram", 4, new Runnable() { public void run() { chatMedia(); } }, "Chat media"),
                tile("📑", "Duplicates", "identical files", 0, new Runnable() { public void run() { dups(); } }, "Duplicates"),
                tile("🐘", "Large files", "over 50 MB", 2, new Runnable() { public void run() { bigFiles(); } }, "Large files"),
                tile("📥", "Old downloads", "90+ days", 3, new Runnable() { public void run() { oldDownloads(); } }, "Old downloads"),
                tile("📊", "Storage map", "what uses space", 5, new Runnable() { public void run() { storageMap(); } }, "Storage map"),
                tile("📲", "App manager", "largest apps", 0, new Runnable() { public void run() { appManager(); } }, "App manager"),
                tile("💤", "Unused apps", "30+ days", 1, new Runnable() { public void run() { unused(); } }, "Unused apps"));
    }

    void tabMore() {
        grid(tile("💾", "Storage & battery", "phone health", 5, new Runnable() { public void run() { storage(); } }, "Storage"),
                tile("🕘", "History", "past scans", 3, new Runnable() { public void run() { history(); } }, "History"),
                tile("🎨", "Appearance", "5 themes", 4, new Runnable() { public void run() { settings(); } }, "Settings"),
                tile("⚙️", "Settings", "lock, updates, keys", 0, new Runnable() { public void run() { settings(); } }, "Settings"),
                tile("⬆️", "App update", "check for new version", 2, new Runnable() { public void run() { appUpdate(); } }, "App update"),
                tile("ℹ️", "About", "honest limits", 4, new Runnable() { public void run() { about(); } }, "About"),
                tile("🛡", "App integrity", "verify this app", 1, new Runnable() { public void run() { integrity(); } }, "App integrity"));
    }

    void addMenu(String label, final String title, final Runnable r) {
        body.addView(btn(label, CARD, new View.OnClickListener() { public void onClick(View v) { push(title, r); } }));
    }

    // ------------------------------------------------------------------ result rows
    View findingRow(final Finding f, boolean appActions, final List<Finding> checkable) {
        LinearLayout c = card();
        TextView h = tv("[" + levelName(f.level) + "]  " + f.title, 15, levelColor(f.level), true);
        c.addView(h);
        if (!f.detail.isEmpty()) c.addView(tv(f.detail, 12, MUTED, false));
        if (f.size > 0) c.addView(tv(Util.size(f.size), 12, MUTED, false));
        if (checkable != null && f.path != null) {
            CheckBox cb = new CheckBox(this);
            cb.setText("Select for deletion");
            cb.setTextColor(TEXT);
            cb.setChecked(f.checked);
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean on) { f.checked = on; }
            });
            c.addView(cb);
        }
        if (appActions && f.pkg != null) {
            final String pkg = f.pkg;
            if (f.level > Finding.OK) c.addView(btn("I trust this app (ignore)", CARD, new View.OnClickListener() {
                public void onClick(View v) {
                    String t = prefs.getString("trusted", "");
                    prefs.edit().putString("trusted", t + pkg + "\n").apply();
                    toast("Will be ignored in future scans. Undo in Settings.");
                }
            }));
            c.addView(btn("Details & fingerprint", CARD, new View.OnClickListener() {
                public void onClick(View v) { appDetails(pkg); }
            }));
            c.addView(btn("App info", PRIMARY, new View.OnClickListener() {
                public void onClick(View v) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))); }
            }));
            c.addView(btn("Uninstall", RED, new View.OnClickListener() {
                public void onClick(View v) { startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg))); }
            }));
        }
        if (!prefs.getString("vt_key", "").isEmpty() && (f.pkg != null || f.path != null)) {
            c.addView(btn("Check on VirusTotal", CARD, new View.OnClickListener() {
                public void onClick(View v) { vtLookup(f); }
            }));
        }
        return c;
    }

    void vtLookup(final Finding f) {
        toast("Asking VirusTotal…");
        bg.execute(new Runnable() {
            public void run() {
                String r;
                try {
                    File file = null;
                    if (f.path != null) file = new File(f.path);
                    else if (f.pkg != null) file = new File(getPackageManager().getApplicationInfo(f.pkg, 0).sourceDir);
                    final String res = Net.virusTotal(Util.sha256(file), prefs.getString("vt_key", ""));
                    r = res;
                } catch (Exception e) { r = "Lookup failed: " + e.getMessage(); }
                final String msg = r;
                ui.post(new Runnable() { public void run() {
                    new AlertDialog.Builder(MainActivity.this).setTitle(f.title).setMessage(msg).setPositiveButton("OK", null).show();
                } });
            }
        });
    }

    void deleteBar(final List<Finding> items, final Runnable refresh) {
        body.addView(btn("🗑  Delete selected files", RED, new View.OnClickListener() {
            public void onClick(View v) {
                final List<File> sel = new ArrayList<>();
                long total = 0;
                for (Finding f : items) if (f.checked && f.path != null) { sel.add(new File(f.path)); total += f.size; }
                if (sel.isEmpty()) { toast("Nothing selected"); return; }
                confirmDelete(sel, total, refresh);
            }
        }));
    }

    void quarantineBar(final List<Finding> items, final Runnable refresh) {
        body.addView(btn("🔒  Move selected to Quarantine (safer than deleting)", ORANGE, new View.OnClickListener() {
            public void onClick(View v) {
                int n = 0;
                for (Finding f : items) if (f.checked && f.path != null && quarantineFile(new File(f.path))) n++;
                idx = null;
                toast(n + " file(s) moved to Quarantine");
                refresh.run();
            }
        }));
    }

    File qdir() {
        File d = new File(getFilesDir(), "quarantine");
        d.mkdirs();
        return d;
    }

    boolean quarantineFile(File src) {
        try {
            String stored = System.currentTimeMillis() + "_" + src.getName() + ".quar";
            File dst = new File(qdir(), stored);
            try (java.io.FileInputStream in = new java.io.FileInputStream(src); java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
                byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(qdir(), stored + ".path"))) { o.write(src.getAbsolutePath().getBytes("UTF-8")); }
            return src.delete();
        } catch (Exception e) { return false; }
    }

    void confirmDelete(final List<File> sel, long total, final Runnable refresh) {
        new AlertDialog.Builder(this).setTitle("Delete " + sel.size() + " file(s)?")
                .setMessage("This frees about " + Util.size(total) + " and cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        long freed = FileIndex.delete(sel);
                        idx = null;
                        toast("Freed " + Util.size(freed));
                        refresh.run();
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    void summary(String text, int color) {
        LinearLayout c = card();
        c.addView(tv(text, 15, color, true));
        body.addView(c);
    }

    // ------------------------------------------------------------------ app scan
    void appScan() {
        final List<Finding>[] res = new List[1];
        final int[] counts = new int[2];
        work("Checking installed apps…", new Runnable() {
            public void run() { res[0] = Scanner.scanApps(MainActivity.this, counts); }
        }, new Runnable() {
            public void run() {
                saveScan(res[0], null);
                showApps(res[0], counts);
            }
        });
    }

    void showApps(List<Finding> list, int[] counts) {
        summary(counts[0] + " apps checked, " + counts[1] + " flagged", counts[1] == 0 ? GREEN : ORANGE);
        body.addView(tv("This is a behaviour check, not a virus-signature scan. A flag means 'worth a look', not 'proven malware'.", 12, MUTED, false));
        if (list.isEmpty()) summary("✓ No risky apps found", GREEN);
        for (Finding f : list) body.addView(findingRow(f, true, null));
    }

    // ------------------------------------------------------------------ file scan
    void fileScan() {
        withIndex("Scanning storage…", true, new IndexUser() {
            public void use(final FileIndex ix) {
                final List<Finding> res = new ArrayList<>();
                final int[] nb = new int[1];
                work("Inspecting APK files…", new Runnable() {
                    public void run() { nb[0] = inspectFiles(ix, res); }
                }, new Runnable() { public void run() { showFiles(ix, res, nb[0]); } });
            }
        });
    }

    int inspectFiles(FileIndex ix, List<Finding> out) {
        Set<String> bad = Scanner.blocklist(this);
        for (File f : ix.tiny) {
            if (Scanner.isEicar(f)) {
                Finding x = new Finding(f.getName(), "EICAR antivirus TEST file (harmless, used to test scanners)\n" + f.getAbsolutePath(), Finding.HIGH);
                x.path = f.getAbsolutePath(); x.size = f.length(); x.checked = true;
                out.add(x);
            }
        }
        for (File apk : ix.apks) {
            Finding f = Scanner.checkApk(this, apk, bad);
            if (f != null) out.add(f);
        }
        Collections.sort(out, new Comparator<Finding>() { public int compare(Finding a, Finding b) { return b.level - a.level; } });
        return bad.size();
    }

    void showFiles(final FileIndex ix, final List<Finding> res, int blocklistSize) {
        saveScan(null, res);
        summary(ix.files + " files seen, " + ix.apks.size() + " APK file(s), " + res.size() + " flagged", res.isEmpty() ? GREEN : ORANGE);
        body.addView(tv("Hash blocklist: " + blocklistSize + " entries. Put SHA-256 hashes (one per line) in Download/cleanguard-hashes.txt to match known-bad files. Tip: you can test the scanner with the harmless EICAR test file.", 12, MUTED, false));
        if (res.isEmpty()) summary("✓ Nothing suspicious in your files", GREEN);
        for (Finding f : res) body.addView(findingRow(f, false, res));
        if (!res.isEmpty()) { quarantineBar(res, new Runnable() { public void run() { fileScan(); } }); deleteBar(res, new Runnable() { public void run() { fileScan(); } }); }
    }

    // ------------------------------------------------------------------ junk
    void junk() {
        withIndex("Looking for junk…", false, new IndexUser() {
            public void use(final FileIndex ix) { showJunk(ix); }
        });
    }

    void showJunk(final FileIndex ix) {
        final File[] own = {getCacheDir(), getExternalCacheDir()};
        long ownBytes = 0;
        for (File d : own) if (d != null) ownBytes += dirSize(d);
        final List<File> apkLeft = new ArrayList<>(ix.apks);
        long apkBytes = 0;
        for (File f : apkLeft) apkBytes += f.length();
        final boolean[] on = {true, true, true, false, true};
        final long[] sz = {ix.junkBytes, 0, 0, apkBytes, ownBytes};
        final String[] label = {"Junk & temp files (" + ix.junk.size() + ")", "Empty files (" + ix.emptyFiles.size() + ")",
                "Empty folders (" + ix.emptyDirs.size() + ")", "Installer APK files (" + apkLeft.size() + ") — not selected by default", "CleanGuard cache"};
        long all = 0;
        for (int i = 0; i < 5; i++) { if (on[i]) all += sz[i]; }
        final TextView total = tv("", 16, GREEN, true);
        LinearLayout c = card();
        c.addView(total);
        body.addView(c);
        final long[] sel = {all};
        for (int i = 0; i < 5; i++) {
            final int k = i;
            CheckBox cb = new CheckBox(this);
            cb.setText(label[i] + "  •  " + Util.size(sz[i]));
            cb.setTextColor(TEXT);
            cb.setChecked(on[i]);
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean v) {
                    on[k] = v;
                    long s = 0;
                    for (int j = 0; j < 5; j++) if (on[j]) s += sz[j];
                    sel[0] = s;
                    total.setText("Can free: " + Util.size(s));
                }
            });
            LinearLayout row = card();
            row.addView(cb);
            body.addView(row);
        }
        total.setText("Can free: " + Util.size(all));
        body.addView(btn("🧹  Clean selected", GREEN, new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Clean junk?")
                        .setMessage("About " + Util.size(sel[0]) + " will be deleted. This cannot be undone.")
                        .setPositiveButton("Clean", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                long freed = 0;
                                if (on[0]) freed += FileIndex.delete(ix.junk);
                                if (on[1]) freed += FileIndex.delete(ix.emptyFiles);
                                if (on[2]) {
                                    List<File> dirs = new ArrayList<>(ix.emptyDirs);
                                    Collections.sort(dirs, new Comparator<File>() { public int compare(File a, File b) { return b.getPath().length() - a.getPath().length(); } });
                                    for (File f : dirs) f.delete();
                                }
                                if (on[3]) freed += FileIndex.delete(apkLeft);
                                if (on[4]) for (File dd : own) if (dd != null) freed += wipe(dd);
                                idx = null;
                                toast("Freed " + Util.size(freed));
                                junk();
                            }
                        }).setNegativeButton("Cancel", null).show();
            }
        }));
        body.addView(btn("Clear other apps' cache (system screen)", PRIMARY, new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent("android.os.storage.action.CLEAR_APP_CACHE")); }
                catch (Exception e) {
                    try { startActivity(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); }
                    catch (Exception e2) { toast("Open Settings > Storage > Cached data"); }
                }
            }
        }));
        body.addView(btn("Rescan", CARD, new View.OnClickListener() {
            public void onClick(View v) { idx = null; junk(); }
        }));
    }

    long dirSize(File d) {
        long s = 0;
        File[] l = d.listFiles();
        if (l == null) return 0;
        for (File f : l) s += f.isDirectory() ? dirSize(f) : f.length();
        return s;
    }

    long wipe(File d) {
        long s = 0;
        File[] l = d.listFiles();
        if (l == null) return 0;
        for (File f : l) {
            if (f.isDirectory()) s += wipe(f);
            long len = f.length();
            if (f.delete()) s += len;
        }
        return s;
    }

    // ------------------------------------------------------------------ duplicates
    void dups() {
        withIndex("Scanning storage…", false, new IndexUser() {
            public void use(final FileIndex ix) {
                final List<List<File>>[] g = new List[1];
                work("Comparing files (this can take a while)…", new Runnable() {
                    public void run() { building = ix; g[0] = ix.duplicates(); building = null; }
                }, new Runnable() { public void run() { showDups(g[0]); } });
            }
        });
    }

    void showDups(List<List<File>> groups) {
        final List<Finding> all = new ArrayList<>();
        long waste = 0;
        for (List<File> g : groups) {
            Finding keep = new Finding("Keep (oldest): " + g.get(0).getName(), g.get(0).getAbsolutePath(), Finding.OK);
            keep.size = g.get(0).length();
            body.addView(findingRow(keep, false, null));
            for (int i = 1; i < g.size(); i++) {
                Finding f = new Finding("Duplicate: " + g.get(i).getName(), g.get(i).getAbsolutePath(), Finding.LOW);
                f.path = g.get(i).getAbsolutePath(); f.size = g.get(i).length(); f.checked = true;
                waste += f.size;
                all.add(f);
                body.addView(findingRow(f, false, all));
            }
        }
        LinearLayout top = card();
        top.addView(tv(groups.isEmpty() ? "✓ No duplicate files found" : groups.size() + " group(s), " + Util.size(waste) + " wasted", 15, groups.isEmpty() ? GREEN : ORANGE, true));
        body.addView(top, 0);
        if (!all.isEmpty()) deleteBar(all, new Runnable() { public void run() { dups(); } });
    }

    // ------------------------------------------------------------------ big files
    void bigFiles() {
        withIndex("Looking for large files…", false, new IndexUser() {
            public void use(FileIndex ix) {
                List<File> l = new ArrayList<>(ix.big);
                Collections.sort(l, new Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.length(), a.length()); } });
                final List<Finding> items = new ArrayList<>();
                for (int i = 0; i < Math.min(l.size(), 100); i++) {
                    Finding f = new Finding(l.get(i).getName(), l.get(i).getAbsolutePath(), Finding.LOW);
                    f.path = l.get(i).getAbsolutePath(); f.size = l.get(i).length();
                    items.add(f);
                }
                summary(items.isEmpty() ? "No files over 50 MB" : items.size() + " largest files (over 50 MB)", items.isEmpty() ? GREEN : ORANGE);
                for (Finding f : items) body.addView(findingRow(f, false, items));
                if (!items.isEmpty()) deleteBar(items, new Runnable() { public void run() { bigFiles(); } });
            }
        });
    }

    // ------------------------------------------------------------------ app manager
    void appManager() {
        final List<Finding> list = new ArrayList<>();
        work("Loading apps…", new Runnable() {
            public void run() {
                PackageManager pm = getPackageManager();
                for (PackageInfo pi : pm.getInstalledPackages(0)) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null || (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) continue;
                    if (pi.packageName.equals(getPackageName())) continue;
                    String ins = Scanner.installer(pm, pi.packageName);
                    Finding f = new Finding(String.valueOf(pm.getApplicationLabel(ai)),
                            pi.packageName + "\nInstalled " + new Date(pi.firstInstallTime) + "\nSource: " + (ins == null ? "unknown / sideloaded" : ins), Finding.OK);
                    f.pkg = pi.packageName;
                    f.size = ai.sourceDir == null ? 0 : new File(ai.sourceDir).length();
                    list.add(f);
                }
                Collections.sort(list, new Comparator<Finding>() { public int compare(Finding a, Finding b) { return Long.compare(b.size, a.size); } });
            }
        }, new Runnable() {
            public void run() {
                summary(list.size() + " user apps (largest first)", TEXT);
                for (Finding f : list) body.addView(findingRow(f, true, null));
            }
        });
    }

    // ------------------------------------------------------------------ device check
    void device() {
        List<Finding> l = Scanner.deviceCheck(this);
        int bad = 0;
        for (Finding f : l) if (f.level >= Finding.MED) bad++;
        summary(bad == 0 ? "✓ Device settings look good" : bad + " setting(s) need attention", bad == 0 ? GREEN : ORANGE);
        for (Finding f : l) body.addView(findingRow(f, false, null));
        body.addView(btn("Open security settings", PRIMARY, new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
        }));
    }

    // ------------------------------------------------------------------ storage
    void storage() {
        addBar("Internal storage", Environment.getDataDirectory());
        addBar("Shared storage", Environment.getExternalStorageDirectory());
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            LinearLayout rc = card();
            rc.addView(tv("Memory (RAM)", 15, TEXT, true));
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(1000);
            pb.setProgress((int) ((mi.totalMem - mi.availMem) * 1000 / Math.max(mi.totalMem, 1)));
            rc.addView(pb);
            rc.addView(tv(Util.size(mi.totalMem - mi.availMem) + " used of " + Util.size(mi.totalMem) + " • " + Util.size(mi.availMem) + " free", 12, MUTED, false));
            body.addView(rc);
        } catch (Exception ignored) { }
        try {
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0), health = b.getIntExtra(BatteryManager.EXTRA_HEALTH, 0);
            int plug = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            String hs = health == BatteryManager.BATTERY_HEALTH_GOOD ? "Good" : health == BatteryManager.BATTERY_HEALTH_OVERHEAT ? "OVERHEATING" : health == BatteryManager.BATTERY_HEALTH_DEAD ? "Dead" : health == BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE ? "Over voltage" : "Unknown";
            LinearLayout bc = card();
            bc.addView(tv("Battery & phone health", 15, TEXT, true));
            bc.addView(tv(lvl * 100 / Math.max(scale, 1) + "%  •  " + (plug != 0 ? "charging" : "on battery") + "  •  " + (temp / 10.0) + " °C  •  health: " + hs
                    + "\nUptime: " + (android.os.SystemClock.elapsedRealtime() / 3600000L) + " h  •  Android " + Build.VERSION.RELEASE + "  •  " + Build.MANUFACTURER + " " + Build.MODEL, 12, MUTED, false));
            body.addView(bc);
        } catch (Exception ignored) { }
        body.addView(btn("Open system storage settings", PRIMARY, new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); }
        }));
    }

    void addBar(String name, File path) {
        try {
            StatFs s = new StatFs(path.getPath());
            long total = s.getTotalBytes(), free = s.getAvailableBytes();
            LinearLayout c = card();
            c.addView(tv(name, 15, TEXT, true));
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(1000);
            pb.setProgress((int) ((total - free) * 1000 / Math.max(total, 1)));
            c.addView(pb);
            c.addView(tv(Util.size(total - free) + " used of " + Util.size(total) + " • " + Util.size(free) + " free", 12, MUTED, false));
            body.addView(c);
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ full scan
    void fullScan() {
        final List<Finding>[] apps = new List[1];
        final List<Finding> files = new ArrayList<>();
        final int[] counts = new int[2];
        if (!storageOk()) { needStorage(new Runnable() { public void run() { render("Full scan", new Runnable() { public void run() { fullScan(); } }); } }); return; }
        work("Scanning apps, files and device… (about a minute)", new Runnable() {
            public void run() {
                apps[0] = Scanner.scanApps(MainActivity.this, counts);
                building = FileIndex.build();
                idx = building; building = null;
                inspectFiles(idx, files);
            }
        }, new Runnable() {
            public void run() {
                saveScan(apps[0], files);
                List<Finding> dev = Scanner.deviceCheck(MainActivity.this);
                int bad = 0;
                for (Finding f : dev) if (f.level >= Finding.MED) bad++;
                int[] l = last();
                summary("Scan finished: " + l[0] + " high, " + l[1] + " medium, " + l[2] + " low", l[0] > 0 ? RED : l[1] > 0 ? ORANGE : GREEN);
                LinearLayout c = card();
                c.addView(tv("Apps checked: " + counts[0] + ", flagged: " + counts[1] + "\nFiles seen: " + idx.files + ", APK files: " + idx.apks.size() + ", flagged: " + files.size()
                        + "\nDevice settings needing attention: " + bad + "\nJunk you can clean: " + Util.size(idx.junkBytes), 14, TEXT, false));
                body.addView(c);
                addMenu("See risky apps", "Apps", new Runnable() { public void run() { appScan(); } });
                addMenu("See file results", "File scan", new Runnable() { public void run() { fileScan(); } });
                addMenu("Clean junk", "Junk cleaner", new Runnable() { public void run() { junk(); } });
                body.addView(btn("Save report to Downloads", PRIMARY, new View.OnClickListener() {
                    public void onClick(View v) { saveReport(); }
                }));
                body.addView(btn("Share report", PRIMARY, new View.OnClickListener() {
                    public void onClick(View v) {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_TEXT, "CleanGuard report " + new Date() + "\n" + prefs.getInt("high", 0) + " high, " + prefs.getInt("med", 0) + " medium, " + prefs.getInt("low", 0) + " low findings");
                        startActivity(Intent.createChooser(i, "Share report"));
                    }
                }));
            }
        });
    }

    void saveScan(List<Finding> a, List<Finding> f) {
        if (a != null) lastApps = a;
        if (f != null) lastFiles = f;
        int h = prefs.getInt("high_a", 0), m = prefs.getInt("med_a", 0), lo = prefs.getInt("low_a", 0);
        int h2 = prefs.getInt("high_f", 0), m2 = prefs.getInt("med_f", 0), lo2 = prefs.getInt("low_f", 0);
        SharedPreferences.Editor e = prefs.edit();
        if (a != null) { h = m = lo = 0; for (Finding x : a) { if (x.level >= 3) h++; else if (x.level == 2) m++; else lo++; } e.putInt("high_a", h).putInt("med_a", m).putInt("low_a", lo); }
        if (f != null) { h2 = m2 = lo2 = 0; for (Finding x : f) { if (x.level >= 3) h2++; else if (x.level == 2) m2++; else lo2++; } e.putInt("high_f", h2).putInt("med_f", m2).putInt("low_f", lo2); }
        String old = prefs.getString("history", "");
        String line = System.currentTimeMillis() + "|" + (a != null ? "Apps" : "Files") + "|" + (a != null ? h + "|" + m + "|" + lo : h2 + "|" + m2 + "|" + lo2);
        String[] parts = old.isEmpty() ? new String[0] : old.split("\\n");
        StringBuilder hist = new StringBuilder(line);
        for (int i = 0; i < Math.min(parts.length, 29); i++) hist.append("\n").append(parts[i]);
        e.putString("history", hist.toString());
        e.putInt("high", h + h2).putInt("med", m + m2).putInt("low", lo + lo2).putLong("time", System.currentTimeMillis()).apply();
    }


    // ------------------------------------------------------------------ link checker
    void linkCheck(String prefill) {
        LinearLayout c = card();
        c.addView(tv("Paste a link (SMS, WhatsApp, e-mail) to check it for phishing signs.", 13, MUTED, false));
        final EditText in = new EditText(this);
        in.setHint("https://…");
        in.setTextColor(TEXT);
        in.setHintTextColor(MUTED);
        in.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        c.addView(in);
        final LinearLayout res = new LinearLayout(this);
        res.setOrientation(LinearLayout.VERTICAL);
        final View.OnClickListener doCheck = new View.OnClickListener() {
            public void onClick(View v) {
                res.removeAllViews();
                String t = in.getText().toString().trim();
                if (t.isEmpty()) { toast("Paste a link first"); return; }
                int[] lvl = new int[1];
                List<String> why = LinkCheck.check(t, lvl);
                res.addView(tv(levelName(lvl[0]), 18, levelColor(lvl[0]), true));
                res.addView(tv(why.isEmpty() ? "No phishing signs found. This is a quick local check, so stay careful with links that ask for passwords, OTP or money." : "• " + Scanner.join(why).replace(" • ", "\n• "), 13, MUTED, false));
            }
        };
        c.addView(btn("Check link", PRIMARY, doCheck));
        c.addView(res);
        if (prefill != null) { in.setText(prefill); doCheck.onClick(null); }
        body.addView(c);
    }

    // ------------------------------------------------------------------ permission manager
    void permissions() {
        final Map<String, List<Finding>> map = new LinkedHashMap<>();
        final String[][] groups = {{"Camera", "CAMERA"}, {"Microphone", "RECORD_AUDIO"}, {"Location", "ACCESS_FINE_LOCATION"},
                {"Contacts", "READ_CONTACTS"}, {"SMS", "READ_SMS"}, {"Call log", "READ_CALL_LOG"}, {"Phone", "READ_PHONE_STATE"},
                {"Draw over apps", "SYSTEM_ALERT_WINDOW"}};
        work("Reading permissions…", new Runnable() {
            public void run() {
                PackageManager pm = getPackageManager();
                for (String[] g : groups) map.put(g[0], new ArrayList<Finding>());
                for (PackageInfo pi : pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null || pi.requestedPermissions == null || pi.packageName.equals(getPackageName())) continue;
                    if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) continue;
                    for (String[] g : groups) {
                        for (int i = 0; i < pi.requestedPermissions.length; i++) {
                            if (!pi.requestedPermissions[i].equals("android.permission." + g[1])) continue;
                            boolean granted = pi.requestedPermissionsFlags != null && (pi.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                            if (!granted) continue;
                            Finding f = new Finding(String.valueOf(pm.getApplicationLabel(ai)), pi.packageName, Finding.OK);
                            f.pkg = pi.packageName;
                            map.get(g[0]).add(f);
                        }
                    }
                }
            }
        }, new Runnable() {
            public void run() {
                body.addView(tv("Apps that currently have each permission granted. Tap a group to see them.", 12, MUTED, false));
                for (final Map.Entry<String, List<Finding>> e : map.entrySet()) {
                    final LinearLayout c = card();
                    c.addView(tv(e.getKey() + "  •  " + e.getValue().size() + " app(s)", 15, TEXT, true));
                    final LinearLayout list = new LinearLayout(MainActivity.this);
                    list.setOrientation(LinearLayout.VERTICAL);
                    list.setVisibility(View.GONE);
                    for (final Finding f : e.getValue()) {
                        TextView t = tv("› " + f.title, 14, PRIMARY, false);
                        t.setPadding(0, dp(8), 0, dp(4));
                        t.setOnClickListener(new View.OnClickListener() {
                            public void onClick(View v) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + f.pkg))); }
                        });
                        list.addView(t);
                    }
                    c.addView(list);
                    c.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) { list.setVisibility(list.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); }
                    });
                    body.addView(c);
                }
            }
        });
    }

    // ------------------------------------------------------------------ unused apps
    boolean usageOk() {
        try {
            AppOpsManager ao = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), getPackageName()) == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    void unused() {
        if (!usageOk()) {
            LinearLayout c = card();
            c.addView(tv("To see when apps were last used, allow 'Usage access' for CleanGuard. It only reads app names and last-used dates on the phone.", 13, MUTED, false));
            c.addView(btn("Open usage access settings", PRIMARY, new View.OnClickListener() {
                public void onClick(View v) { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
            }));
            body.addView(c);
            return;
        }
        final List<Finding> list = new ArrayList<>();
        work("Checking app usage…", new Runnable() {
            public void run() {
                PackageManager pm = getPackageManager();
                UsageStatsManager um = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
                long now = System.currentTimeMillis();
                Map<String, Long> lastUsed = new LinkedHashMap<>();
                for (UsageStats u : um.queryUsageStats(UsageStatsManager.INTERVAL_YEARLY, now - 365L * 86400000L, now)) {
                    Long old = lastUsed.get(u.getPackageName());
                    if (old == null || u.getLastTimeUsed() > old) lastUsed.put(u.getPackageName(), u.getLastTimeUsed());
                }
                for (PackageInfo pi : pm.getInstalledPackages(0)) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null || (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 || pi.packageName.equals(getPackageName())) continue;
                    Long lu = lastUsed.get(pi.packageName);
                    long ref = lu == null || lu == 0 ? pi.firstInstallTime : lu;
                    long days = (now - ref) / 86400000L;
                    if (days >= 30) {
                        Finding f = new Finding(String.valueOf(pm.getApplicationLabel(ai)), "Not used for " + days + " days" + (lu == null || lu == 0 ? " (never opened)" : ""), days > 90 ? Finding.MED : Finding.LOW);
                        f.pkg = pi.packageName;
                        f.size = ai.sourceDir == null ? 0 : new File(ai.sourceDir).length();
                        list.add(f);
                    }
                }
                Collections.sort(list, new Comparator<Finding>() { public int compare(Finding a, Finding b) { return Long.compare(b.size, a.size); } });
            }
        }, new Runnable() {
            public void run() {
                summary(list.isEmpty() ? "✓ No apps unused for 30+ days" : list.size() + " apps not used for 30+ days", list.isEmpty() ? GREEN : ORANGE);
                for (Finding f : list) body.addView(findingRow(f, true, null));
            }
        });
    }

    // ------------------------------------------------------------------ threat definitions & updates
    void defsScreen() {
        LinearLayout c = card();
        long t = Defs.lastUpdate(this);
        int n = Defs.load(this).size();
        c.addView(tv(n + " known-bad hashes loaded", 18, n > 0 ? GREEN : ORANGE, true));
        c.addView(tv("Last update: " + (t == 0 ? "never" : new Date(t).toString()) + "\nAuto-update: " + (prefs.getBoolean("auto", true) ? "ON (about once a day on Wi-Fi, and on app start)" : "OFF"), 12, MUTED, false));
        body.addView(c);
        body.addView(tv("Sources (the app downloads these itself, so you never have to reinstall it for new data):", 12, MUTED, false));
        for (String[] s : Defs.sources(this)) {
            LinearLayout sc = card();
            sc.addView(tv(s[0], 13, TEXT, true));
            sc.addView(tv(s[1], 11, MUTED, false));
            body.addView(sc);
        }
        body.addView(btn("Update definitions now", PRIMARY, new View.OnClickListener() {
            public void onClick(View v) {
                final String[] rep = new String[1];
                work("Downloading definitions…", new Runnable() { public void run() { rep[0] = Defs.update(MainActivity.this); } },
                        new Runnable() { public void run() { defsScreen(); summary(rep[0], TEXT); } });
            }
        }));
    }

    void settings() {
        LinearLayout th = card();
        th.addView(tv("Appearance", 15, TEXT, true));
        th.addView(tv("Current theme: " + prefs.getString("theme", "Dark"), 12, MUTED, false));
        for (final String t : THEMES) {
            th.addView(btn(t + (t.equals(prefs.getString("theme", "Dark")) ? "  ✓" : ""), t.equals(prefs.getString("theme", "Dark")) ? PRIMARY : CARD, new View.OnClickListener() {
                public void onClick(View v) { prefs.edit().putString("theme", t).apply(); recreate(); }
            }));
        }
        body.addView(th);

        LinearLayout pc = card();
        pc.addView(tv("Protect CleanGuard", 15, TEXT, true));
        pc.addView(tv(pinSet() ? "PIN lock is ON" : "PIN lock is OFF. A PIN stops others opening your scan results and quarantine.", 12, MUTED, false));
        pc.addView(btn(pinSet() ? "Change PIN" : "Set PIN", PRIMARY, new View.OnClickListener() { public void onClick(View v) { setPinDialog(); } }));
        if (pinSet()) pc.addView(btn("Remove PIN", CARD, new View.OnClickListener() {
            public void onClick(View v) { prefs.edit().remove("pin_hash").remove("pin_salt").apply(); render("Settings", new Runnable() { public void run() { settings(); } }); }
        }));
        CheckBox sec = new CheckBox(this);
        sec.setText("Hide in recent apps and block screenshots");
        sec.setTextColor(TEXT);
        sec.setChecked(prefs.getBoolean("secure", false));
        sec.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { prefs.edit().putBoolean("secure", on).apply(); recreate(); }
        });
        pc.addView(sec);
        body.addView(pc);

        LinearLayout c = card();
        c.addView(tv("Auto-update threat definitions", 15, TEXT, true));
        CheckBox auto = new CheckBox(this);
        auto.setText("Update automatically (needs internet)");
        auto.setTextColor(TEXT);
        auto.setChecked(prefs.getBoolean("auto", true));
        auto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { prefs.edit().putBoolean("auto", on).apply(); }
        });
        c.addView(auto);
        CheckBox bgs = new CheckBox(this);
        bgs.setText("Weekly background scan + alert if something risky is found");
        bgs.setTextColor(TEXT);
        bgs.setChecked(prefs.getBoolean("bgscan", false));
        bgs.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean("bgscan", on).apply();
                ScanJob.set(MainActivity.this, on);
                if (on && Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9);
            }
        });
        c.addView(bgs);
        body.addView(c);

        String tr = prefs.getString("trusted", "").trim();
        if (!tr.isEmpty()) {
            LinearLayout tc = card();
            tc.addView(tv("Trusted apps (ignored by scans)", 15, TEXT, true));
            tc.addView(tv(tr, 12, MUTED, false));
            tc.addView(btn("Clear trusted list", CARD, new View.OnClickListener() {
                public void onClick(View v) { prefs.edit().remove("trusted").apply(); render("Settings", new Runnable() { public void run() { settings(); } }); }
            }));
            body.addView(tc);
        }

        LinearLayout f = card();
        f.addView(tv("Your own hash lists (https links, one per line)", 15, TEXT, true));
        f.addView(tv("Any GitHub raw link or text/CSV file that contains SHA-256 hashes works.", 12, MUTED, false));
        final EditText feeds = new EditText(this);
        feeds.setText(prefs.getString("custom_feeds", ""));
        feeds.setTextColor(TEXT);
        feeds.setHint("https://raw.githubusercontent.com/…");
        feeds.setHintTextColor(MUTED);
        feeds.setMinLines(3);
        feeds.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_VARIATION_URI);
        f.addView(feeds);
        body.addView(f);

        LinearLayout v = card();
        v.addView(tv("VirusTotal (optional)", 15, TEXT, true));
        v.addView(tv("Add your own free API key from virustotal.com to look up apps and files by hash. Only the hash is sent, never the file.", 12, MUTED, false));
        final EditText key = new EditText(this);
        key.setText(prefs.getString("vt_key", ""));
        key.setTextColor(TEXT);
        key.setHint("API key");
        key.setHintTextColor(MUTED);
        key.setSingleLine(true);
        v.addView(key);
        body.addView(v);

        body.addView(btn("Save settings", GREEN, new View.OnClickListener() {
            public void onClick(View x) {
                prefs.edit().putString("custom_feeds", feeds.getText().toString()).putString("vt_key", key.getText().toString().trim()).apply();
                toast("Saved");
            }
        }));
    }

    void appUpdate() {
        final String[] res = new String[3];
        work("Checking for a newer version…", new Runnable() {
            public void run() {
                try {
                    String t = Net.text(Defs.LATEST_JSON, 1 << 16);
                    if (t == null) { res[0] = "none"; return; }
                    JSONObject j = new JSONObject(t);
                    res[0] = String.valueOf(j.getInt("versionCode"));
                    res[1] = j.optString("versionName");
                    res[2] = j.getString("apk");
                } catch (Exception e) { res[0] = "error"; res[1] = e.getMessage(); }
            }
        }, new Runnable() {
            public void run() {
                int mine = 0;
                String mineName = "";
                try { PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0); mine = pi.versionCode; mineName = pi.versionName; } catch (Exception ignored) { }
                if ("error".equals(res[0])) { summary("Could not check: " + res[1], RED); return; }
                if ("none".equals(res[0])) { summary("No update information published yet", MUTED); return; }
                int latest = Integer.parseInt(res[0]);
                if (latest > mine) {
                    summary("Update available: " + res[1] + " (you have " + mineName + ")", ORANGE);
                    final String url = res[2];
                    body.addView(btn("Download update", PRIMARY, new View.OnClickListener() {
                        public void onClick(View v) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                    }));
                } else summary("✓ You have the latest version (" + mineName + ")", GREEN);
                body.addView(tv("Threat definitions update by themselves; this only matters for new app features.", 12, MUTED, false));
            }
        });
    }

    // ------------------------------------------------------------------ v1.2 screens
    void history() {
        String h = prefs.getString("history", "");
        if (h.isEmpty()) { summary("No scans yet", MUTED); return; }
        for (String line : h.split("\n")) {
            String[] p = line.split("\\|");
            if (p.length < 5) continue;
            LinearLayout c = card();
            int hi = Integer.parseInt(p[2]), me = Integer.parseInt(p[3]);
            c.addView(tv(p[1] + " scan  •  " + new Date(Long.parseLong(p[0])), 13, MUTED, false));
            c.addView(tv(hi + " high, " + me + " medium, " + p[4] + " low", 15, hi > 0 ? RED : me > 0 ? ORANGE : GREEN, true));
            body.addView(c);
        }
        body.addView(btn("Clear history", CARD, new View.OnClickListener() {
            public void onClick(View v) { prefs.edit().remove("history").apply(); render("History", new Runnable() { public void run() { history(); } }); }
        }));
    }

    void quarantine() {
        File[] fs = qdir().listFiles();
        List<File> items = new ArrayList<>();
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".quar")) items.add(f);
        summary(items.isEmpty() ? "Quarantine is empty" : items.size() + " file(s) in Quarantine", items.isEmpty() ? GREEN : ORANGE);
        body.addView(tv("Quarantined files are stored inside CleanGuard where they cannot run. Restore puts them back; Delete removes them for good.", 12, MUTED, false));
        for (final File f : items) {
            LinearLayout c = card();
            String n = f.getName().replaceFirst("^\\d+_", "").replaceFirst("\\.quar$", "");
            c.addView(tv(n, 15, TEXT, true));
            c.addView(tv(Util.size(f.length()), 12, MUTED, false));
            c.addView(btn("Restore", PRIMARY, new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        File pf = new File(f.getPath() + ".path");
                        String orig = "";
                        if (pf.exists()) { try (java.io.FileInputStream in = new java.io.FileInputStream(pf)) { byte[] b = new byte[(int) pf.length()]; in.read(b); orig = new String(b, "UTF-8"); } }
                        File dst = new File(orig);
                        if (orig.isEmpty() || dst.getParentFile() == null || !dst.getParentFile().isDirectory())
                            dst = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), f.getName().replaceFirst("^\\d+_", "").replaceFirst("\\.quar$", ""));
                        try (java.io.FileInputStream in = new java.io.FileInputStream(f); java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
                            byte[] b = new byte[65536]; int k;
                            while ((k = in.read(b)) > 0) out.write(b, 0, k);
                        }
                        f.delete(); pf.delete();
                        toast("Restored to " + dst.getAbsolutePath());
                    } catch (Exception e) { toast("Restore failed: " + e.getMessage()); }
                    render("Quarantine", new Runnable() { public void run() { quarantine(); } });
                }
            }));
            c.addView(btn("Delete permanently", RED, new View.OnClickListener() {
                public void onClick(View v) {
                    f.delete(); new File(f.getPath() + ".path").delete();
                    render("Quarantine", new Runnable() { public void run() { quarantine(); } });
                }
            }));
            body.addView(c);
        }
    }

    void oldDownloads() {
        withIndex("Looking for old downloads…", false, new IndexUser() {
            public void use(FileIndex ix) {
                List<File> l = new ArrayList<>(ix.oldDl);
                Collections.sort(l, new Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.length(), a.length()); } });
                final List<Finding> items = new ArrayList<>();
                long total = 0;
                for (int i = 0; i < Math.min(l.size(), 200); i++) {
                    File f = l.get(i);
                    long days = (System.currentTimeMillis() - f.lastModified()) / 86400000L;
                    Finding x = new Finding(f.getName(), "Downloaded " + days + " days ago\n" + f.getAbsolutePath(), Finding.LOW);
                    x.path = f.getAbsolutePath(); x.size = f.length();
                    items.add(x);
                    total += x.size;
                }
                summary(items.isEmpty() ? "✓ No downloads older than 90 days" : items.size() + " old download(s), " + Util.size(total), items.isEmpty() ? GREEN : ORANGE);
                for (Finding x : items) body.addView(findingRow(x, false, items));
                if (!items.isEmpty()) deleteBar(items, new Runnable() { public void run() { oldDownloads(); } });
            }
        });
    }

    void appDetails(final String pkg) {
        final String[] out = new String[1];
        bg.execute(new Runnable() {
            public void run() {
                StringBuilder sb = new StringBuilder();
                try {
                    PackageManager pm = getPackageManager();
                    PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS | (Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : 0));
                    sb.append("Package: ").append(pkg).append("\nVersion: ").append(pi.versionName).append(" (").append(pi.versionCode).append(")");
                    sb.append("\nTarget SDK: ").append(pi.applicationInfo.targetSdkVersion);
                    sb.append("\nPermissions requested: ").append(pi.requestedPermissions == null ? 0 : pi.requestedPermissions.length);
                    sb.append("\nInstaller: ").append(Scanner.installer(pm, pkg));
                    sb.append("\nInstalled: ").append(new Date(pi.firstInstallTime)).append("\nUpdated: ").append(new Date(pi.lastUpdateTime));
                    byte[] sg = Scanner.signer(pi);
                    if (sg != null) sb.append("\nSigner SHA-256:\n").append(Util.sha256(sg));
                    sb.append("\nAPK SHA-256:\n").append(Util.sha256(new File(pi.applicationInfo.sourceDir)));
                } catch (Exception e) { sb.append("Could not read: ").append(e.getMessage()); }
                out[0] = sb.toString();
                ui.post(new Runnable() { public void run() {
                    new AlertDialog.Builder(MainActivity.this).setTitle("App details").setMessage(out[0]).setPositiveButton("OK", null).show();
                } });
            }
        });
    }

    // ------------------------------------------------------------------ v1.3 screens
    String buildReport() {
        StringBuilder sb = new StringBuilder("CleanGuard report\n" + new Date() + "\n" + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + "\n\n");
        sb.append("== Apps ==\n");
        if (lastApps == null || lastApps.isEmpty()) sb.append("No risky apps found (or not scanned).\n");
        else for (Finding f : lastApps) sb.append("[").append(levelName(f.level)).append("] ").append(f.title).append(" (").append(f.pkg).append(")\n   ").append(f.detail).append("\n");
        sb.append("\n== Files ==\n");
        if (lastFiles == null || lastFiles.isEmpty()) sb.append("Nothing suspicious (or not scanned).\n");
        else for (Finding f : lastFiles) sb.append("[").append(levelName(f.level)).append("] ").append(f.title).append("\n   ").append(f.detail.replace("\n", "\n   ")).append("\n");
        sb.append("\n== Device ==\n");
        for (Finding f : Scanner.deviceCheck(this)) sb.append("[").append(levelName(f.level)).append("] ").append(f.title).append(": ").append(f.detail).append("\n");
        return sb.toString();
    }

    void saveReport() {
        try {
            File out = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "CleanGuard-report-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(new Date()) + ".txt");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(out)) { o.write(buildReport().getBytes("UTF-8")); }
            toast("Saved: " + out.getAbsolutePath());
        } catch (Exception e) { toast("Could not save: " + e.getMessage()); }
    }

    void pickFile() {
        LinearLayout c = card();
        c.addView(tv("Pick any file (APK, document, download). CleanGuard computes its SHA-256 on the phone and checks it against your threat lists and the EICAR test string.", 13, MUTED, false));
        c.addView(btn("Choose file", PRIMARY, new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("*/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(i, "Choose a file"), 55);
            }
        }));
        body.addView(c);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 55 || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        toast("Checking file…");
        bg.execute(new Runnable() {
            public void run() {
                String name = "file";
                long size = -1;
                try (Cursor cu = getContentResolver().query(u, null, null, null, null)) {
                    if (cu != null && cu.moveToFirst()) {
                        int ni = cu.getColumnIndex(OpenableColumns.DISPLAY_NAME), si = cu.getColumnIndex(OpenableColumns.SIZE);
                        if (ni >= 0) name = cu.getString(ni);
                        if (si >= 0) size = cu.getLong(si);
                    }
                } catch (Exception ignored) { }
                String msg, sha = "";
                try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                    java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                    byte[] b = new byte[65536];
                    int n;
                    boolean first = true, eicar = false;
                    while ((n = in.read(b)) > 0) {
                        md.update(b, 0, n);
                        if (first) { eicar = new String(b, 0, Math.min(n, 256), "ISO-8859-1").contains(Scanner.EICAR); first = false; }
                    }
                    sha = Util.hex(md.digest());
                    boolean bad = Scanner.blocklist(MainActivity.this).contains(sha);
                    msg = name + (size >= 0 ? " (" + Util.size(size) + ")" : "") + "\n\n" + (bad ? "⚠ HIGH RISK: this hash is on your threat lists." : eicar ? "⚠ EICAR antivirus TEST file (harmless)." : "✓ Not on your threat lists.\n(That is not proof it is safe; a hash list only knows files it has seen.)") + "\n\nSHA-256:\n" + sha;
                } catch (Exception e) { msg = "Could not read the file: " + e.getMessage(); }
                final String fm = msg, fsha = sha;
                ui.post(new Runnable() { public void run() {
                    AlertDialog.Builder d = new AlertDialog.Builder(MainActivity.this).setTitle("File check").setMessage(fm).setPositiveButton("OK", null);
                    if (!fsha.isEmpty() && !prefs.getString("vt_key", "").isEmpty()) d.setNeutralButton("VirusTotal", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface x, int w) {
                            bg.execute(new Runnable() { public void run() {
                                String r;
                                try { r = Net.virusTotal(fsha, prefs.getString("vt_key", "")); } catch (Exception e) { r = "Lookup failed: " + e.getMessage(); }
                                final String rr = r;
                                ui.post(new Runnable() { public void run() { new AlertDialog.Builder(MainActivity.this).setTitle("VirusTotal").setMessage(rr).setPositiveButton("OK", null).show(); } });
                            } });
                        }
                    });
                    d.show();
                } });
            }
        });
    }

    // ------------------------------------------------------------------ v2 screens
    void boost() {
        final long[] mem = new long[3];
        final int[] killed = new int[1];
        work("Freeing memory…", new Runnable() {
            public void run() {
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                mem[0] = mi.availMem;
                mem[2] = mi.totalMem;
                PackageManager pm = getPackageManager();
                for (PackageInfo pi : pm.getInstalledPackages(0)) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null || pi.packageName.equals(getPackageName())) continue;
                    if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) continue;
                    try { am.killBackgroundProcesses(pi.packageName); killed[0]++; } catch (Exception ignored) { }
                }
                wipe(getCacheDir());
                try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
                am.getMemoryInfo(mi);
                mem[1] = mi.availMem;
            }
        }, new Runnable() {
            public void run() {
                long freed = Math.max(0, mem[1] - mem[0]);
                LinearLayout c = card();
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.addView(tv("🚀", 40, TEXT, false));
                c.addView(tv(freed > 0 ? "Freed " + Util.size(freed) : "Memory already optimised", 22, GREEN, true));
                c.addView(tv("Free RAM: " + Util.size(mem[0]) + "  →  " + Util.size(mem[1]) + " of " + Util.size(mem[2]), 13, MUTED, false));
                c.addView(tv("Asked Android to stop background processes of " + killed[0] + " apps.", 12, MUTED, false));
                body.addView(c);
                LinearLayout n = card();
                n.addView(tv("Honest note: Android restarts some apps by itself and manages memory well, so the gain is temporary. Boost helps most before a game or heavy app. Closing apps you no longer use helps longer.", 12, MUTED, false));
                body.addView(n);
                body.addView(btn("Boost again", PRIMARY, new View.OnClickListener() { public void onClick(View v) { render("Boost", new Runnable() { public void run() { boost(); } }); } }));
            }
        });
    }

    void storageMap() {
        withIndex("Mapping your storage…", false, new IndexUser() {
            public void use(FileIndex ix) {
                long total = 0;
                for (long b : ix.catBytes) total += b;
                LinearLayout h = card();
                h.addView(tv(Util.size(total) + " in " + ix.files + " files", 18, TEXT, true));
                h.addView(tv("Files you can reach on shared storage, by type", 12, MUTED, false));
                body.addView(h);
                int[] cols = {0xFF6C5CE7, 0xFFEC4899, 0xFF22D3A6, 0xFF3B82F6, 0xFFFFB020, 0xFF9AA0B8};
                for (int i = 0; i < 6; i++) {
                    LinearLayout c = card();
                    c.addView(tv(FileIndex.CATS[i] + "  •  " + Util.size(ix.catBytes[i]) + "  (" + ix.catCount[i] + " files)", 14, TEXT, true));
                    LinearLayout bar = new LinearLayout(MainActivity.this);
                    bar.setOrientation(LinearLayout.HORIZONTAL);
                    float frac = total == 0 ? 0 : (float) ix.catBytes[i] / total;
                    View fill = new View(MainActivity.this);
                    fill.setBackground(bgOf(cols[i], 6));
                    View rest = new View(MainActivity.this);
                    rest.setBackground(bgOf((MUTED & 0xFFFFFF) | 0x33000000, 6));
                    bar.addView(fill, new LinearLayout.LayoutParams(0, dp(10), Math.max(frac, 0.01f)));
                    bar.addView(rest, new LinearLayout.LayoutParams(0, dp(10), Math.max(1f - frac, 0.01f)));
                    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
                    bp.topMargin = dp(8);
                    c.addView(bar, bp);
                    body.addView(c);
                }
            }
        });
    }

    // ---- chat media cleaner
    File[][] chatDirs() {
        File r = Environment.getExternalStorageDirectory();
        String[] wa = {"WhatsApp Images", "WhatsApp Video", "WhatsApp Audio", "WhatsApp Documents", "WhatsApp Voice Notes", "WhatsApp Animated Gifs", ".Statuses"};
        List<File[]> out = new ArrayList<>();
        for (String pkg : new String[]{"com.whatsapp/WhatsApp", "com.whatsapp.w4b/WhatsApp Business"}) {
            for (String s : wa) {
                File d = new File(r, "Android/media/" + pkg + "/Media/" + s);
                File legacy = new File(r, (pkg.contains("w4b") ? "WhatsApp Business" : "WhatsApp") + "/Media/" + s);
                if (d.isDirectory()) out.add(new File[]{d, new File(pkg.contains("w4b") ? "WhatsApp Business " + s.replace("WhatsApp ", "") : s)});
                if (legacy.isDirectory()) out.add(new File[]{legacy, new File(pkg.contains("w4b") ? "WhatsApp Business " + s.replace("WhatsApp ", "") : s)});
            }
        }
        for (String t : new String[]{"Telegram/Telegram Images", "Telegram/Telegram Video", "Telegram/Telegram Audio", "Telegram/Telegram Documents"}) {
            File d = new File(r, t);
            if (d.isDirectory()) out.add(new File[]{d, new File(t.substring(9))});
            File d2 = new File(r, "Android/media/org.telegram.messenger/" + t.substring(9));
            if (d2.isDirectory()) out.add(new File[]{d2, new File(t.substring(9))});
        }
        return out.toArray(new File[0][]);
    }

    void collect(File d, List<File> out, int cap) {
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (out.size() >= cap) return;
            if (f.isDirectory()) collect(f, out, cap); else out.add(f);
        }
    }

    void chatMedia() {
        needStorage(new Runnable() { public void run() {
            final List<Object[]> rows = new ArrayList<>();
            work("Looking for chat media…", new Runnable() {
                public void run() {
                    for (File[] d : chatDirs()) {
                        List<File> files = new ArrayList<>();
                        collect(d[0], files, 20000);
                        long s = 0;
                        for (File f : files) s += f.length();
                        if (!files.isEmpty()) rows.add(new Object[]{d[1].getName(), files, s});
                    }
                }
            }, new Runnable() {
                public void run() {
                    summary(rows.isEmpty() ? "No WhatsApp / Telegram media found" : rows.size() + " chat media folder(s)", rows.isEmpty() ? GREEN : ORANGE);
                    body.addView(tv("Media you received is also in the chat apps' cloud backups for most people, but deleting here cannot be undone. Review before deleting.", 12, MUTED, false));
                    for (final Object[] r : rows) {
                        final List<File> files = (List<File>) r[1];
                        LinearLayout c = card();
                        c.addView(tv(r[0] + "  •  " + Util.size((Long) r[2]), 15, TEXT, true));
                        c.addView(tv(files.size() + " files", 12, MUTED, false));
                        c.addView(btn("Review & delete", PRIMARY, new View.OnClickListener() {
                            public void onClick(View v) { push((String) r[0], new Runnable() { public void run() { chatReview(files); } }); }
                        }));
                        body.addView(c);
                    }
                }
            });
        } });
    }

    void chatReview(List<File> files) {
        List<File> l = new ArrayList<>(files);
        Collections.sort(l, new Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.length(), a.length()); } });
        final List<Finding> items = new ArrayList<>();
        for (int i = 0; i < Math.min(l.size(), 150); i++) {
            File f = l.get(i);
            Finding x = new Finding(f.getName(), new Date(f.lastModified()).toString(), Finding.LOW);
            x.path = f.getAbsolutePath(); x.size = f.length();
            items.add(x);
        }
        summary("Largest " + items.size() + " files (of " + files.size() + ")", TEXT);
        for (Finding x : items) body.addView(findingRow(x, false, items));
        deleteBar(items, new Runnable() { public void run() { chatMedia0(); } });
    }

    void chatMedia0() { setTab(2); push("Chat media", new Runnable() { public void run() { chatMedia(); } }); }

    // ---- protection of CleanGuard itself
    boolean pinSet() { return !prefs.getString("pin_hash", "").isEmpty(); }

    String pinHash(String salt, String pin) { return Util.sha256((salt + ":" + pin).getBytes()); }

    void setPinDialog() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("4 to 8 digits");
        new AlertDialog.Builder(this).setTitle("Set CleanGuard PIN").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String p = e.getText().toString().trim();
                        if (!p.matches("\\d{4,8}")) { toast("PIN must be 4 to 8 digits"); return; }
                        byte[] salt = new byte[16];
                        new java.security.SecureRandom().nextBytes(salt);
                        String s = Util.hex(salt);
                        prefs.edit().putString("pin_salt", s).putString("pin_hash", pinHash(s, p)).putInt("pin_fail", 0).apply();
                        toast("PIN set. CleanGuard locks when you leave it for 30 s.");
                        render("Settings", new Runnable() { public void run() { settings(); } });
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    void showLock() {
        lockShowing = true;
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("PIN");
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("CleanGuard is locked").setView(e).setCancelable(false)
                .setPositiveButton("Unlock", null).setNegativeButton("Exit", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface x, int w) { lockShowing = false; finish(); }
                }).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                long until = prefs.getLong("pin_until", 0);
                if (System.currentTimeMillis() < until) { toast("Too many wrong tries. Wait " + (until - System.currentTimeMillis()) / 1000 + " s"); return; }
                String got = pinHash(prefs.getString("pin_salt", ""), e.getText().toString().trim());
                if (java.security.MessageDigest.isEqual(got.getBytes(), prefs.getString("pin_hash", "").getBytes())) {
                    prefs.edit().putInt("pin_fail", 0).apply();
                    lockShowing = false;
                    lastActive = System.currentTimeMillis();
                    d.dismiss();
                } else {
                    int f = prefs.getInt("pin_fail", 0) + 1;
                    SharedPreferences.Editor ed = prefs.edit().putInt("pin_fail", f);
                    if (f >= 5) { ed.putLong("pin_until", System.currentTimeMillis() + 30000L * (1L << Math.min(f - 5, 6))); toast("Locked for a while after too many tries"); }
                    else toast("Wrong PIN (" + f + "/5)");
                    ed.apply();
                    e.setText("");
                }
            }
        });
    }

    void integrity() {
        final String[] out = new String[1];
        work("Checking this app…", new Runnable() {
            public void run() {
                StringBuilder sb = new StringBuilder();
                try {
                    PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : 0);
                    sb.append("Version: ").append(pi.versionName).append(" (").append(pi.versionCode).append(")\n");
                    sb.append("Installed from: ").append(Scanner.installer(getPackageManager(), getPackageName())).append("\n\n");
                    byte[] sg = Scanner.signer(pi);
                    sb.append("Signing certificate SHA-256:\n").append(sg == null ? "unknown" : Util.sha256(sg)).append("\n\n");
                    sb.append("APK SHA-256:\n").append(Util.sha256(new File(pi.applicationInfo.sourceDir))).append("\n\n");
                    sb.append("Debuggable: ").append((pi.applicationInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0).append("\n");
                    sb.append("Allows backup: ").append((pi.applicationInfo.flags & ApplicationInfo.FLAG_ALLOW_BACKUP) != 0).append("\n");
                    sb.append("Internet only for https downloads of hash lists / update info. No files or personal data are uploaded.");
                } catch (Exception e) { sb.append("Could not read: ").append(e.getMessage()); }
                out[0] = sb.toString();
            }
        }, new Runnable() {
            public void run() {
                LinearLayout c = card();
                c.addView(tv("This app", 16, TEXT, true));
                c.addView(tv(out[0], 12, MUTED, false));
                body.addView(c);
                body.addView(tv("Compare the signing certificate with the one in the GitHub README; if they differ, the APK was changed after we built it.", 12, MUTED, false));
            }
        });
    }

    // ------------------------------------------------------------------ v2.1 screens
    void addShortcuts() {
        if (Build.VERSION.SDK_INT < 25) return;
        try {
            android.content.pm.ShortcutManager sm = (android.content.pm.ShortcutManager) getSystemService(Context.SHORTCUT_SERVICE);
            List<android.content.pm.ShortcutInfo> l = new ArrayList<>();
            String[][] defs = {{"boost", "Boost RAM"}, {"scan", "Scan now"}};
            for (String[] d : defs) {
                Intent in = new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW).putExtra("go", d[0]);
                l.add(new android.content.pm.ShortcutInfo.Builder(this, d[0]).setShortLabel(d[1]).setLongLabel(d[1])
                        .setIcon(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_lock_idle_lock)).setIntent(in).build());
            }
            sm.setDynamicShortcuts(l);
        } catch (Exception ignored) { }
    }

    // ---- Wi-Fi safety
    void wifi() {
        if (checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != PackageManager.PERMISSION_GRANTED) {
            LinearLayout c = card();
            c.addView(tv("Android only lets apps list nearby Wi-Fi networks with the Location permission. CleanGuard uses it only to read network names and security types on the phone. Nothing is sent anywhere.", 13, MUTED, false));
            c.addView(btn("Allow location for Wi-Fi scan", PRIMARY, new View.OnClickListener() {
                public void onClick(View v) { requestPermissions(new String[]{"android.permission.ACCESS_FINE_LOCATION"}, 11); }
            }));
            body.addView(c);
            return;
        }
        final List<Finding> out = new ArrayList<>();
        final String[] cur = new String[1];
        work("Scanning Wi-Fi networks…", new Runnable() {
            public void run() {
                try {
                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    android.net.wifi.WifiInfo wi = wm.getConnectionInfo();
                    cur[0] = wi == null ? null : wi.getSSID();
                    Map<String, List<android.net.wifi.ScanResult>> by = new LinkedHashMap<>();
                    for (android.net.wifi.ScanResult sr : wm.getScanResults()) {
                        if (sr.SSID == null || sr.SSID.isEmpty()) continue;
                        List<android.net.wifi.ScanResult> l = by.get(sr.SSID);
                        if (l == null) { l = new ArrayList<>(); by.put(sr.SSID, l); }
                        l.add(sr);
                    }
                    for (Map.Entry<String, List<android.net.wifi.ScanResult>> e : by.entrySet()) {
                        java.util.Set<String> kinds = new java.util.HashSet<>();
                        int best = -200, level = Finding.OK;
                        StringBuilder why = new StringBuilder();
                        for (android.net.wifi.ScanResult sr : e.getValue()) {
                            String cap = sr.capabilities == null ? "" : sr.capabilities;
                            String kind;
                            if (cap.contains("WEP")) kind = "WEP";
                            else if (cap.contains("SAE") || cap.contains("WPA3")) kind = "WPA3";
                            else if (cap.contains("WPA2") || cap.contains("RSN")) kind = "WPA2";
                            else if (cap.contains("WPA")) kind = "WPA";
                            else if (cap.contains("OWE")) kind = "OWE";
                            else kind = "OPEN";
                            kinds.add(kind);
                            best = Math.max(best, sr.level);
                            if (kind.equals("OPEN") || kind.equals("WEP")) level = Finding.HIGH;
                            else if (kind.equals("WPA") && level < Finding.MED) level = Finding.MED;
                            else if (cap.contains("WPS") && level < Finding.LOW) level = Finding.LOW;
                        }
                        why.append("Security: ").append(kinds).append("  •  signal ").append(best).append(" dBm");
                        if (level == Finding.HIGH) why.append("\nOpen or weak: anyone nearby can read what you send. Avoid banking and logins.");
                        if (kinds.size() > 1) { why.append("\nSame name with different security types: could be a fake twin hotspot."); level = Math.max(level, Finding.MED); }
                        Finding f = new Finding(e.getKey() + (e.getKey().equals(cur[0] == null ? "" : cur[0].replace("\"", "")) ? "  (connected)" : ""), why.toString(), level);
                        f.size = 0;
                        f.pkg = null;
                        out.add(f);
                    }
                    Collections.sort(out, new Comparator<Finding>() { public int compare(Finding a, Finding b) { return b.level - a.level; } });
                } catch (SecurityException se) { cur[0] = "permission"; }
                catch (Exception ex) { cur[0] = "error"; }
            }
        }, new Runnable() {
            public void run() {
                if ("permission".equals(cur[0])) { summary("Wi-Fi scan blocked. Turn on Location in quick settings and try again.", ORANGE); return; }
                int bad = 0;
                for (Finding f : out) if (f.level >= Finding.MED) bad++;
                summary(out.isEmpty() ? "No networks found. Turn on Wi-Fi and Location." : out.size() + " networks, " + bad + " risky", bad == 0 ? GREEN : ORANGE);
                for (Finding f : out) body.addView(findingRow(f, false, null));
            }
        });
    }

    // ---- clipboard guard
    void clipboard() {
        LinearLayout c = card();
        String text = "";
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            android.content.ClipData cd = cm.getPrimaryClip();
            if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).coerceToText(this) != null) text = cd.getItemAt(0).coerceToText(this).toString().trim();
        } catch (Exception ignored) { }
        if (text.isEmpty()) {
            c.addView(tv("✓ Clipboard is empty", 16, GREEN, true));
            c.addView(tv("Copied passwords, OTPs and card numbers stay readable by other apps until something else is copied. Come back here after copying sensitive data.", 12, MUTED, false));
            body.addView(c);
            return;
        }
        String kind = "Text";
        int lvl = Finding.OK;
        String digits = text.replaceAll("[ -]", "");
        if (text.matches("(?i)https?://\\S+")) { kind = "Link"; lvl = Finding.LOW; }
        else if (text.matches("\\d{4,8}")) { kind = "Looks like an OTP / PIN"; lvl = Finding.HIGH; }
        else if (digits.matches("\\d{13,19}")) { kind = "Looks like a card number"; lvl = Finding.HIGH; }
        else if (text.matches("[\\w.+-]+@[\\w-]+\\.[\\w.]+")) { kind = "E-mail address"; lvl = Finding.LOW; }
        else if (text.length() >= 8 && text.length() <= 40 && !text.contains(" ") && text.matches(".*\\d.*") && text.matches(".*[A-Za-z].*")) { kind = "May be a password"; lvl = Finding.MED; }
        final String shown = text.length() <= 4 ? "••••" : text.substring(0, 3) + "••••••" + " (" + text.length() + " characters)";
        c.addView(tv(kind, 16, levelColor(lvl), true));
        c.addView(tv("Preview: " + shown, 13, MUTED, false));
        c.addView(btn("Clear clipboard now", RED, new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip(); else cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""));
                    toast("Clipboard cleared");
                    render("Clipboard guard", new Runnable() { public void run() { clipboard(); } });
                } catch (Exception e) { toast("Could not clear: " + e.getMessage()); }
            }
        }));
        if (kind.equals("Link")) {
            final String link = text;
            c.addView(btn("Check this link", PRIMARY, new View.OnClickListener() {
                public void onClick(View v) { push("Link checker", new Runnable() { public void run() { linkCheck(link); } }); }
            }));
        }
        body.addView(c);
    }

    // ---- tracker detector
    static final String[][] TRACKERS = {
            {"com.appsflyer.", "AppsFlyer"}, {"com.adjust.sdk.", "Adjust"}, {"com.facebook.ads.", "Facebook Audience Network"},
            {"com.google.android.gms.ads.", "Google Ads"}, {"com.google.android.gms.measurement.", "Google Analytics"},
            {"com.flurry.", "Flurry"}, {"com.mixpanel.", "Mixpanel"}, {"com.unity3d.ads.", "Unity Ads"}, {"com.applovin.", "AppLovin"},
            {"com.ironsource.", "ironSource"}, {"com.inmobi.", "InMobi"}, {"com.chartboost.", "Chartboost"}, {"com.vungle.", "Vungle"},
            {"io.branch.", "Branch"}, {"com.amplitude.", "Amplitude"}, {"com.onesignal.", "OneSignal"}, {"com.clevertap.", "CleverTap"},
            {"com.moengage.", "MoEngage"}, {"com.startapp.", "StartApp"}, {"com.mopub.", "MoPub"}, {"com.bytedance.sdk.openadsdk.", "Pangle (TikTok ads)"}};

    void trackers() {
        final List<Finding> out = new ArrayList<>();
        work("Looking for ad & analytics SDKs…", new Runnable() {
            public void run() {
                PackageManager pm = getPackageManager();
                int fl = PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS;
                for (PackageInfo pi : pm.getInstalledPackages(fl)) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null || (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 || pi.packageName.equals(getPackageName())) continue;
                    java.util.Set<String> found = new java.util.TreeSet<>();
                    List<String> names = new ArrayList<>();
                    if (pi.activities != null) for (android.content.pm.ActivityInfo x : pi.activities) names.add(x.name);
                    if (pi.services != null) for (android.content.pm.ServiceInfo x : pi.services) names.add(x.name);
                    if (pi.receivers != null) for (android.content.pm.ActivityInfo x : pi.receivers) names.add(x.name);
                    if (pi.providers != null) for (android.content.pm.ProviderInfo x : pi.providers) names.add(x.name);
                    for (String n : names) if (n != null) for (String[] t : TRACKERS) if (n.startsWith(t[0])) found.add(t[1]);
                    if (!found.isEmpty()) {
                        Finding f = new Finding(String.valueOf(pm.getApplicationLabel(ai)), found.size() + " SDK(s): " + found, found.size() >= 3 ? Finding.MED : Finding.LOW);
                        f.pkg = pi.packageName;
                        out.add(f);
                    }
                }
                Collections.sort(out, new Comparator<Finding>() { public int compare(Finding a, Finding b) { return b.detail.length() - a.detail.length(); } });
            }
        }, new Runnable() {
            public void run() {
                summary(out.size() + " apps contain known ad / analytics SDKs", out.isEmpty() ? GREEN : ORANGE);
                body.addView(tv("Found by reading each app's declared components. Trackers are common and not malware; this shows who may collect usage data. An app can also include SDKs that do not appear here.", 12, MUTED, false));
                for (Finding f : out) body.addView(findingRow(f, true, null));
            }
        });
    }

    // ------------------------------------------------------------------ about
    void about() {
        LinearLayout c = card();
        c.addView(tv("What CleanGuard can and cannot do", 16, TEXT, true));
        c.addView(tv("• It works fully offline. The app has no internet permission, so nothing leaves your phone.\n\n"
                + "• It is NOT a signature-based antivirus. It has no virus database, so it cannot promise a phone is clean. It flags risky behaviour: sideloaded apps, powerful permissions (SMS, accessibility, device admin, overlay), APKs whose signature differs from the installed app, and old/debuggable apps.\n\n"
                + "• You can add your own hash blocklist: put SHA-256 hashes (one per line) in Download/cleanguard-hashes.txt. Installed apps and APK files that match are marked HIGH RISK.\n\n"
                + "• Test the scanner safely with the EICAR test file (a harmless text file that all antivirus tools detect).\n\n"
                + "• Junk cleaner removes temp/log/thumbnail files, empty files and folders, leftover installers and its own cache. Android does not let any app clear other apps' cache silently, so a system screen is opened for that.\n\n"
                + "• For real-time malware protection also keep Google Play Protect turned on.", 13, MUTED, false));
        body.addView(c);
    }
}
