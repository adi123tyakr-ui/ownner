package com.shieldlock.app.ui;

import android.content.Intent;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.AppCatalog;
import com.shieldlock.app.core.AppLabels;
import com.shieldlock.app.core.AppLockManager;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.Policies;
import com.shieldlock.app.core.Vault;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static com.shieldlock.app.ui.Theme.dp;

public final class HomeScreens {
    private HomeScreens() {}

    // ================================================================== Dashboard

    public static final class Dashboard extends Screen {
        @Override public String title() { return "Dashboard"; }
        @Override public String tab() { return "home"; }
        @Override public boolean isRoot() { return true; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            boolean service = DeviceSecurity.accessibilityEnabled(a);
            int locked = AppLockManager.lockedApps(a).size();
            List<Policies.Check> checks = DeviceSecurity.checks(a);
            int score = Policies.score(checks);
            com.shieldlock.app.core.Settings.set(a, "last_score", score);
            int state = !service ? 2 : (locked == 0 || score < 70) ? 1 : 0;

            // hero
            LinearLayout hero = Ui.card(a);
            hero.setBackground(Ui.gradient(Theme.alpha(Theme.accent, Theme.dark ? 0.30f : 0.16f),
                    Theme.alpha(Theme.accent2, Theme.dark ? 0.26f : 0.12f), 24));
            LinearLayout hr = Ui.row(a);
            Views.ShieldView sv = new Views.ShieldView(a);
            sv.setState(state);
            hr.addView(sv, Ui.lp(dp(104), dp(104)));
            LinearLayout ht = Ui.col(a);
            ht.setPadding(dp(12), 0, dp(8), 0);
            LinearLayout live = Ui.row(a);
            View dot = new View(a);
            dot.setBackground(Ui.round(state == 0 ? Theme.GREEN : state == 1 ? Theme.AMBER : Theme.RED, 6));
            live.addView(dot, Ui.lp(dp(10), dp(10)));
            TextView lt = Ui.text(a, state == 2 ? "  PROTECTION OFF" : "  LIVE PROTECTION", 11, Theme.textDim, Ui.MEDIUM);
            lt.setLetterSpacing(0.08f);
            live.addView(lt);
            ht.addView(live);
            ht.addView(Ui.h2(a, state == 0 ? "You're protected" : state == 1 ? "Needs attention" : "App lock is off"));
            ht.addView(Ui.body(a, locked + " app" + (locked == 1 ? "" : "s") + " locked · profile " + AppLockManager.activeProfile(a)));
            hr.addView(ht, Ui.weight(1));
            Views.ScoreRing ring = new Views.ScoreRing(a);
            ring.setScore(score, Policies.scoreLabel(score));
            ring.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go(new SecurityScreens.Reports()); } });
            hr.addView(ring, Ui.lp(dp(92), dp(92)));
            hero.addView(hr);
            l.addView(hero);

            if (!service) {
                l.addView(Ui.banner(a, Theme.RED, R.drawable.ic_warning, "Locked apps are not protected",
                        "Turn on the ShieldLock app-lock service so the lock screen can appear.", "Turn on protection", new View.OnClickListener() {
                            @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); }
                        }));
            }

            // emergency
            if (Emergency.isActive(a)) {
                l.addView(Ui.banner(a, Theme.RED, R.drawable.ic_emergency, "Emergency lock is ACTIVE",
                        "Activated " + Ui.ago(Emergency.activatedAt(a)) + ". Every protected app relocks on exit.", "Manage emergency mode",
                        new View.OnClickListener() { @Override public void onClick(View v) { go(new EmergencyScreen()); } }));
            } else {
                TextView em = Ui.danger(a, "EMERGENCY LOCK", new View.OnClickListener() {
                    @Override public void onClick(View v) { go(new EmergencyScreen()); }
                });
                em.setLetterSpacing(0.1f);
                em.setMinHeight(dp(60));
                l.addView(em);
            }

            // stats
            List<AppCatalog.App> apps = AppCatalog.launchable(a, false);
            long week = System.currentTimeMillis() - 7L * 86_400_000L;
            int fails = EventLog.countSince(a, EventLog.UNLOCK_FAILED, week) + EventLog.countSince(a, EventLog.DEVICE_UNLOCK_FAILED, week);
            int vaultItems = Vault.items(a, null).size();
            l.addView(Ui.space(a, 8));
            l.addView(Ui.pair(a, tile(String.valueOf(apps.size()), "Installed apps", R.drawable.ic_apps, Theme.accent, new AppScreens.InstalledApps()),
                    tile(String.valueOf(locked), "Locked apps", R.drawable.ic_lock, Theme.GREEN, new AppScreens.LockManagement())));
            l.addView(Ui.pair(a, tile(String.valueOf(fails), "Failed attempts (7 d)", R.drawable.ic_camera, fails > 0 ? Theme.RED : Theme.PURPLE, new SecurityScreens.Intruder()),
                    tile(Vault.isUnlocked(a) ? String.valueOf(vaultItems) : "•••", "Vault items", R.drawable.ic_vault, Theme.PURPLE, new VaultScreens.VaultHome())));

            // recommendations
            List<Policies.Check> failing = new ArrayList<>();
            for (Policies.Check c : checks) if (!c.passed) failing.add(c);
            Collections.sort(failing, new Comparator<Policies.Check>() {
                @Override public int compare(Policies.Check x, Policies.Check y) { return y.weight - x.weight; }
            });
            l.addView(Ui.section(a, "Recommendations"));
            LinearLayout rec = Ui.card(a);
            if (failing.isEmpty()) {
                rec.addView(Ui.listRow(a, R.drawable.ic_verified, Theme.GREEN, "All checks passed", "Nothing to do right now.", null, null));
            }
            for (int i = 0; i < Math.min(3, failing.size()); i++) {
                final Policies.Check c = failing.get(i);
                rec.addView(Ui.listRow(a, R.drawable.ic_warning, Theme.AMBER, c.recommendation, "+" + c.weight + " points to your security score", null, new View.OnClickListener() {
                    @Override public void onClick(View v) { fix(c.id); }
                }));
            }
            l.addView(rec);

            // recent events
            List<EventLog.Event> ev = EventLog.all(a);
            l.addView(Ui.section(a, "Recent security events"));
            LinearLayout evc = Ui.card(a);
            if (ev.isEmpty()) evc.addView(Ui.caption(a, "No events yet. Failed unlocks, protection changes and alerts will appear here."));
            for (int i = 0; i < Math.min(5, ev.size()); i++) evc.addView(SecurityScreens.eventRow(a, ev.get(i)));
            if (!ev.isEmpty()) evc.addView(Ui.ghost(a, "View full timeline", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new SecurityScreens.Timeline()); }
            }));
            l.addView(evc);

            // usage
            l.addView(Ui.section(a, "App usage (last 7 days)"));
            LinearLayout uc = Ui.card(a);
            if (!DeviceSecurity.usageAccess(a)) {
                uc.addView(Ui.listRow(a, R.drawable.ic_chart, Theme.accent, "Usage statistics are off",
                        "Optional: grant usage access to see which apps you use most.", null, new View.OnClickListener() {
                            @Override public void onClick(View v) { a.openExternal(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
                        }));
            } else {
                Map<String, Long> usage = AppCatalog.usage(a, 7);
                List<Map.Entry<String, Long>> top = new ArrayList<>(usage.entrySet());
                Collections.sort(top, new Comparator<Map.Entry<String, Long>>() {
                    @Override public int compare(Map.Entry<String, Long> x, Map.Entry<String, Long> y) { return Long.compare(y.getValue(), x.getValue()); }
                });
                int shown = 0;
                for (Map.Entry<String, Long> e : top) {
                    if (a.getPackageManager().getLaunchIntentForPackage(e.getKey()) == null) continue;
                    boolean isLocked = AppLockManager.isLocked(a, e.getKey());
                    long min = e.getValue() / 60000;
                    uc.addView(Ui.listRow(a, isLocked ? R.drawable.ic_lock : R.drawable.ic_lock_open, isLocked ? Theme.GREEN : Theme.textFaint,
                            AppLabels.label(a, e.getKey()), (min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min") + (isLocked ? " · locked" : " · not locked"), null, null));
                    if (++shown == 5) break;
                }
                if (shown == 0) uc.addView(Ui.caption(a, "No usage recorded yet."));
            }
            l.addView(uc);

            // privacy health
            l.addView(Ui.section(a, "Privacy health"));
            LinearLayout ph = Ui.card(a);
            long lb = com.shieldlock.app.core.Settings.lng(a, "last_backup", 0);
            ph.addView(Ui.listRow(a, R.drawable.ic_backup, lb > 0 ? Theme.GREEN : Theme.AMBER, "Encrypted backup", "Last: " + Ui.ago(lb), null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new SettingsScreens.BackupRestore()); } }));
            ph.addView(Ui.listRow(a, R.drawable.ic_history, Theme.accent, "Automatic checkup",
                    "Last: " + Ui.ago(com.shieldlock.app.core.Settings.lng(a, "last_checkup", 0)), null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new SecurityScreens.Reports()); } }));
            ph.addView(Ui.listRow(a, R.drawable.ic_key, Theme.PURPLE, "Encryption keys",
                    "AES-256-GCM · " + com.shieldlock.app.core.Keystore.keyProtection(com.shieldlock.app.core.Keystore.STORE_KEY) + " keystore", null, null));
            l.addView(ph);

            // quick access
            l.addView(Ui.section(a, "Security center"));
            l.addView(HomeScreens.grid(a));
            return l;
        }

        private View tile(String v, String label, int icon, int color, final Screen target) {
            LinearLayout t = Ui.stat(a, v, label, icon, color);
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { go(target); } });
            t.setBackground(Ui.ripple(Ui.glass(18), 18));
            return t;
        }

        private void fix(String id) {
            switch (id) {
                case "service": case "notif": case "admin": go(new OnboardingScreens.Permissions(false)); break;
                case "locked_apps": go(new AppScreens.Suggestions(false)); break;
                case "screen_lock": a.openExternal(new Intent(Settings.ACTION_SECURITY_SETTINGS)); break;
                case "patch": a.openExternal(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)); break;
                case "adb": a.openExternal(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); break;
                case "recovery": go(new OnboardingScreens.RecoveryCode(false)); break;
                case "backup": go(new SettingsScreens.BackupRestore()); break;
                default: go(new SecurityScreens.Scanner()); break;
            }
        }
    }

    /** Grid of every security module (used on the dashboard and the More tab). */
    static View grid(final MainActivity a) {
        Object[][] items = {
                {R.drawable.ic_emergency, "Emergency", Theme.RED, new EmergencyScreen()},
                {R.drawable.ic_camera, "Intruders", Theme.AMBER, new SecurityScreens.Intruder()},
                {R.drawable.ic_location, "Anti-theft", Theme.accent, new SecurityScreens.AntiTheft()},
                {R.drawable.ic_shield, "Protection", Theme.GREEN, new SecurityScreens.Protection()},
                {R.drawable.ic_radar, "Scanner", Theme.accent, new SecurityScreens.Scanner()},
                {R.drawable.ic_eye, "Privacy", Theme.PURPLE, new SecurityScreens.Privacy()},
                {R.drawable.ic_vault, "Vault", Theme.PURPLE, new VaultScreens.VaultHome()},
                {R.drawable.ic_key, "Passwords", Theme.accent, new VaultScreens.Passwords()},
                {R.drawable.ic_chart, "Reports", Theme.GREEN, new SecurityScreens.Reports()},
                {R.drawable.ic_schedule, "Automation", Theme.accent, new SettingsScreens.Automation()},
                {R.drawable.ic_star, "Suggestions", Theme.AMBER, new AppScreens.Suggestions(false)},
                {R.drawable.ic_settings, "Settings", Theme.textDim, new SettingsScreens.Main()},
        };
        LinearLayout g = Ui.col(a);
        LinearLayout row = null;
        for (int i = 0; i < items.length; i++) {
            if (i % 3 == 0) { row = Ui.row(a); row.setBaselineAligned(false); g.addView(row); }
            final Screen target = (Screen) items[i][3];
            LinearLayout cell = Ui.col(a);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(6), dp(14), dp(6), dp(12));
            cell.setBackground(Ui.ripple(Ui.glass(18), 18));
            cell.addView(Ui.iconBadge(a, (Integer) items[i][0], (Integer) items[i][2], 44));
            TextView t = Ui.text(a, (String) items[i][1], 13, Theme.text, Ui.MEDIUM);
            t.setPadding(0, dp(8), 0, 0);
            t.setGravity(Gravity.CENTER);
            cell.addView(t);
            cell.setContentDescription((String) items[i][1]);
            cell.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { a.push(target); } });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(cell, p);
        }
        return g;
    }

    // ================================================================== More hub

    public static final class More extends Screen {
        @Override public String title() { return "More"; }
        @Override public String tab() { return "more"; }
        @Override public boolean isRoot() { return true; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            l.addView(grid(a));
            l.addView(Ui.section(a, "App"));
            LinearLayout c = Ui.card(a);
            c.addView(Ui.listRow(a, R.drawable.ic_lock, Theme.accent, "App lock management", "Profiles, relock timing, trusted apps",
                    null, new View.OnClickListener() { @Override public void onClick(View v) { go(new AppScreens.LockManagement()); } }));
            c.addView(Ui.listRow(a, R.drawable.ic_tune, Theme.accent, "Permissions", "What ShieldLock can access",
                    null, new View.OnClickListener() { @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); } }));
            c.addView(Ui.listRow(a, R.drawable.ic_help, Theme.accent, "About & help", "Version, how it works, limitations",
                    null, new View.OnClickListener() { @Override public void onClick(View v) { go(new SettingsScreens.About()); } }));
            c.addView(Ui.listRow(a, R.drawable.ic_lock, Theme.RED, "Lock ShieldLock now", "Ends this session",
                    null, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            com.shieldlock.app.core.Auth.endSession();
                            Vault.lockNow();
                            a.restartFlow();
                        }
                    }));
            l.addView(c);
            return l;
        }
    }
}
