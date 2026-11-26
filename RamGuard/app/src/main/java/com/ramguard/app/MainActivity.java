package com.ramguard.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private TextView ramText, freedText;
    private ProgressBar bar;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() { update(); h.postDelayed(this, 2000); }
    };

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        final SharedPreferences p = Cleaner.prefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(40), dp(20), dp(20));
        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        TextView title = new TextView(this);
        title.setText("RamGuard"); title.setTextSize(28);
        root.addView(title);

        ramText = new TextView(this); ramText.setTextSize(18);
        ramText.setPadding(0, dp(16), 0, dp(6));
        root.addView(ramText);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        root.addView(bar);
        freedText = new TextView(this);
        freedText.setPadding(0, dp(8), 0, dp(16));
        root.addView(freedText);

        Button boost = new Button(this); boost.setText("BOOST NOW");
        boost.setOnClickListener(v -> {
            boost.setEnabled(false);
            new Thread(() -> {
                long f = Cleaner.clean(this, Cleaner.FORCE, null);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Freed " + f + " MB", Toast.LENGTH_SHORT).show();
                    boost.setEnabled(true); update();
                });
            }).start();
        });
        root.addView(boost);

        Switch auto = new Switch(this);
        auto.setText("Auto clean in background");
        auto.setPadding(0, dp(20), 0, dp(10));
        auto.setChecked(p.getBoolean("enabled", false));
        auto.setOnCheckedChangeListener((v, on) -> {
            p.edit().putBoolean("enabled", on).apply();
            Intent s = new Intent(this, CleanService.class);
            if (on) startForegroundService(s); else stopService(s);
        });
        root.addView(auto);

        TextView il = new TextView(this); il.setText("Clean every:");
        root.addView(il);
        final int[] opts = {1, 2, 5, 10};
        Spinner sp = new Spinner(this);
        String[] labels = {"1 minute", "2 minutes", "5 minutes", "10 minutes"};
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
        int cur = p.getInt("interval", 2);
        for (int i = 0; i < opts.length; i++) if (opts[i] == cur) sp.setSelection(i);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, android.view.View v, int pos, long id) {
                int old = p.getInt("interval", 2);
                p.edit().putInt("interval", opts[pos]).apply();
                if (old != opts[pos] && p.getBoolean("enabled", false))
                    startForegroundService(new Intent(MainActivity.this, CleanService.class));
            }
            @Override public void onNothingSelected(AdapterView<?> a) {}
        });
        root.addView(sp);

        Switch smart = new Switch(this);
        smart.setText("Smart mode (clean only when free RAM is low)");
        smart.setPadding(0, dp(20), 0, dp(10));
        smart.setChecked(p.getBoolean("smart", false));
        smart.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean("smart", on).apply());
        root.addView(smart);

        TextView tl = new TextView(this);
        root.addView(tl);
        SeekBar sb = new SeekBar(this); sb.setMax(60);
        sb.setProgress(p.getInt("threshold", 35) - 10 < 0 ? 0 : p.getInt("threshold", 35) - 10);
        tl.setText("Smart threshold: clean if free RAM < " + p.getInt("threshold", 35) + "%");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean u) {
                p.edit().putInt("threshold", v + 10).apply();
                tl.setText("Smart threshold: clean if free RAM < " + (v + 10) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(sb);

        TextView gh = new TextView(this); gh.setText("GAME MODE"); gh.setTextSize(16);
        gh.setPadding(0, dp(24), 0, dp(4));
        root.addView(gh);
        Switch gm = new Switch(this);
        gm.setText("Clean RAM when a game opens + keep RAM free while playing");
        gm.setChecked(p.getBoolean("gameMode", true));
        gm.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean("gameMode", on).apply());
        root.addView(gm);
        Switch kg = new Switch(this);
        kg.setText("Never close my games in background");
        kg.setPadding(0, dp(10), 0, dp(10));
        kg.setChecked(p.getBoolean("keepGames", true));
        kg.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean("keepGames", on).apply());
        root.addView(kg);
        Button ua = new Button(this); ua.setText("Allow Usage access (needed to detect games)");
        ua.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        root.addView(ua);

        Button prot = new Button(this); prot.setText("Protected apps (never clean)");
        prot.setOnClickListener(v -> pickProtected());
        root.addView(prot);

        Button batt = new Button(this); batt.setText("Battery setting: allow background");
        batt.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });
        root.addView(batt);

        TextView note = new TextView(this);
        note.setText("Note: Android only lets apps stop background processes. A running game is not closed, and stopped apps may restart.");
        note.setTextSize(12); note.setGravity(Gravity.START);
        note.setPadding(0, dp(16), 0, 0);
        root.addView(note);
    }

    private void pickProtected() {
        final SharedPreferences p = Cleaner.prefs(this);
        PackageManager pm = getPackageManager();
        Intent li = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        final List<String> pkgs = new ArrayList<>(), names = new ArrayList<>();
        Map<String, String> m = new TreeMap<>();
        for (ResolveInfo r : pm.queryIntentActivities(li, 0))
            if (!r.activityInfo.packageName.equals(getPackageName()))
                m.put(r.loadLabel(pm).toString() + "|" + r.activityInfo.packageName, r.activityInfo.packageName);
        for (Map.Entry<String, String> e : m.entrySet()) {
            names.add(e.getKey().substring(0, e.getKey().lastIndexOf('|'))); pkgs.add(e.getValue());
        }
        final Set<String> sel = new HashSet<>(p.getStringSet("protected", new HashSet<String>()));
        boolean[] checked = new boolean[pkgs.size()];
        for (int i = 0; i < checked.length; i++) checked[i] = sel.contains(pkgs.get(i));
        new AlertDialog.Builder(this).setTitle("Protected apps")
                .setMultiChoiceItems(names.toArray(new String[0]), checked, (d, i, on) -> {
                    if (on) sel.add(pkgs.get(i)); else sel.remove(pkgs.get(i));
                })
                .setPositiveButton("Save", (d, w) -> p.edit().putStringSet("protected", sel).apply())
                .setNegativeButton("Cancel", null).show();
    }

    private void update() {
        long[] r = Cleaner.ram(this);
        long used = r[1] - r[0];
        int pct = (int) (used * 100 / Math.max(1, r[1]));
        ramText.setText("RAM used: " + used + " / " + r[1] + " MB (" + pct + "%)");
        bar.setProgress(pct);
        SharedPreferences q = Cleaner.prefs(this);
        long lc = q.getLong("lastClean", 0);
        String last = lc == 0 ? "No clean yet" : "Last clean " + ((System.currentTimeMillis() - lc) / 1000)
                + "s ago: asked " + q.getInt("lastTried", 0) + " apps to stop, freed " + q.getLong("lastFreed", 0) + " MB";
        freedText.setText(last + "\n" + "Total freed so far: " + Cleaner.prefs(this).getLong("freedTotal", 0) + " MB");
    }

    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { h.removeCallbacks(refresh); super.onPause(); }
}
