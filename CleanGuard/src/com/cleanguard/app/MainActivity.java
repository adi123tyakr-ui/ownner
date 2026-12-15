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
    static final int BG = 0xFF12131F, CARD = 0xFF1D1F33, PRIMARY = 0xFF6C5CE7, GREEN = 0xFF2ECC71,
            RED = 0xFFFF6B6B, ORANGE = 0xFFFFA94D, YELLOW = 0xFFF1C40F, TEXT = 0xFFFFFFFF, MUTED = 0xFF9AA0B8;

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

    // ------------------------------------------------------------------ lifecycle
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("cg", MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop() > 0 ? 0 : 0, in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in;
            }
        });
        titleTv = tv("CleanGuard", 20, TEXT, true);
        titleTv.setPadding(dp(20), dp(30), dp(20), dp(12));
        root.addView(titleTv);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), 0, dp(14), dp(24));
        // Phones use the full width; tablets / landscape get a centred column at most 640dp wide.
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int maxW = dp(640);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Math.min(screenW, maxW), -2, Gravity.CENTER_HORIZONTAL);
        sv.addView(body, bp);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        root.requestApplyInsets();
        UpdateJob.schedule(this);
        handleIntent(getIntent());
        checkNewApps();
        if (prefs.getBoolean("auto", true) && Defs.stale(this)) {
            bg.execute(new Runnable() { public void run() { try { Defs.update(MainActivity.this); } catch (Throwable ignored) { } } });
        }
        push("CleanGuard", new Runnable() { public void run() { home(); } });
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
    }

    void handleIntent(Intent i) {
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
    protected void onResume() {
        super.onResume();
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
        } else super.onBackPressed();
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
        b.setTextColor(TEXT);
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
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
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

    void home() {
        int[] l = last();
        LinearLayout s = card();
        if (l[0] < 0) {
            s.addView(tv("Not scanned yet", 22, TEXT, true));
            s.addView(tv("Run a full scan to see your phone's safety score.", 13, MUTED, false));
        } else {
            int score = Math.max(0, 100 - l[0] * 15 - l[1] * 7 - l[2] * 2);
            s.addView(tv("Safety score: " + score + " / 100", 24, score >= 80 ? GREEN : score >= 50 ? ORANGE : RED, true));
            s.addView(tv(l[0] + " high, " + l[1] + " medium, " + l[2] + " low findings\nLast scan: " + new Date(prefs.getLong("time", 0)), 13, MUTED, false));
        }
        body.addView(s);
        if (newAppsMsg != null) {
            LinearLayout nb = card();
            nb.addView(tv(newAppsMsg, 13, newAppsMsg.contains("risky)") ? ORANGE : GREEN, false));
            body.addView(nb);
        }
        body.addView(btn("⚡  Full scan (apps + files + device)", PRIMARY, new View.OnClickListener() { public void onClick(View v) { push("Full scan", new Runnable() { public void run() { fullScan(); } }); } }));
        addMenu("🛡  Scan apps for risky behaviour", "Apps", new Runnable() { public void run() { appScan(); } });
        addMenu("🦠  Scan files & APKs", "File scan", new Runnable() { public void run() { fileScan(); } });
        addMenu("🧹  Junk cleaner", "Junk cleaner", new Runnable() { public void run() { junk(); } });
        addMenu("📑  Duplicate files", "Duplicates", new Runnable() { public void run() { dups(); } });
        addMenu("🐘  Large files", "Large files", new Runnable() { public void run() { bigFiles(); } });
        addMenu("📲  App manager", "App manager", new Runnable() { public void run() { appManager(); } });
        addMenu("🔐  Device security check", "Device security", new Runnable() { public void run() { device(); } });
        addMenu("📄  Check a single file", "Check a file", new Runnable() { public void run() { pickFile(); } });
        addMenu("🔗  Link checker (phishing)", "Link checker", new Runnable() { public void run() { linkCheck(null); } });
        addMenu("🔑  Permission manager", "Permissions", new Runnable() { public void run() { permissions(); } });
        addMenu("💤  Unused apps", "Unused apps", new Runnable() { public void run() { unused(); } });
        addMenu("📥  Old downloads (90+ days)", "Old downloads", new Runnable() { public void run() { oldDownloads(); } });
        addMenu("🔒  Quarantine", "Quarantine", new Runnable() { public void run() { quarantine(); } });
        addMenu("🕘  Scan history", "History", new Runnable() { public void run() { history(); } });
        addMenu("🌐  Threat definitions (auto-update)", "Threat definitions", new Runnable() { public void run() { defsScreen(); } });
        addMenu("💾  Storage & memory", "Storage", new Runnable() { public void run() { storage(); } });
        addMenu("⚙️  Settings", "Settings", new Runnable() { public void run() { settings(); } });
        addMenu("⬆️  Check for app update", "App update", new Runnable() { public void run() { appUpdate(); } });
        addMenu("ℹ️  About & honest limits", "About", new Runnable() { public void run() { about(); } });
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
