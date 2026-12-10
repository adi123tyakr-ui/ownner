package com.shieldlock.app.ui;

import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.AppCatalog;
import com.shieldlock.app.core.AppLabels;
import com.shieldlock.app.core.AppLockManager;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.Policies;
import com.shieldlock.app.core.Settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.shieldlock.app.ui.Theme.dp;

public final class AppScreens {
    private AppScreens() {}

    private static final Map<String, Drawable> ICONS = new HashMap<>();

    /** Loads an app icon off the main thread (cached). */
    static ImageView appIcon(final MainActivity a, final String pkg, int sizeDp) {
        final ImageView iv = new ImageView(a);
        iv.setLayoutParams(Ui.lp(dp(sizeDp), dp(sizeDp)));
        Drawable d = ICONS.get(pkg);
        if (d != null) { iv.setImageDrawable(d); return iv; }
        iv.setImageDrawable(Ui.round(Theme.surface2, 12));
        a.work(new MainActivity.Bg<Drawable>() {
            @Override public Drawable run() throws Exception { return a.getPackageManager().getApplicationIcon(pkg); }
        }, new MainActivity.Done<Drawable>() {
            @Override public void done(Drawable r, Exception e) {
                if (r != null) { ICONS.put(pkg, r); iv.setImageDrawable(r); }
            }
        });
        return iv;
    }

    // ================================================================== Installed apps

    public static final class InstalledApps extends Screen {
        private String query = "";
        private String filter = "All";
        private boolean selecting = false;
        private final Set<String> selected = new LinkedHashSet<>();
        private LinearLayout list;
        private TextView countLabel;

        @Override public String title() { return "Apps"; }
        @Override public String tab() { return "apps"; }
        @Override public boolean isRoot() { return true; }

        @Override public View headerAction() {
            return Ui.chip(a, selecting ? "Done" : "Select", selecting, new View.OnClickListener() {
                @Override public void onClick(View v) { selecting = !selecting; selected.clear(); refresh(); }
            });
        }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            if (!DeviceSecurity.accessibilityEnabled(a)) {
                l.addView(Ui.banner(a, Theme.AMBER, R.drawable.ic_warning, "App-lock service is off",
                        "Apps you lock here are protected once the service is on.", "Turn on", new View.OnClickListener() {
                            @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); }
                        }));
            }
            EditText search = Ui.input(a, "Search apps", InputType.TYPE_CLASS_TEXT);
            search.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_search), null, null, null);
            search.setCompoundDrawablePadding(dp(10));
            search.setText(query);
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a1, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a1, int b, int c) { query = s.toString(); fill(); }
                @Override public void afterTextChanged(Editable s) { }
            });
            l.addView(search);

            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = Ui.row(a);
            chips.setPadding(0, dp(8), 0, dp(8));
            List<String> filters = new ArrayList<>();
            filters.add("All"); filters.add("Locked"); filters.add("Unlocked"); filters.add("New");
            for (String cat : AppCatalog.CATEGORIES) filters.add(cat);
            for (final String f : filters) {
                chips.addView(Ui.chip(a, f, f.equals(filter), new View.OnClickListener() {
                    @Override public void onClick(View v) { filter = f; refresh(); }
                }));
            }
            hs.addView(chips);
            l.addView(hs);

            LinearLayout actions = Ui.row(a);
            countLabel = Ui.caption(a, "");
            actions.addView(countLabel, Ui.weight(1));
            if (selecting) {
                actions.addView(Ui.chip(a, "Lock selected", false, new View.OnClickListener() {
                    @Override public void onClick(View v) { bulk(true); }
                }));
                actions.addView(Ui.chip(a, "Unlock", false, new View.OnClickListener() {
                    @Override public void onClick(View v) { bulk(false); }
                }));
            } else {
                actions.addView(Ui.chip(a, "Lock all shown", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        final Set<String> pk = new LinkedHashSet<>();
                        for (AppCatalog.App ap : filtered()) pk.add(ap.pkg);
                        Dialogs.confirm(a, "Lock " + pk.size() + " apps?", "Trusted apps are skipped. You can unlock any app later.", "Lock all",
                                new Runnable() { @Override public void run() { AppLockManager.setLockedMany(a, pk, true); refresh(); } });
                    }
                }));
            }
            l.addView(actions);
            list = Ui.col(a);
            l.addView(list);
            fill();
            return l;
        }

        private Drawable tinted(int res) {
            Drawable d = a.getDrawable(res).mutate();
            d.setTint(Theme.textFaint);
            d.setBounds(0, 0, dp(20), dp(20));
            return d;
        }

        private void bulk(boolean lock) {
            if (selected.isEmpty()) { Ui.toast(a, "Select apps first"); return; }
            AppLockManager.setLockedMany(a, selected, lock);
            Ui.toast(a, (lock ? "Locked " : "Unlocked ") + selected.size() + " apps");
            selected.clear();
            selecting = false;
            refresh();
        }

        private List<AppCatalog.App> filtered() {
            Set<String> locked = AppLockManager.lockedApps(a);
            long week = System.currentTimeMillis() - 7L * 86_400_000L;
            String q = query.toLowerCase().trim();
            List<AppCatalog.App> out = new ArrayList<>();
            for (AppCatalog.App ap : AppCatalog.launchable(a, false)) {
                if (!q.isEmpty() && !ap.label.toLowerCase().contains(q) && !ap.pkg.contains(q)) continue;
                boolean isL = locked.contains(ap.pkg);
                switch (filter) {
                    case "All": break;
                    case "Locked": if (!isL) continue; break;
                    case "Unlocked": if (isL) continue; break;
                    case "New": if (ap.system || ap.installed < week) continue; break;
                    default: if (!filter.equals(ap.category)) continue;
                }
                out.add(ap);
            }
            return out;
        }

        private void fill() {
            if (list == null) return;
            list.removeAllViews();
            Set<String> locked = AppLockManager.lockedApps(a);
            Set<String> trusted = AppLockManager.trustedApps(a);
            long week = System.currentTimeMillis() - 7L * 86_400_000L;
            List<AppCatalog.App> apps = filtered();
            countLabel.setText(apps.size() + " apps · " + locked.size() + " locked");
            if (apps.isEmpty()) {
                list.addView(Ui.empty(a, R.drawable.ic_search, "No apps found", "Try another search or filter."));
                return;
            }
            LinearLayout card = Ui.card(a);
            card.setPadding(dp(8), dp(6), dp(8), dp(6));
            for (final AppCatalog.App ap : apps) {
                LinearLayout r = Ui.row(a);
                r.setMinimumHeight(dp(64));
                r.setPadding(dp(6), dp(6), dp(6), dp(6));
                r.addView(appIcon(a, ap.pkg, 42));
                LinearLayout t = Ui.col(a);
                t.setPadding(dp(14), 0, dp(8), 0);
                t.addView(Ui.title(a, ap.label));
                LinearLayout meta = Ui.row(a);
                meta.addView(Ui.caption(a, ap.category));
                if (trusted.contains(ap.pkg)) meta.addView(Ui.margin(Ui.pill(a, "Trusted", Theme.accent), 8, 0, 0, 0));
                if (!ap.system && ap.installed > week) meta.addView(Ui.margin(Ui.pill(a, "New", Theme.AMBER), 8, 0, 0, 0));
                t.addView(meta);
                r.addView(t, Ui.weight(1));
                if (selecting) {
                    final CheckBox cb = new CheckBox(a);
                    cb.setChecked(selected.contains(ap.pkg));
                    cb.setButtonTintList(android.content.res.ColorStateList.valueOf(Theme.accent));
                    cb.setContentDescription("Select " + ap.label);
                    cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                            if (on) selected.add(ap.pkg); else selected.remove(ap.pkg);
                        }
                    });
                    r.addView(cb);
                    r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { cb.toggle(); } });
                } else {
                    android.widget.Switch sw = Ui.toggle(a, locked.contains(ap.pkg), new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                            AppLockManager.setLocked(a, ap.pkg, on);
                            countLabel.setText(filtered().size() + " apps · " + AppLockManager.lockedApps(a).size() + " locked");
                        }
                    });
                    sw.setContentDescription("Lock " + ap.label);
                    r.addView(sw);
                    r.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) { go(new SecurityScreens.AppRiskDetail(ap.pkg)); return true; }
                    });
                }
                r.setBackground(Ui.ripple(Ui.round(0x00000000, 14), 14));
                card.addView(r);
            }
            list.addView(card);
            list.addView(Ui.caption(a, "Tip: long-press an app to see its permission risk analysis."));
        }
    }

    // ================================================================== Smart suggestions

    public static final class Suggestions extends Screen {
        private final boolean onboarding;
        private final Set<String> chosen = new LinkedHashSet<>();
        private boolean init = false;

        public Suggestions(boolean onboarding) { this.onboarding = onboarding; }

        @Override public String title() { return "Smart suggestions"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            List<AppCatalog.Suggestion> sug = AppCatalog.suggestions(a);
            if (!init) {
                for (AppCatalog.Suggestion s : sug) if (s.priority >= 80) chosen.add(s.app.pkg);
                init = true;
            }
            l.addView(Ui.body(a, "Suggestions are generated on this phone from each app's category and type (banking, messaging, photos, email…). Nothing is uploaded."));
            l.addView(Ui.space(a, 8));
            if (sug.isEmpty()) {
                l.addView(Ui.empty(a, R.drawable.ic_verified, "Nothing to suggest", "Your sensitive apps are already locked or trusted."));
            } else {
                LinearLayout card = Ui.card(a);
                for (final AppCatalog.Suggestion s : sug) {
                    final CheckBox cb = new CheckBox(a);
                    cb.setChecked(chosen.contains(s.app.pkg));
                    cb.setButtonTintList(android.content.res.ColorStateList.valueOf(Theme.accent));
                    cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                            if (on) chosen.add(s.app.pkg); else chosen.remove(s.app.pkg);
                        }
                    });
                    LinearLayout r = Ui.row(a);
                    r.setMinimumHeight(dp(64));
                    r.setPadding(dp(4), dp(6), dp(4), dp(6));
                    r.addView(appIcon(a, s.app.pkg, 40));
                    LinearLayout t = Ui.col(a);
                    t.setPadding(dp(12), 0, dp(8), 0);
                    t.addView(Ui.title(a, s.app.label));
                    TextView why = Ui.caption(a, s.reason);
                    why.setTextColor(Theme.textDim);
                    t.addView(why);
                    r.addView(t, Ui.weight(1));
                    r.addView(cb);
                    r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { cb.toggle(); } });
                    card.addView(r);
                }
                l.addView(card);
            }
            List<AppCatalog.App> recent = AppCatalog.recentlyInstalled(a, 7);
            if (!recent.isEmpty()) {
                l.addView(Ui.section(a, "Recently installed"));
                LinearLayout rc = Ui.card(a);
                for (final AppCatalog.App ap : recent) {
                    rc.addView(Ui.switchRow(a, 0, 0, ap.label, "Installed " + Ui.ago(ap.installed),
                            AppLockManager.isLocked(a, ap.pkg), new CompoundButton.OnCheckedChangeListener() {
                                @Override public void onCheckedChanged(CompoundButton b, boolean on) { AppLockManager.setLocked(a, ap.pkg, on); }
                            }));
                }
                l.addView(rc);
            }
            l.addView(Ui.primary(a, chosen.isEmpty() ? (onboarding ? "Finish" : "Done") : "Lock " + chosen.size() + " selected apps",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (!chosen.isEmpty()) AppLockManager.setLockedMany(a, chosen, true);
                            if (onboarding) a.setRoot(new HomeScreens.Dashboard());
                            else { Ui.toast(a, "Saved"); a.pop(); }
                        }
                    }));
            return l;
        }
    }

    // ================================================================== Lock management

    public static final class LockManagement extends Screen {
        @Override public String title() { return "App lock management"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);

            // profiles
            l.addView(Ui.section(a, "Security profiles"));
            LinearLayout pc = Ui.card(a);
            pc.addView(Ui.caption(a, "Each profile keeps its own set of locked apps (for example Home, Work, Travel)."));
            HorizontalScrollView hs = new HorizontalScrollView(a);
            LinearLayout chips = Ui.row(a);
            chips.setPadding(0, dp(10), 0, dp(6));
            String active = AppLockManager.activeProfile(a);
            for (final String p : AppLockManager.profiles(a)) {
                chips.addView(Ui.chip(a, p, p.equals(active), new View.OnClickListener() {
                    @Override public void onClick(View v) { AppLockManager.switchProfile(a, p); refresh(); }
                }));
            }
            chips.addView(Ui.chip(a, "+ New", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.input(a, "New profile", "Profile name (copies current locked apps)", null, InputType.TYPE_CLASS_TEXT, new Dialogs.Text() {
                        @Override public void onText(String s) {
                            if (s.isEmpty() || AppLockManager.profiles(a).contains(s)) { Ui.toast(a, "Choose a new, unique name"); return; }
                            AppLockManager.addProfile(a, s);
                            AppLockManager.switchProfile(a, s);
                            refresh();
                        }
                    });
                }
            }));
            hs.addView(chips);
            pc.addView(hs);
            if (!AppLockManager.DEFAULT_PROFILE.equals(active)) {
                final String act = active;
                pc.addView(Ui.ghost(a, "Delete profile \"" + active + "\"", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Dialogs.confirm(a, "Delete profile?", "Its locked-app list will be removed.", "Delete", new Runnable() {
                            @Override public void run() { AppLockManager.deleteProfile(a, act); refresh(); }
                        });
                    }
                }));
            }
            l.addView(pc);

            // relock
            l.addView(Ui.section(a, "Relock"));
            LinearLayout rc = Ui.card(a);
            final String[] modes = {"Immediately after leaving the app", "After a delay", "When the screen turns off"};
            int mode = Settings.relockMode(a);
            rc.addView(Ui.listRow(a, R.drawable.ic_refresh, Theme.accent, "Relock apps", modes[mode], null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.choice(a, "Relock apps", modes, Settings.relockMode(a), new Dialogs.Choice() {
                        @Override public void onChoice(int i) { Settings.set(a, Settings.RELOCK_MODE, i); refresh(); }
                    });
                }
            }));
            if (mode == Policies.RELOCK_AFTER_DELAY) {
                final String[] names = {"15 seconds", "30 seconds", "1 minute", "5 minutes", "15 minutes"};
                final long[] vals = {15_000, 30_000, 60_000, 300_000, 900_000};
                long cur = Settings.relockDelay(a);
                int idx = 2;
                for (int i = 0; i < vals.length; i++) if (vals[i] == cur) idx = i;
                final int fi = idx;
                rc.addView(Ui.listRow(a, R.drawable.ic_schedule, Theme.accent, "Custom lock delay", names[idx], null, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Dialogs.choice(a, "Lock delay", names, fi, new Dialogs.Choice() {
                            @Override public void onChoice(int i) { Settings.set(a, Settings.RELOCK_DELAY_MS, vals[i]); refresh(); }
                        });
                    }
                }));
            }
            rc.addView(Ui.caption(a, "All apps always relock when the screen turns off."));
            rc.addView(Ui.secondary(a, "Lock all apps now (" + AppLockManager.openSessions() + " open)", new View.OnClickListener() {
                @Override public void onClick(View v) { AppLockManager.clearSessions(); Ui.toast(a, "All protected apps locked"); refresh(); }
            }));
            l.addView(rc);

            // protection
            l.addView(Ui.section(a, "Protection"));
            LinearLayout pr = Ui.card(a);
            boolean pu = Settings.bool(a, Settings.PROTECT_UNINSTALL, false);
            pr.addView(Ui.switchRow(a, R.drawable.ic_shield, Theme.accent, "Protect uninstall & deactivation",
                    "Ask for your PIN when Settings or the uninstaller shows ShieldLock's App info, accessibility or device-admin page (best effort; requires the app-lock service).",
                    pu, new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                            if (on) { Settings.set(a, Settings.PROTECT_UNINSTALL, true); return; }
                            b.setChecked(true);
                            OnboardingScreens.requireConfirm(a, new Runnable() {
                                @Override public void run() { Settings.set(a, Settings.PROTECT_UNINSTALL, false); }
                            });
                        }
                    }));
            pr.addView(Ui.switchRow(a, R.drawable.ic_star, Theme.AMBER, "Suggest locking new apps",
                    "Notification when a new app is installed", Settings.bool(a, Settings.NEW_APP_ALERTS, true),
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, Settings.NEW_APP_ALERTS, on); }
                    }));
            pr.addView(Ui.listRow(a, R.drawable.ic_schedule, Theme.accent, "Schedules & trusted Wi-Fi", "Automation rules", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new SettingsScreens.Automation()); } }));
            l.addView(pr);

            // locked list
            Set<String> locked = AppLockManager.lockedApps(a);
            l.addView(Ui.section(a, "Protected apps (" + locked.size() + ")"));
            LinearLayout lc = Ui.card(a);
            if (locked.isEmpty()) lc.addView(Ui.caption(a, "No apps locked in this profile yet."));
            for (final String p : locked) {
                lc.addView(Ui.listRow(a, R.drawable.ic_lock, Theme.GREEN, AppLabels.label(a, p), p,
                        Ui.chip(a, "Unlock", false, new View.OnClickListener() {
                            @Override public void onClick(View v) { AppLockManager.setLocked(a, p, false); refresh(); }
                        }), null));
            }
            lc.addView(Ui.secondary(a, "Add apps", new View.OnClickListener() {
                @Override public void onClick(View v) { a.setRoot(new InstalledApps()); }
            }));
            l.addView(lc);

            // trusted
            final Set<String> trusted = AppLockManager.trustedApps(a);
            l.addView(Ui.section(a, "Trusted apps (never locked)"));
            LinearLayout tc = Ui.card(a);
            tc.addView(Ui.caption(a, "Trusted apps are excluded from \"Lock all\" and suggestions."));
            for (final String p : trusted) {
                tc.addView(Ui.listRow(a, R.drawable.ic_verified, Theme.accent, AppLabels.label(a, p), null,
                        Ui.chip(a, "Remove", false, new View.OnClickListener() {
                            @Override public void onClick(View v) { AppLockManager.setTrusted(a, p, false); refresh(); }
                        }), null));
            }
            tc.addView(Ui.secondary(a, "Add trusted app", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    final List<AppCatalog.App> apps = AppCatalog.launchable(a, false);
                    String[] names = new String[apps.size()];
                    for (int i = 0; i < names.length; i++) names[i] = apps.get(i).label;
                    Dialogs.choice(a, "Trusted app", names, -1, new Dialogs.Choice() {
                        @Override public void onChoice(int i) { AppLockManager.setTrusted(a, apps.get(i).pkg, true); refresh(); }
                    });
                }
            }));
            l.addView(tc);
            return l;
        }
    }

    static View center(MainActivity a, View v) {
        LinearLayout l = Ui.col(a);
        l.setGravity(Gravity.CENTER);
        l.addView(v);
        return l;
    }
}
