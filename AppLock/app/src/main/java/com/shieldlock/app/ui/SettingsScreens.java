package com.shieldlock.app.ui;

import android.Manifest;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;

import com.shieldlock.app.R;
import com.shieldlock.app.core.AppLockManager;
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.Backup;
import com.shieldlock.app.core.BuildInfo;
import com.shieldlock.app.core.CryptoCore;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.Keystore;
import com.shieldlock.app.core.Policies;
import com.shieldlock.app.core.SecureStore;
import com.shieldlock.app.core.Settings;
import com.shieldlock.app.core.Vault;
import com.shieldlock.app.service.CheckupJobService;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.shieldlock.app.ui.Theme.dp;

public final class SettingsScreens {
    private SettingsScreens() {}

    static String duration(long ms) {
        if (ms < 60_000) return (ms / 1000) + " seconds";
        if (ms < 3_600_000) return (ms / 60_000) + " minute" + (ms == 60_000 ? "" : "s");
        return (ms / 3_600_000) + " hour" + (ms == 3_600_000 ? "" : "s");
    }

    /** Shared by Settings and Privacy. */
    static View vaultAutoLockRow(final MainActivity a) {
        final long[] opts = {30_000L, 60_000L, 300_000L, 900_000L};
        return Ui.listRow(a, R.drawable.ic_vault, Theme.PURPLE, "Vault auto-lock", "After " + duration(Settings.vaultAutoLock(a)) + " of inactivity", null,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Dialogs.choice(a, "Lock vault after", new String[]{"30 seconds", "1 minute", "5 minutes", "15 minutes"}, -1,
                                new Dialogs.Choice() {
                                    @Override public void onChoice(int i) { Settings.set(a, Settings.VAULT_AUTOLOCK_MS, opts[i]); a.rebuild(); }
                                });
                    }
                });
    }

    private static CompoundButton.OnCheckedChangeListener flag(final MainActivity a, final String key) {
        return new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, key, on); }
        };
    }

    // ================================================================== Main settings

    public static final class Main extends Screen {
        @Override public String title() { return "Settings"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            boolean pin = Auth.PIN.equals(Auth.type(a));

            l.addView(Ui.section(a, "Lock"));
            LinearLayout lc = Ui.card(a);
            lc.addView(Ui.listRow(a, R.drawable.ic_key, Theme.accent, "Change lock", "Current: " + Auth.typeName(a)
                    + (pin ? " (" + Auth.pinLength(a) + " digits)" : ""), null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    OnboardingScreens.requireConfirm(a, new Runnable() { @Override public void run() { go(new OnboardingScreens.ChooseLock()); } });
                }
            }));
            lc.addView(Ui.listRow(a, R.drawable.ic_fingerprint, Theme.accent, "Fingerprint & face", Settings.bool(a, Settings.BIOMETRIC, false) ? "On" : "Off",
                    null, new View.OnClickListener() { @Override public void onClick(View v) { go(new OnboardingScreens.BiometricSetup(false)); } }));
            if (pin) lc.addView(Ui.switchRow(a, R.drawable.ic_keypad, Theme.accent, "Random keypad", "Shuffles digits on every attempt",
                    Settings.bool(a, Settings.RANDOM_KEYPAD, false), flag(a, Settings.RANDOM_KEYPAD)));
            if (Auth.PATTERN.equals(Auth.type(a))) lc.addView(Ui.switchRow(a, R.drawable.ic_pattern, Theme.accent, "Invisible pattern",
                    "Don't draw the pattern lines", Settings.bool(a, Settings.INVISIBLE_PATTERN, false), flag(a, Settings.INVISIBLE_PATTERN)));
            lc.addView(Ui.listRow(a, R.drawable.ic_vault, Theme.PURPLE, "Separate vault PIN",
                    Auth.hasSecondary(a, "vault_hash") ? "Set — the vault uses its own PIN" : "Off — vault uses your main lock", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { EmergencyScreen.managePin(a, OnboardingScreens.VAULT); } }));
            lc.addView(Ui.listRow(a, R.drawable.ic_eye, Theme.PURPLE, "Decoy PIN",
                    !pin ? "Requires a PIN main lock" : Auth.hasSecondary(a, "decoy_hash") ? "Set — opens a separate fake space" : "Not set",
                    null, !pin ? null : new View.OnClickListener() { @Override public void onClick(View v) { EmergencyScreen.managePin(a, OnboardingScreens.DECOY); } }));
            lc.addView(Ui.listRow(a, R.drawable.ic_emergency, Theme.RED, "Emergency & recovery PINs", "Manage on the Emergency screen", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new EmergencyScreen()); } }));
            lc.addView(Ui.listRow(a, R.drawable.ic_help, Theme.accent, "Recovery code", Auth.hasRecoveryCode(a) ? "Set (one-time use)" : "Not set", null,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            OnboardingScreens.requireConfirm(a, new Runnable() { @Override public void run() { go(new OnboardingScreens.RecoveryCode(false)); } });
                        }
                    }));
            l.addView(lc);

            l.addView(Ui.section(a, "App lock behaviour"));
            LinearLayout bc = Ui.card(a);
            bc.addView(Ui.listRow(a, R.drawable.ic_tune, Theme.accent, "Relock, profiles & trusted apps", null, null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new AppScreens.LockManagement()); } }));
            bc.addView(Ui.listRow(a, R.drawable.ic_schedule, Theme.accent, "Automation", "Schedules, trusted Wi-Fi, daily checkup", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new Automation()); } }));
            bc.addView(Ui.switchRow(a, R.drawable.ic_bolt, Theme.accent, "Haptic feedback", null, Settings.bool(a, Settings.HAPTICS, true), flag(a, Settings.HAPTICS)));
            bc.addView(Ui.switchRow(a, R.drawable.ic_bolt, Theme.accent, "Keypad sounds", null, Settings.bool(a, Settings.SOUNDS, false), flag(a, Settings.SOUNDS)));
            l.addView(bc);

            l.addView(Ui.section(a, "Appearance"));
            LinearLayout ac = Ui.card(a);
            final String[] themes = {"dark", "light", "amoled", "system"};
            final String[] themeNames = {"Dark", "Light", "AMOLED black", "Follow system"};
            String cur = Settings.str(a, Settings.THEME, "dark");
            int ti = 0;
            for (int i = 0; i < themes.length; i++) if (themes[i].equals(cur)) ti = i;
            ac.addView(Ui.listRow(a, R.drawable.ic_theme, Theme.accent, "Theme", themeNames[ti], null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.choice(a, "Theme", themeNames, -1, new Dialogs.Choice() {
                        @Override public void onChoice(int i) { Settings.set(a, Settings.THEME, themes[i]); a.rebuild(); a.applySecureFlag(); }
                    });
                }
            }));
            int acc = Math.max(0, Math.min(Theme.ACCENTS.length - 1, Settings.integer(a, Settings.ACCENT, 0)));
            ac.addView(Ui.listRow(a, R.drawable.ic_star, Theme.accent, "Accent colour", Theme.ACCENT_NAMES[acc], null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.choice(a, "Accent colour", Theme.ACCENT_NAMES, -1, new Dialogs.Choice() {
                        @Override public void onChoice(int i) { Settings.set(a, Settings.ACCENT, i); a.rebuild(); }
                    });
                }
            }));
            ac.addView(Ui.switchRow(a, R.drawable.ic_edit, Theme.accent, "Larger text", null, Settings.bool(a, Settings.LARGE_TEXT, false),
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, Settings.LARGE_TEXT, on); a.rebuild(); }
                    }));
            ac.addView(Ui.switchRow(a, R.drawable.ic_tune, Theme.accent, "Reduce motion", "Turns off pulsing and animated effects",
                    Settings.bool(a, Settings.REDUCE_MOTION, false), new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, Settings.REDUCE_MOTION, on); a.rebuild(); }
                    }));
            ac.addView(Ui.caption(a, "Language: English only in this version."));
            l.addView(ac);

            l.addView(Ui.section(a, "Privacy & security"));
            LinearLayout pc = Ui.card(a);
            pc.addView(Ui.listRow(a, R.drawable.ic_eye, Theme.PURPLE, "Privacy", "Screenshots, notifications, clipboard", null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new SecurityScreens.Privacy()); } }));
            pc.addView(Ui.listRow(a, R.drawable.ic_camera, Theme.AMBER, "Intruder detection", null, null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new SecurityScreens.Intruder()); } }));
            pc.addView(Ui.listRow(a, R.drawable.ic_shield, Theme.GREEN, "Protection status", null, null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new SecurityScreens.Protection()); } }));
            pc.addView(Ui.listRow(a, R.drawable.ic_check, Theme.accent, "Permissions", null, null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); } }));
            l.addView(pc);

            l.addView(Ui.section(a, "Data"));
            LinearLayout dc = Ui.card(a);
            dc.addView(Ui.listRow(a, R.drawable.ic_backup, Theme.accent, "Encrypted backup & restore",
                    "Last backup: " + (Settings.lng(a, "last_backup", 0) == 0 ? "never" : Ui.ago(Settings.lng(a, "last_backup", 0))), null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new BackupRestore()); } }));
            dc.addView(Ui.listRow(a, R.drawable.ic_delete, Theme.RED, "Erase all ShieldLock data", "Lock, settings, vault, notes, passwords, history", null,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Dialogs.confirm(a, "Erase everything?", "All ShieldLock data on this phone will be permanently deleted, including the vault. Make an encrypted backup first if you need it.",
                                    "Continue", new Runnable() {
                                        @Override public void run() {
                                            OnboardingScreens.requireConfirm(a, new Runnable() { @Override public void run() { eraseAll(a); } });
                                        }
                                    });
                        }
                    }));
            l.addView(dc);
            l.addView(Ui.listRow(a, R.drawable.ic_info, Theme.textDim, "About ShieldLock", "Version " + BuildInfo.VERSION_NAME, null,
                    new View.OnClickListener() { @Override public void onClick(View v) { go(new About()); } }));
            return l;
        }
    }

    static void eraseAll(MainActivity a) {
        Vault.lockNow();
        Vault.cleanupTemp(a);
        deleteTree(a.getFilesDir());
        SecureStore.clearCache();
        Keystore.deleteAll();
        AppLockManager.clearSessions();
        MainActivity.decoy = false;
        Ui.toast(a, "All ShieldLock data erased");
        a.restartFlow();
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) {
            if (k.isDirectory()) deleteTree(k);
            //noinspection ResultOfMethodCallIgnored
            k.delete();
        }
    }

    // ================================================================== Backup & restore

    public static final class BackupRestore extends Screen {
        private static final int REQ_EXPORT = 61, REQ_RESTORE = 62;
        private char[] pending;
        private String status;

        @Override public String title() { return "Backup & restore"; }

        @Override public void onHidden() { CryptoCore.wipe(pending); pending = null; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            LinearLayout c = Ui.card(a);
            c.addView(Ui.iconBadge(a, R.drawable.ic_backup, Theme.accent, 44));
            c.addView(Ui.margin(Ui.h2(a, "Encrypted backup file"), 0, 10, 0, 0));
            c.addView(Ui.body(a, "Saves settings, locked apps, history, notes, passwords and vault files into one file encrypted with a password you choose "
                    + "(AES-256-GCM, PBKDF2-SHA256, " + CryptoCore.BACKUP_ITERATIONS + " iterations). Save it anywhere — Drive, a USB stick, a computer. "
                    + "Without the password nobody, including us, can open it."));
            long last = Settings.lng(a, "last_backup", 0);
            c.addView(Ui.caption(a, "Last backup: " + (last == 0 ? "never" : Ui.time(last))));
            if (status != null) c.addView(Ui.margin(Ui.text(a, status, 14, Theme.GREEN, Ui.MEDIUM), 0, 8, 0, 0));
            l.addView(c);
            l.addView(Ui.primary(a, "Create backup", new View.OnClickListener() {
                @Override public void onClick(View v) { askPassword(true); }
            }));
            l.addView(Ui.secondary(a, "Restore from backup", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.confirm(a, "Restore backup?", "Restoring replaces the current lock, settings and vault index with the backup's contents. Vault files in the backup are added.",
                            "Choose file", new Runnable() {
                                @Override public void run() {
                                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                                    a.startActivityForResult(i, REQ_RESTORE);
                                }
                            });
                }
            }));
            l.addView(Ui.caption(a, "Android cloud backup is disabled for ShieldLock on purpose: Keystore keys never leave the phone, so only this password-protected file can move your data to a new phone."));
            return l;
        }

        private void askPassword(final boolean export) {
            LinearLayout v = Ui.col(a);
            v.setPadding(dp(20), dp(8), dp(20), 0);
            final EditText p1 = Ui.input(a, "Backup password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            final EditText p2 = Ui.input(a, "Repeat password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            v.addView(p1);
            if (export) {
                v.addView(Ui.margin(p2, 0, 8, 0, 0));
                v.addView(Ui.caption(a, "At least 8 characters. Write it down — it cannot be recovered."));
            }
            Dialogs.view(a, export ? "Protect backup" : "Backup password", v, "Continue", new Runnable() {
                @Override public void run() {
                    String s1 = p1.getText().toString();
                    if (export) {
                        if (s1.length() < 8) { Ui.toast(a, "Use at least 8 characters"); return; }
                        if (!s1.equals(p2.getText().toString())) { Ui.toast(a, "Passwords don't match"); return; }
                        pending = s1.toCharArray();
                        String name = "shieldlock-backup-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(new java.util.Date()) + ".slbk";
                        a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name), REQ_EXPORT);
                    } else {
                        pending = s1.toCharArray();
                        runRestore();
                    }
                    p1.setText(""); p2.setText("");
                }
            });
        }

        private Uri restoreUri;

        @Override public void onActivityResult(int req, int res, Intent data) {
            if (res != Activity.RESULT_OK || data == null || data.getData() == null) { CryptoCore.wipe(pending); pending = null; return; }
            final Uri uri = data.getData();
            if (req == REQ_EXPORT && pending != null) {
                final char[] pw = pending;
                pending = null;
                status = "Creating backup…";
                refresh();
                a.work(new MainActivity.Bg<Backup.Summary>() {
                    @Override public Backup.Summary run() throws Exception {
                        try { return Backup.export(a, uri, pw); } finally { CryptoCore.wipe(pw); }
                    }
                }, new MainActivity.Done<Backup.Summary>() {
                    @Override public void done(Backup.Summary s, Exception e) {
                        status = s != null ? "Backup saved: " + s.stores + " data sets, " + s.files + " vault files, " + Ui.bytes(s.bytes)
                                : "Backup failed: " + (e == null ? "unknown error" : e.getMessage());
                        refresh();
                    }
                });
            } else if (req == REQ_RESTORE) {
                restoreUri = uri;
                askPassword(false);
            }
        }

        private void runRestore() {
            final char[] pw = pending;
            pending = null;
            final Uri uri = restoreUri;
            if (uri == null || pw == null) return;
            status = "Restoring…";
            refresh();
            a.work(new MainActivity.Bg<Backup.Summary>() {
                @Override public Backup.Summary run() throws Exception {
                    try { return Backup.restore(a, uri, pw); } finally { CryptoCore.wipe(pw); }
                }
            }, new MainActivity.Done<Backup.Summary>() {
                @Override public void done(Backup.Summary s, Exception e) {
                    if (s == null) {
                        status = e instanceof SecurityException ? "Wrong password or the file was modified." : "Restore failed: " + (e == null ? "" : e.getMessage());
                        refresh();
                        return;
                    }
                    Ui.toast(a, "Restored " + s.files + " vault files. Unlock with the backup's lock.");
                    a.restartFlow();
                }
            });
        }
    }

    // ================================================================== Automation

    public static final class Automation extends Screen {
        private static final int REQ_LOC = 71;

        @Override public String title() { return "Automation"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);

            l.addView(Ui.section(a, "Lock schedule"));
            LinearLayout sc = Ui.card(a);
            final boolean on = Settings.bool(a, Settings.SCHEDULE_ENABLED, false);
            sc.addView(Ui.switchRow(a, R.drawable.ic_schedule, Theme.accent, "Lock only during scheduled times",
                    "Outside these windows locked apps open without a PIN (emergency mode always locks)", on,
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, final boolean v) {
                            if (v) { Settings.set(a, Settings.SCHEDULE_ENABLED, true); refresh(); return; }
                            Settings.set(a, Settings.SCHEDULE_ENABLED, false);
                            refresh();
                        }
                    }));
            final List<Policies.Schedule> list = AppLockManager.schedules(a);
            if (on) {
                for (int i = 0; i < list.size(); i++) {
                    final int idx = i;
                    sc.addView(Ui.listRow(a, R.drawable.ic_history, Theme.accent, list.get(i).describe(), null,
                            Ui.chip(a, "Remove", false, new View.OnClickListener() {
                                @Override public void onClick(View v) { list.remove(idx); AppLockManager.saveSchedules(a, list); refresh(); }
                            }), null));
                }
                if (list.isEmpty()) sc.addView(Ui.caption(a, "No windows yet — apps stay locked all the time until you add one."));
                sc.addView(Ui.secondary(a, "Add time window", new View.OnClickListener() {
                    @Override public void onClick(View v) { addSchedule(list); }
                }));
                sc.addView(Ui.caption(a, AppLockManager.scheduleAllows(a) ? "Right now: locking is ACTIVE." : "Right now: outside all windows — apps open freely."));
            }
            l.addView(sc);

            l.addView(Ui.section(a, "Trusted Wi-Fi"));
            LinearLayout wc = Ui.card(a);
            boolean wifiOn = Settings.bool(a, Settings.TRUSTED_WIFI_ENABLED, false);
            wc.addView(Ui.switchRow(a, R.drawable.ic_wifi, Theme.accent, "Unlock on trusted Wi-Fi",
                    "Locked apps open without a PIN while connected to a network you trust (e.g. home). Uses the network name only.", wifiOn,
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean v) {
                            if (!v) { Settings.set(a, Settings.TRUSTED_WIFI_ENABLED, false); refresh(); return; }
                            if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                                b.setChecked(false);
                                Dialogs.confirm(a, "Location permission needed", "Android only tells apps the Wi-Fi name if they have location permission. ShieldLock uses it only to read the network name and never records your location for this feature.",
                                        "Allow", new Runnable() {
                                            @Override public void run() { a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOC); }
                                        });
                                return;
                            }
                            OnboardingScreens.requireConfirm(a, new Runnable() {
                                @Override public void run() { Settings.set(a, Settings.TRUSTED_WIFI_ENABLED, true); }
                            });
                        }
                    }));
            if (wifiOn) {
                final Set<String> nets = new HashSet<>(AppLockManager.trustedWifi(a));
                for (final String n : nets) {
                    wc.addView(Ui.listRow(a, R.drawable.ic_wifi, Theme.GREEN, n, null, Ui.chip(a, "Remove", false, new View.OnClickListener() {
                        @Override public void onClick(View v) { nets.remove(n); AppLockManager.setTrustedWifi(a, nets); refresh(); }
                    }), null));
                }
                final String cur = AppLockManager.currentSsid(a);
                if (cur != null && !nets.contains(cur)) wc.addView(Ui.secondary(a, "Trust \"" + cur + "\"", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        OnboardingScreens.requireConfirm(a, new Runnable() {
                            @Override public void run() { nets.add(cur); AppLockManager.setTrustedWifi(a, nets); }
                        });
                    }
                }));
                if (cur == null) wc.addView(Ui.caption(a, "Not connected to Wi-Fi (or the name is unavailable)."));
                wc.addView(Ui.caption(a, "Note: anyone can create a Wi-Fi network with the same name. Use this only for convenience, not for high-security apps. Emergency mode ignores trusted Wi-Fi."));
            }
            l.addView(wc);

            l.addView(Ui.section(a, "Automatic tasks"));
            LinearLayout tc = Ui.card(a);
            tc.addView(Ui.switchRow(a, R.drawable.ic_radar, Theme.accent, "Daily security checkup",
                    "Re-checks protection, signature, SIM and permissions once a day and alerts on problems. Last run: "
                            + (Settings.lng(a, "last_checkup", 0) == 0 ? "never" : Ui.ago(Settings.lng(a, "last_checkup", 0))),
                    Settings.bool(a, Settings.DAILY_CHECKUP, true), new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean v) { Settings.set(a, Settings.DAILY_CHECKUP, v); CheckupJobService.schedule(a); }
                    }));
            tc.addView(Ui.switchRow(a, R.drawable.ic_add, Theme.accent, "Ask to lock newly installed apps", null,
                    Settings.bool(a, Settings.NEW_APP_ALERTS, true), flag(a, Settings.NEW_APP_ALERTS)));
            tc.addView(vaultAutoLockRow(a));
            final int[] em = {0, 3, 5, 10};
            int ae = Settings.autoEmergencyAfter(a);
            tc.addView(Ui.listRow(a, R.drawable.ic_emergency, Theme.RED, "Auto emergency lock",
                    ae == 0 ? "Off" : "After " + ae + " wrong attempts in a row", null, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Dialogs.choice(a, "Activate emergency lock after", new String[]{"Off", "3 wrong attempts", "5 wrong attempts", "10 wrong attempts"}, -1,
                                    new Dialogs.Choice() { @Override public void onChoice(int i) { Settings.set(a, Settings.AUTO_EMERGENCY_AFTER, em[i]); refresh(); } });
                        }
                    }));
            l.addView(tc);
            l.addView(Ui.caption(a, "Not available: trusted Bluetooth devices and GPS-area rules (they would need background location and Bluetooth permissions; trusted Wi-Fi covers the common \"at home\" case)."));
            return l;
        }

        private void addSchedule(final List<Policies.Schedule> list) {
            LinearLayout v = Ui.col(a);
            v.setPadding(dp(20), dp(8), dp(20), 0);
            final String[] dn = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
            final CheckBox[] days = new CheckBox[7];
            LinearLayout r1 = Ui.row(a), r2 = Ui.row(a);
            for (int i = 0; i < 7; i++) {
                days[i] = new CheckBox(a);
                days[i].setText(dn[i]);
                days[i].setTextColor(Theme.text);
                days[i].setChecked(i >= 1 && i <= 5);
                (i < 4 ? r1 : r2).addView(days[i]);
            }
            v.addView(r1);
            v.addView(r2);
            final int[] times = {9 * 60, 18 * 60};
            final TextView from = Ui.title(a, ""), to = Ui.title(a, "");
            final Runnable upd = new Runnable() {
                @Override public void run() {
                    from.setText("From  " + Policies.Schedule.hm(times[0]));
                    to.setText("To  " + Policies.Schedule.hm(times[1]) + (times[1] < times[0] ? " (next day)" : ""));
                }
            };
            upd.run();
            for (int k = 0; k < 2; k++) {
                final int idx = k;
                final TextView t = k == 0 ? from : to;
                t.setPadding(0, dp(12), 0, dp(12));
                t.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View x) {
                        new TimePickerDialog(a, new TimePickerDialog.OnTimeSetListener() {
                            @Override public void onTimeSet(TimePicker p, int h, int m) { times[idx] = h * 60 + m; upd.run(); }
                        }, times[idx] / 60, times[idx] % 60, true).show();
                    }
                });
                v.addView(t);
            }
            v.addView(Ui.caption(a, "Same start and end time = the whole day."));
            Dialogs.view(a, "Lock window", v, "Add", new Runnable() {
                @Override public void run() {
                    int mask = 0;
                    for (int i = 0; i < 7; i++) if (days[i].isChecked()) mask |= 1 << i;
                    if (mask == 0) { Ui.toast(a, "Pick at least one day"); return; }
                    list.add(new Policies.Schedule(mask, times[0], times[1]));
                    AppLockManager.saveSchedules(a, list);
                    EventLog.add(a, EventLog.CONFIG_CHANGED, "Lock schedule changed");
                    refresh();
                }
            });
        }

        @Override public void onPermissionResult(int req, boolean granted) {
            if (req == REQ_LOC && !granted) Ui.toast(a, "Location permission not granted — trusted Wi-Fi stays off");
            refresh();
        }
    }

    // ================================================================== About

    public static final class About extends Screen {
        private String apkHash;

        @Override public String title() { return "About"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            LinearLayout c = Ui.card(a);
            c.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            Views.ShieldView sv = new Views.ShieldView(a);
            sv.setState(0);
            c.addView(sv, Ui.lp(dp(96), dp(96)));
            for (TextView tv : new TextView[]{Ui.h2(a, "ShieldLock"),
                    Ui.caption(a, "App lock & mobile security · version " + BuildInfo.VERSION_NAME + " (" + BuildInfo.VERSION_CODE + ")"),
                    Ui.caption(a, "Build: " + BuildInfo.BUILD_TYPE + (BuildInfo.BUILD_TIME.isEmpty() ? "" : " · " + BuildInfo.BUILD_TIME)),
                    Ui.margin(Ui.body(a, "Every feature is included. No ads, no accounts, no subscriptions, no tracking and no internet access."), 0, 8, 0, 0)}) {
                tv.setGravity(android.view.Gravity.CENTER);
                c.addView(tv, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
            l.addView(c);

            l.addView(Ui.section(a, "Verify this app"));
            LinearLayout vc = Ui.card(a);
            List<String> certs = DeviceSecurity.signingCertDigests(a, a.getPackageName());
            vc.addView(Ui.title(a, "Signing certificate SHA-256"));
            TextView ct = Ui.text(a, certs.isEmpty() ? "unavailable" : certs.get(certs.size() - 1), 11, Theme.textDim, Ui.MONO);
            ct.setTextIsSelectable(true);
            vc.addView(ct);
            vc.addView(Ui.space(a, 8));
            vc.addView(Ui.title(a, "APK SHA-256"));
            final TextView ht = Ui.text(a, apkHash == null ? "Computing…" : apkHash, 11, Theme.textDim, Ui.MONO);
            ht.setTextIsSelectable(true);
            vc.addView(ht);
            vc.addView(Ui.caption(a, "Compare with the SHA-256 shown on the download page / SHA256SUMS.txt."));
            String sig = DeviceSecurity.signatureProblem(a);
            vc.addView(Ui.listRow(a, sig == null ? R.drawable.ic_verified : R.drawable.ic_warning, sig == null ? Theme.GREEN : Theme.RED,
                    sig == null ? "Signature check passed" : "Signature warning", sig, null, null));
            l.addView(vc);
            if (apkHash == null) a.work(new MainActivity.Bg<String>() {
                @Override public String run() { return DeviceSecurity.apkSha256(a); }
            }, new MainActivity.Done<String>() {
                @Override public void done(String r, Exception e) { apkHash = r == null ? "unavailable" : r; ht.setText(apkHash); }
            });

            l.addView(Ui.section(a, "Security design"));
            LinearLayout sd = Ui.card(a);
            sd.addView(Ui.body(a, "• PIN, pattern and password are stored only as salted PBKDF2-SHA256 hashes (" + CryptoCore.PBKDF2_ITERATIONS + " iterations).\n"
                    + "• Settings, history, vault, notes and passwords are encrypted with AES-256-GCM using keys kept in Android Keystore ("
                    + Keystore.keyProtection(Keystore.STORE_KEY) + ").\n"
                    + "• Wrong attempts trigger growing cooldowns; counters survive restarts and clock changes.\n"
                    + "• No internet permission, no analytics, cloud backup disabled, screenshots blocked by default."));
            l.addView(sd);

            l.addView(Ui.section(a, "Honest limitations"));
            LinearLayout lim = Ui.card(a);
            lim.addView(Ui.body(a, "• No app can promise 100% protection. A rooted phone, Safe Mode or someone who knows your PIN can get past app-level locks.\n"
                    + "• App locking relies on the accessibility service; if it is turned off, apps are not locked (ShieldLock alerts you).\n"
                    + "• The owner can always uninstall ShieldLock; uninstall protection adds a PIN step and alerts, nothing more (except on device-owner managed phones).\n"
                    + "• The scanner reviews settings and permissions. It is not an antivirus and cannot detect malware.\n"
                    + "• Remote lock/locate uses Google Find My Device, not ShieldLock.\n"
                    + "• Biometric unlock needs Android 9+; decoy and emergency PINs need a PIN main lock."));
            l.addView(lim);
            l.addView(Ui.caption(a, "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") · " + Build.MANUFACTURER + " " + Build.MODEL));
            return l;
        }
    }
}
