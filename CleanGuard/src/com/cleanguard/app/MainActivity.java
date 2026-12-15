package com.cleanguard.app;

import android.app.Activity;
import android.app.AlertDialog;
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

    // ------------------------------------------------------------------ lifecycle
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("cg", MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        titleTv = tv("CleanGuard", 20, TEXT, true);
        titleTv.setPadding(dp(20), dp(36), dp(20), dp(12));
        root.addView(titleTv);
        ScrollView sv = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), 0, dp(14), dp(24));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        push("CleanGuard", new Runnable() { public void run() { home(); } });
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
        body.addView(btn("⚡  Full scan (apps + files + device)", PRIMARY, new View.OnClickListener() { public void onClick(View v) { push("Full scan", new Runnable() { public void run() { fullScan(); } }); } }));
        addMenu("🛡  Scan apps for risky behaviour", "Apps", new Runnable() { public void run() { appScan(); } });
        addMenu("🦠  Scan files & APKs", "File scan", new Runnable() { public void run() { fileScan(); } });
        addMenu("🧹  Junk cleaner", "Junk cleaner", new Runnable() { public void run() { junk(); } });
        addMenu("📑  Duplicate files", "Duplicates", new Runnable() { public void run() { dups(); } });
        addMenu("🐘  Large files", "Large files", new Runnable() { public void run() { bigFiles(); } });
        addMenu("📲  App manager", "App manager", new Runnable() { public void run() { appManager(); } });
        addMenu("🔐  Device security check", "Device security", new Runnable() { public void run() { device(); } });
        addMenu("💾  Storage", "Storage", new Runnable() { public void run() { storage(); } });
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
            c.addView(btn("App info", PRIMARY, new View.OnClickListener() {
                public void onClick(View v) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))); }
            }));
            c.addView(btn("Uninstall", RED, new View.OnClickListener() {
                public void onClick(View v) { startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg))); }
            }));
        }
        return c;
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
        if (!res.isEmpty()) deleteBar(res, new Runnable() { public void run() { fileScan(); } });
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
        int h = prefs.getInt("high_a", 0), m = prefs.getInt("med_a", 0), lo = prefs.getInt("low_a", 0);
        int h2 = prefs.getInt("high_f", 0), m2 = prefs.getInt("med_f", 0), lo2 = prefs.getInt("low_f", 0);
        SharedPreferences.Editor e = prefs.edit();
        if (a != null) { h = m = lo = 0; for (Finding x : a) { if (x.level >= 3) h++; else if (x.level == 2) m++; else lo++; } e.putInt("high_a", h).putInt("med_a", m).putInt("low_a", lo); }
        if (f != null) { h2 = m2 = lo2 = 0; for (Finding x : f) { if (x.level >= 3) h2++; else if (x.level == 2) m2++; else lo2++; } e.putInt("high_f", h2).putInt("med_f", m2).putInt("low_f", lo2); }
        e.putInt("high", h + h2).putInt("med", m + m2).putInt("low", lo + lo2).putLong("time", System.currentTimeMillis()).apply();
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
