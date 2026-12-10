package com.shieldlock.app.ui;

import android.Manifest;
import android.app.admin.DevicePolicyManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings.Secure;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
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
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.BuildInfo;
import com.shieldlock.app.core.CryptoCore;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.IntruderCamera;
import com.shieldlock.app.core.Policies;
import com.shieldlock.app.core.Settings;
import com.shieldlock.app.core.SimMonitor;
import com.shieldlock.app.core.TrustedContacts;
import com.shieldlock.app.service.CheckupJobService;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static com.shieldlock.app.ui.Theme.dp;

public final class SecurityScreens {
    private SecurityScreens() {}

    static int eventIcon(String type) {
        switch (type) {
            case EventLog.UNLOCK_FAILED: case EventLog.DEVICE_UNLOCK_FAILED: case EventLog.LOCKOUT: return R.drawable.ic_warning;
            case EventLog.INTRUDER_PHOTO: return R.drawable.ic_camera;
            case EventLog.EMERGENCY_ON: case EventLog.EMERGENCY_OFF: case EventLog.THEFT_MODE: return R.drawable.ic_emergency;
            case EventLog.SIM_CHANGED: return R.drawable.ic_sim;
            case EventLog.BACKUP: case EventLog.RESTORE: return R.drawable.ic_backup;
            case EventLog.TAMPER: return R.drawable.ic_bug;
            case EventLog.PROTECTION_OFF: case EventLog.PROTECTION_ON: case EventLog.ADMIN_DISABLED: case EventLog.ADMIN_ENABLED:
            case EventLog.ADMIN_DISABLE_REQUEST: case EventLog.UNINSTALL_ATTEMPT: return R.drawable.ic_shield;
            case EventLog.CHECKUP: return R.drawable.ic_radar;
            default: return R.drawable.ic_info;
        }
    }

    static View eventRow(MainActivity a, EventLog.Event e) {
        return Ui.listRow(a, eventIcon(e.type), Theme.severity(e.severity()), e.message, Ui.ago(e.time) + " · " + Ui.time(e.time), null, null);
    }

    // ================================================================== Intruder detection

    public static final class Intruder extends Screen {
        private static final int REQ_CAM = 31;

        @Override public String title() { return "Intruder detection"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            long now = System.currentTimeMillis();
            Calendar day = Calendar.getInstance();
            day.set(Calendar.HOUR_OF_DAY, 0); day.set(Calendar.MINUTE, 0); day.set(Calendar.SECOND, 0);
            int today = EventLog.countSince(a, EventLog.UNLOCK_FAILED, day.getTimeInMillis());
            int week = EventLog.countSince(a, EventLog.UNLOCK_FAILED, now - 7L * 86_400_000L);
            int dev = EventLog.countSince(a, EventLog.DEVICE_UNLOCK_FAILED, now - 7L * 86_400_000L);
            l.addView(Ui.pair(a, Ui.stat(a, String.valueOf(today), "Wrong attempts today", R.drawable.ic_warning, today > 0 ? Theme.RED : Theme.GREEN),
                    Ui.stat(a, String.valueOf(week), "Last 7 days", R.drawable.ic_history, Theme.accent)));
            long wait = Auth.lockedForMs(a);
            l.addView(Ui.pair(a, Ui.stat(a, String.valueOf(Auth.failures(a)), "Current failed streak", R.drawable.ic_bolt, Theme.AMBER),
                    Ui.stat(a, wait > 0 ? (wait / 1000 + 1) + " s" : "None", "Active cooldown", R.drawable.ic_schedule, wait > 0 ? Theme.RED : Theme.GREEN)));

            // suspicious bursts: >= 3 failures within 10 minutes
            List<EventLog.Event> fails = EventLog.ofTypes(a, EventLog.UNLOCK_FAILED, EventLog.DEVICE_UNLOCK_FAILED);
            int bursts = 0;
            for (int i = 0; i + 2 < fails.size(); i++) {
                if (fails.get(i).time - fails.get(i + 2).time < 10 * 60_000L) { bursts++; i += 2; }
            }
            if (bursts > 0) {
                l.addView(Ui.banner(a, Theme.RED, R.drawable.ic_warning, "Suspicious access detected",
                        bursts + " burst(s) of 3+ wrong attempts within 10 minutes. Consider changing your lock and enabling Intruder photo.", null, null));
            }

            l.addView(Ui.section(a, "Settings"));
            LinearLayout sc = Ui.card(a);
            boolean camOn = Settings.bool(a, Settings.INTRUDER_PHOTO, false);
            sc.addView(Ui.switchRow(a, R.drawable.ic_camera, Theme.AMBER, "Intruder photo",
                    "Takes ONE front-camera photo after repeated wrong attempts, only while the lock screen is showing. A notice is shown on the lock screen and Android shows its camera indicator. Photos stay encrypted on this phone.",
                    camOn, new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                            if (!on) { Settings.set(a, Settings.INTRUDER_PHOTO, false); return; }
                            if (a.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                Settings.set(a, Settings.INTRUDER_PHOTO, true);
                            } else {
                                b.setChecked(false);
                                a.requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
                            }
                        }
                    }));
            final int[] th = {1, 2, 3, 5};
            sc.addView(Ui.listRow(a, R.drawable.ic_tune, Theme.accent, "Trigger after", Settings.intruderThreshold(a) + " wrong attempt(s)", null,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Dialogs.choice(a, "Trigger after", new String[]{"1 attempt", "2 attempts", "3 attempts", "5 attempts"}, -1,
                                    new Dialogs.Choice() { @Override public void onChoice(int i) { Settings.set(a, Settings.INTRUDER_THRESHOLD, th[i]); refresh(); } });
                        }
                    }));
            sc.addView(Ui.switchRow(a, R.drawable.ic_warning, Theme.RED, "Break-in alerts", "Notification after repeated wrong attempts",
                    Settings.bool(a, Settings.BREAK_IN_ALERTS, true), new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, Settings.BREAK_IN_ALERTS, on); }
                    }));
            sc.addView(Ui.caption(a, "Brute-force protection: after 4 wrong attempts a 30-second cooldown starts and doubles with every further mistake (max 30 minutes). Counters are stored encrypted and survive restarts."));
            sc.addView(Ui.listRow(a, R.drawable.ic_shield, DeviceSecurity.adminActive(a) ? Theme.GREEN : Theme.textFaint,
                    "Device screen-lock failures", DeviceSecurity.adminActive(a) ? dev + " in the last 7 days" : "Enable device admin to count these",
                    null, DeviceSecurity.adminActive(a) ? null : new View.OnClickListener() {
                        @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); }
                    }));
            l.addView(sc);

            // photos
            List<EventLog.Event> photos = EventLog.ofTypes(a, EventLog.INTRUDER_PHOTO);
            l.addView(Ui.section(a, "Intruder photos (" + photos.size() + ")"));
            LinearLayout pc = Ui.card(a);
            if (photos.isEmpty()) pc.addView(Ui.caption(a, "No intruder photos."));
            for (final EventLog.Event e : photos) {
                if (e.photo == null) continue;
                LinearLayout r = Ui.row(a);
                r.setPadding(0, dp(6), 0, dp(6));
                final ImageView iv = new ImageView(a);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(Ui.round(Theme.surface2, 12));
                iv.setClipToOutline(true);
                r.addView(iv, Ui.lp(dp(72), dp(72)));
                loadPhoto(e.photo, iv, 200);
                LinearLayout t = Ui.col(a);
                t.setPadding(dp(12), 0, 0, 0);
                t.addView(Ui.title(a, e.pkg != null ? AppLabels.label(a, e.pkg) : "ShieldLock"));
                t.addView(Ui.caption(a, Ui.time(e.time)));
                r.addView(t, Ui.weight(1));
                r.addView(Ui.chip(a, "Delete", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Dialogs.confirm(a, "Delete photo?", "The encrypted photo file will be deleted.", "Delete", new Runnable() {
                            @Override public void run() { IntruderCamera.delete(a, e.photo); refresh(); }
                        });
                    }
                }));
                r.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ImageView big = new ImageView(a);
                        big.setAdjustViewBounds(true);
                        loadPhoto(e.photo, big, 1200);
                        Dialogs.view(a, "Intruder photo", big, null, null);
                    }
                });
                pc.addView(r);
            }
            l.addView(pc);

            // history
            List<EventLog.Event> hist = EventLog.ofTypes(a, EventLog.UNLOCK_FAILED, EventLog.LOCKOUT, EventLog.DEVICE_UNLOCK_FAILED, EventLog.DECOY_USED);
            l.addView(Ui.section(a, "Failed unlock history"));
            LinearLayout hc = Ui.card(a);
            if (hist.isEmpty()) hc.addView(Ui.caption(a, "No failed attempts recorded."));
            for (int i = 0; i < Math.min(30, hist.size()); i++) hc.addView(eventRow(a, hist.get(i)));
            l.addView(hc);
            return l;
        }

        private void loadPhoto(final String id, final ImageView iv, final int size) {
            a.work(new MainActivity.Bg<Bitmap>() {
                @Override public Bitmap run() throws Exception {
                    try (InputStream in = IntruderCamera.open(a, id)) {
                        byte[] b = CryptoCore.readAll(in);
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = size < 400 ? 4 : 1;
                        Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length, o);
                        CryptoCore.wipe(b);
                        return bm;
                    }
                }
            }, new MainActivity.Done<Bitmap>() {
                @Override public void done(Bitmap r, Exception e) { if (r != null) iv.setImageBitmap(r); }
            });
        }

        @Override public void onPermissionResult(int req, boolean granted) {
            if (req == REQ_CAM && granted) Settings.set(a, Settings.INTRUDER_PHOTO, true);
            if (!granted) Ui.toast(a, "Camera permission not granted — intruder photo stays off");
            refresh();
        }
    }

    // ================================================================== Anti-theft

    public static final class AntiTheft extends Screen {
        private static final int REQ_SMS = 41, REQ_LOC = 42;

        @Override public String title() { return "Anti-theft"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            boolean theft = Emergency.theftModeActive(a);
            LinearLayout hero = Ui.card(a);
            hero.setBackground(Ui.gradient(Theme.alpha(theft ? Theme.RED : Theme.accent, 0.25f), Theme.alpha(Theme.accent2, 0.18f), 24));
            hero.addView(Ui.h2(a, theft ? "Lost-device mode is ON" : "Lost device protection"));
            hero.addView(Ui.body(a, theft
                    ? "Emergency lock is active and every lock screen shows your message. Turn it off from the Emergency screen."
                    : "If your phone is missing: activate lost-device mode (emergency lock + your contact message on every lock screen + optional SMS to trusted contacts)."));
            hero.addView(Ui.space(a, 8));
            if (!theft) hero.addView(Ui.danger(a, "Activate lost-device mode", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.input(a, "Message for the finder", "e.g. Please call +91 98xxxxxx", Settings.str(a, Settings.OWNER_MESSAGE, ""),
                            InputType.TYPE_CLASS_TEXT, new Dialogs.Text() {
                                @Override public void onText(String s) {
                                    Emergency.theftMode(a, s);
                                    com.shieldlock.app.service.EmergencyActions.lockScreenIfAllowed(a);
                                    a.restartFlow();
                                }
                            });
                }
            }));
            else hero.addView(Ui.secondary(a, "Open emergency screen", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new EmergencyScreen()); }
            }));
            l.addView(hero);

            l.addView(Ui.section(a, "Find & remote lock"));
            LinearLayout fc = Ui.card(a);
            fc.addView(Ui.listRow(a, R.drawable.ic_location, Theme.accent, "Google Find My Device",
                    "Locate, ring, remote-lock (\"Secure device\") or erase your phone from another device. Requires your Google account and Find My Device to be on.",
                    null, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            Intent i = a.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.adm");
                            if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/android/find"));
                            a.openExternal(i);
                        }
                    }));
            fc.addView(Ui.caption(a, "ShieldLock has no internet permission, so it cannot receive remote commands itself. For remote lock, use Find My Device's \"Secure device\" — it locks the phone with a message, with your Google account authorizing the request."));
            l.addView(fc);

            l.addView(Ui.section(a, "SIM change alerts"));
            LinearLayout simc = Ui.card(a);
            simc.addView(Ui.switchRow(a, R.drawable.ic_sim, Theme.accent, "Alert on SIM change", "Current: " + SimMonitor.describe(a),
                    Settings.bool(a, Settings.SIM_ALERTS, false), new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                            Settings.set(a, Settings.SIM_ALERTS, on);
                            if (on) SimMonitor.trustCurrent(a);
                        }
                    }));
            simc.addView(Ui.caption(a, "Checks at startup, on SIM events and during the daily checkup. Android 10+ hides SIM serial numbers from apps, so a swap between two SIMs of the same carrier can't be detected."));
            if (Settings.bool(a, Settings.SIM_ALERTS, false)) simc.addView(Ui.ghost(a, "Trust current SIM", new View.OnClickListener() {
                @Override public void onClick(View v) { SimMonitor.trustCurrent(a); Settings.set(a, "sim_alerted_fp", ""); Ui.toast(a, "Current SIM trusted"); }
            }));
            l.addView(simc);

            l.addView(Ui.section(a, "Trusted contacts"));
            LinearLayout cc = Ui.card(a);
            final List<TrustedContacts.Contact> contacts = TrustedContacts.all(a);
            if (contacts.isEmpty()) cc.addView(Ui.caption(a, "No trusted contacts yet."));
            for (int i = 0; i < contacts.size(); i++) {
                final int idx = i;
                cc.addView(Ui.listRow(a, R.drawable.ic_person, Theme.accent, contacts.get(i).name, contacts.get(i).phone,
                        Ui.chip(a, "Remove", false, new View.OnClickListener() {
                            @Override public void onClick(View v) { TrustedContacts.remove(a, idx); refresh(); }
                        }), null));
            }
            cc.addView(Ui.secondary(a, "Add contact", new View.OnClickListener() {
                @Override public void onClick(View v) { addContact(); }
            }));
            boolean sms = Settings.bool(a, Settings.SMS_ALERTS, false);
            cc.addView(Ui.switchRow(a, R.drawable.ic_phone, Theme.AMBER, "Emergency SMS alerts",
                    "Off by default. When on, ShieldLock sends an SMS to these contacts on emergency lock, SIM change and repeated screen-unlock failures (max one every 10 min). Carrier charges may apply.",
                    sms && TrustedContacts.canSendSms(a), new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                            if (!on) { Settings.set(a, Settings.SMS_ALERTS, false); return; }
                            if (a.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) Settings.set(a, Settings.SMS_ALERTS, true);
                            else { b.setChecked(false); a.requestPermissions(new String[]{Manifest.permission.SEND_SMS}, REQ_SMS); }
                        }
                    }));
            if (sms) {
                cc.addView(Ui.switchRow(a, R.drawable.ic_location, Theme.AMBER, "Include last known location",
                        "Optional location sharing in alert SMS (needs location permission)",
                        Settings.bool(a, Settings.SMS_INCLUDE_LOCATION, false), new CompoundButton.OnCheckedChangeListener() {
                            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                                if (!on) { Settings.set(a, Settings.SMS_INCLUDE_LOCATION, false); return; }
                                if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) Settings.set(a, Settings.SMS_INCLUDE_LOCATION, true);
                                else { b.setChecked(false); a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOC); }
                            }
                        }));
                cc.addView(Ui.ghost(a, "Send test message", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Dialogs.confirm(a, "Send test SMS?", "A test message will be sent to " + contacts.size() + " contact(s).", "Send", new Runnable() {
                            @Override public void run() {
                                int n = TrustedContacts.sendNow(a, "Test alert from ShieldLock. No action needed.");
                                Ui.toast(a, n > 0 ? "Sent to " + n + " contact(s)" : "Not sent — add contacts and allow SMS");
                            }
                        });
                    }
                }));
            }
            l.addView(cc);

            long month = System.currentTimeMillis() - 30L * 86_400_000L;
            l.addView(Ui.section(a, "Suspicious device activity (30 days)"));
            LinearLayout sa = Ui.card(a);
            String[][] kinds = {{EventLog.SIM_CHANGED, "SIM changes"}, {EventLog.ADMIN_DISABLE_REQUEST, "Device-admin deactivation attempts"},
                    {EventLog.PROTECTION_OFF, "Protection turned off"}, {EventLog.UNINSTALL_ATTEMPT, "Uninstall / settings attempts"},
                    {EventLog.DEVICE_UNLOCK_FAILED, "Failed screen unlocks"}};
            for (String[] k : kinds) {
                int n = EventLog.countSince(a, k[0], month);
                sa.addView(Ui.listRow(a, eventIcon(k[0]), n > 0 ? Theme.RED : Theme.GREEN, k[1], null, Ui.pill(a, String.valueOf(n), n > 0 ? Theme.RED : Theme.GREEN), null));
            }
            l.addView(sa);

            l.addView(Ui.section(a, "If your phone is lost or stolen"));
            LinearLayout rc = Ui.card(a);
            rc.addView(Ui.body(a, "1. From another device, open google.com/android/find and sign in.\n"
                    + "2. Use \"Secure device\" to lock it remotely and show a callback number.\n"
                    + "3. Contact your carrier to block the SIM and report the IMEI (dial *#06# on the phone beforehand and keep it safe).\n"
                    + "4. If it can't be recovered, use \"Factory reset device\" to erase it.\n"
                    + "5. Change passwords for email, banking and social accounts, starting with email.\n"
                    + "6. Report the theft to the police with the IMEI number."));
            l.addView(rc);
            return l;
        }

        private void addContact() {
            LinearLayout v = Ui.col(a);
            v.setPadding(dp(20), dp(8), dp(20), 0);
            final EditText name = Ui.input(a, "Name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            final EditText phone = Ui.input(a, "Phone number (with country code)", InputType.TYPE_CLASS_PHONE);
            v.addView(name);
            v.addView(phone);
            Dialogs.view(a, "Trusted contact", v, "Add", new Runnable() {
                @Override public void run() {
                    String n = name.getText().toString().trim(), p = phone.getText().toString().trim();
                    if (n.isEmpty() || !p.matches("\\+?[0-9 ()-]{5,20}")) { Ui.toast(a, "Enter a name and a valid phone number"); return; }
                    TrustedContacts.add(a, n, p.replaceAll("[ ()-]", ""));
                    refresh();
                }
            });
        }

        @Override public void onPermissionResult(int req, boolean granted) {
            if (granted && req == REQ_SMS) Settings.set(a, Settings.SMS_ALERTS, true);
            if (granted && req == REQ_LOC) Settings.set(a, Settings.SMS_INCLUDE_LOCATION, true);
            if (!granted) Ui.toast(a, "Permission not granted");
            refresh();
        }
    }

    // ================================================================== Protection status (anti-tamper)

    public static final class Protection extends Screen {
        @Override public String title() { return "Protection status"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            boolean acc = DeviceSecurity.accessibilityEnabled(a), admin = DeviceSecurity.adminActive(a), owner = DeviceSecurity.deviceOwner(a);
            String sig = DeviceSecurity.signatureProblem(a);
            List<String> root = DeviceSecurity.rootIndicators(a);
            LinearLayout c = Ui.card(a);
            c.addView(status("App-lock service", acc, acc ? "Running" : "Off — locked apps are NOT protected", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); }
            }));
            c.addView(status("Device admin (uninstall protection)", admin, admin ? "Active — deactivation is logged and alerted" : "Off", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); }
            }));
            c.addView(status("Protect uninstall screens", Settings.bool(a, Settings.PROTECT_UNINSTALL, false),
                    Settings.bool(a, Settings.PROTECT_UNINSTALL, false) ? "PIN asked on ShieldLock's settings pages" : "Off", new View.OnClickListener() {
                        @Override public void onClick(View v) { go(new AppScreens.LockManagement()); }
                    }));
            c.addView(status("Security alerts", com.shieldlock.app.core.Notifier.canPost(a), com.shieldlock.app.core.Notifier.canPost(a) ? "Allowed" : "Notifications blocked", null));
            c.addView(status("App signature", sig == null, sig == null ? "Matches the expected certificate" : sig, null));
            c.addView(status("Debugger", !DeviceSecurity.debuggerAttached(), DeviceSecurity.debuggerAttached() ? "A debugger is attached!" : "None attached", null));
            c.addView(status("Debuggable build", !DeviceSecurity.appDebuggable(a), DeviceSecurity.appDebuggable(a) ? "This build is debuggable" : "Not debuggable", null));
            c.addView(status("Root indicators", root.isEmpty(), root.isEmpty() ? "None found" : root.size() + " found", null));
            String inst = DeviceSecurity.installer(a);
            c.addView(Ui.listRow(a, R.drawable.ic_download, Theme.accent, "Installed by", inst == null ? "Sideloaded (APK file / adb)" : inst, null, null));
            l.addView(c);

            l.addView(Ui.section(a, "Device owner (enterprise)"));
            LinearLayout oc = Ui.card(a);
            if (owner) {
                final DevicePolicyManager dpm = a.getSystemService(DevicePolicyManager.class);
                boolean blocked = dpm.isUninstallBlocked(DeviceSecurity.adminComponent(a), a.getPackageName());
                oc.addView(Ui.switchRow(a, R.drawable.ic_block, Theme.RED, "Block uninstall (device owner)",
                        "Managed-device policy. Turn off here before removing device-owner mode.", blocked,
                        new CompoundButton.OnCheckedChangeListener() {
                            @Override public void onCheckedChanged(CompoundButton b, final boolean on) {
                                OnboardingScreens.requireConfirm(a, new Runnable() {
                                    @Override public void run() {
                                        dpm.setUninstallBlocked(DeviceSecurity.adminComponent(a), a.getPackageName(), on);
                                        EventLog.add(a, EventLog.CONFIG_CHANGED, "Device-owner uninstall block " + (on ? "enabled" : "disabled"));
                                    }
                                });
                            }
                        }));
                oc.addView(Ui.ghost(a, "Release device owner", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        OnboardingScreens.requireConfirm(a, new Runnable() {
                            @Override public void run() {
                                dpm.setUninstallBlocked(DeviceSecurity.adminComponent(a), a.getPackageName(), false);
                                dpm.clearDeviceOwnerApp(a.getPackageName());
                                a.rebuild();
                            }
                        });
                    }
                }));
            } else {
                oc.addView(Ui.body(a, "On an ordinary phone, Android always lets the owner uninstall apps — ShieldLock adds confirmation steps (device admin, PIN on its settings pages) and alerts, but it never blocks the owner.\n\n"
                        + "On a dedicated or company-managed device you can make ShieldLock the device owner, which allows a real uninstall block. This only works on a phone with no accounts added (typically right after a factory reset), using a computer:"));
                TextView cmd = Ui.text(a, "adb shell dpm set-device-owner com.shieldlock.app/.service.AdminReceiver", 12, Theme.text, Ui.MONO);
                cmd.setTextIsSelectable(true);
                cmd.setBackground(Ui.round(Theme.surface2, 10));
                cmd.setPadding(dp(10), dp(10), dp(10), dp(10));
                oc.addView(Ui.margin(cmd, 0, 8, 0, 0));
            }
            l.addView(oc);

            l.addView(Ui.section(a, "What ShieldLock can and can't do"));
            LinearLayout wc = Ui.card(a);
            wc.addView(Ui.body(a, "Works on every phone: app lock, alerts when the service, device admin or permissions are turned off, tamper checks (signature, debugger, root indicators), daily automatic checkups and re-enable reminders.\n\n"
                    + "Limits: Android lets the owner disable accessibility, force-stop or uninstall apps; Safe Mode disables third-party services; a rooted device can bypass any app-level protection. Play Integrity attestation needs a server and Google Play services, which this offline app does not use — integrity checks here are local and can be defeated by a determined attacker."));
            l.addView(wc);
            l.addView(Ui.secondary(a, "Run integrity checkup now", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    a.work(new MainActivity.Bg<Integer>() {
                        @Override public Integer run() { return CheckupJobService.run(a); }
                    }, new MainActivity.Done<Integer>() {
                        @Override public void done(Integer r, Exception e) { Ui.toast(a, "Checkup done: score " + r); refresh(); }
                    });
                }
            }));
            return l;
        }

        private View status(String t, boolean ok, String sub, View.OnClickListener l) {
            return Ui.listRow(a, ok ? R.drawable.ic_verified : R.drawable.ic_warning, ok ? Theme.GREEN : Theme.RED, t, sub,
                    l == null ? Ui.pill(a, ok ? "OK" : "CHECK", ok ? Theme.GREEN : Theme.RED) : null, l);
        }
    }

    // ================================================================== Scanner

    public static final class Scanner extends Screen {
        private List<AppCatalog.AppRisk> risks;
        private boolean scanning = false;
        private String apkHash;
        private int[] permCounts;

        @Override public String title() { return "Security scanner"; }
        @Override public String tab() { return "tools"; }
        @Override public boolean isRoot() { return true; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            l.addView(Ui.banner(a, Theme.accent, R.drawable.ic_info, "Not an antivirus",
                    "These tools check device settings and what access each app holds. They do not scan app code for malware, and a clean result is not a guarantee.", null, null));
            if (risks == null) {
                LinearLayout hero = Ui.card(a);
                hero.setGravity(Gravity.CENTER_HORIZONTAL);
                Views.PulseIcon pi = new Views.PulseIcon(a, R.drawable.ic_radar, Theme.accent);
                hero.addView(pi, Ui.lp(dp(120), dp(120)));
                hero.addView(Ui.h2(a, scanning ? "Scanning…" : "Run a security scan"));
                TextView d = Ui.body(a, "Device settings, root & debugging risks, network, app integrity and permission risk of every installed app.");
                d.setGravity(Gravity.CENTER);
                hero.addView(d);
                if (!scanning) hero.addView(Ui.primary(a, "Start scan", new View.OnClickListener() {
                    @Override public void onClick(View v) { scan(); }
                }));
                l.addView(hero);
                deviceSection(l);
                return l;
            }
            l.addView(Ui.secondary(a, "Scan again", new View.OnClickListener() { @Override public void onClick(View v) { scan(); } }));
            deviceSection(l);

            // network
            DeviceSecurity.NetworkReport n = DeviceSecurity.network(a);
            l.addView(Ui.section(a, "Network security"));
            LinearLayout nc = Ui.card(a);
            if (!n.connected) nc.addView(Ui.caption(a, "Not connected."));
            else {
                nc.addView(row(n.wifi ? "Wi-Fi" : n.cellular ? "Mobile data" : "Other network", true, n.metered ? "Metered" : "Unmetered"));
                if (n.wifiSecurity != null) {
                    boolean weak = n.wifiSecurity.startsWith("Open") || n.wifiSecurity.startsWith("WEP");
                    nc.addView(row("Wi-Fi security: " + n.wifiSecurity, !weak, weak ? "Avoid entering passwords on this network; use a VPN." : "Encrypted network"));
                }
                nc.addView(row("Private DNS", n.privateDns, n.privateDns ? "DNS queries are encrypted" : "Consider turning on Private DNS in network settings"));
                nc.addView(row("VPN", true, n.vpn ? "A VPN is active" : "No VPN active"));
                nc.addView(row("Internet reachable", n.validated, n.validated ? "Validated" : "Captive portal or no internet"));
            }
            l.addView(nc);

            // integrity
            l.addView(Ui.section(a, "ShieldLock integrity"));
            LinearLayout ic = Ui.card(a);
            String sig = DeviceSecurity.signatureProblem(a);
            ic.addView(row("APK signature", sig == null, sig == null ? "Certificate verified" : sig));
            List<String> certs = DeviceSecurity.signingCertDigests(a, a.getPackageName());
            ic.addView(mono("Signing certificate SHA-256", certs.isEmpty() ? "unavailable" : certs.get(certs.size() - 1)));
            ic.addView(mono("Installed APK SHA-256 (compare with the download page)", apkHash == null ? "…" : apkHash));
            ic.addView(row("Dependencies", true, "No third-party libraries are bundled — only the Android framework. Nothing to scan for known-vulnerable dependencies."));
            l.addView(ic);

            // dangerous permissions
            l.addView(Ui.section(a, "Dangerous permission warnings"));
            LinearLayout dc = Ui.card(a);
            String[] names = {"SMS", "Call log", "Microphone", "Camera", "Location (background)", "Accessibility service"};
            for (int i = 0; i < names.length; i++) {
                dc.addView(Ui.listRow(a, R.drawable.ic_warning, permCounts[i] > 0 ? Theme.AMBER : Theme.GREEN, names[i],
                        permCounts[i] + " app(s) have this access", null, null));
            }
            l.addView(dc);

            // app risk
            l.addView(Ui.section(a, "Installed app risk analyzer"));
            LinearLayout rc = Ui.card(a);
            int shown = 0;
            for (final AppCatalog.AppRisk r : risks) {
                if (r.risk.score < 30) continue;
                int col = "High".equals(r.risk.level) ? Theme.RED : Theme.AMBER;
                rc.addView(Ui.listRow(a, R.drawable.ic_warning, col, r.label,
                        r.risk.reasons.isEmpty() ? "" : r.risk.reasons.get(0) + (r.risk.reasons.size() > 1 ? " +" + (r.risk.reasons.size() - 1) + " more" : ""),
                        Ui.pill(a, r.risk.level, col), new View.OnClickListener() {
                            @Override public void onClick(View v) { go(new AppRiskDetail(r.pkg)); }
                        }));
                if (++shown >= 25) break;
            }
            if (shown == 0) rc.addView(Ui.caption(a, "No user apps with medium or high permission risk."));
            rc.addView(Ui.caption(a, "Risk = how much sensitive access an app currently holds (permissions, accessibility, notification access, install source). It says nothing about whether the app is malicious."));
            l.addView(rc);
            return l;
        }

        private void deviceSection(LinearLayout l) {
            l.addView(Ui.section(a, "Device"));
            LinearLayout c = Ui.card(a);
            int pa = DeviceSecurity.patchAgeDays();
            c.addView(row("Security update", pa >= 0 && pa <= 90, "Patch " + Build.VERSION.SECURITY_PATCH + (pa >= 0 ? " (" + pa + " days old)" : "") + " · Android " + Build.VERSION.RELEASE));
            c.addView(row("Screen lock", DeviceSecurity.deviceSecure(a), DeviceSecurity.deviceSecure(a) ? "Enabled" : "No screen lock set!"));
            c.addView(row("USB debugging", !DeviceSecurity.adbEnabled(a), DeviceSecurity.adbEnabled(a) ? "ON — anyone with a cable and your unlock can control the phone" : "Off"));
            c.addView(row("Developer options", !DeviceSecurity.developerOptions(a), DeviceSecurity.developerOptions(a) ? "Enabled" : "Disabled"));
            c.addView(row("Storage encryption", DeviceSecurity.storageEncrypted(a), DeviceSecurity.storageEncrypted(a) ? "Encrypted" : "Not reported as encrypted"));
            List<String> root = DeviceSecurity.rootIndicators(a);
            c.addView(row("Root risk", root.isEmpty(), root.isEmpty() ? "No indicators found (not a guarantee)" : join(root)));
            c.addView(row("Emulator", !DeviceSecurity.emulatorLikely(), DeviceSecurity.emulatorLikely() ? "Running on an emulator" : "Physical device"));
            String unknown = Secure.getString(a.getContentResolver(), "install_non_market_apps");
            if ("1".equals(unknown)) c.addView(row("Unknown sources", false, "Allowed globally"));
            l.addView(c);
            if (DeviceSecurity.adbEnabled(a)) l.addView(Ui.banner(a, Theme.AMBER, R.drawable.ic_usb, "USB debugging is on", "Turn it off when you're not developing apps.",
                    "Open developer options", new View.OnClickListener() {
                        @Override public void onClick(View v) { a.openExternal(new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }
                    }));
        }

        private static String join(List<String> s) {
            StringBuilder b = new StringBuilder();
            for (String x : s) b.append(b.length() > 0 ? "; " : "").append(x);
            return b.toString();
        }

        private View row(String t, boolean ok, String sub) {
            return Ui.listRow(a, ok ? R.drawable.ic_verified : R.drawable.ic_warning, ok ? Theme.GREEN : Theme.AMBER, t, sub, null, null);
        }

        private View mono(String t, String v) {
            LinearLayout c = Ui.col(a);
            c.setPadding(dp(4), dp(8), dp(4), dp(8));
            c.addView(Ui.title(a, t));
            TextView m = Ui.text(a, v, 11, Theme.textDim, Ui.MONO);
            m.setTextIsSelectable(true);
            c.addView(m);
            return c;
        }

        private void scan() {
            scanning = true;
            risks = null;
            refresh();
            a.work(new MainActivity.Bg<List<AppCatalog.AppRisk>>() {
                @Override public List<AppCatalog.AppRisk> run() throws Exception {
                    List<AppCatalog.AppRisk> out = new ArrayList<>();
                    int[] counts = new int[6];
                    for (android.content.pm.PackageInfo pi : a.getPackageManager().getInstalledPackages(0)) {
                        AppCatalog.AppRisk r = AppCatalog.analyze(a, pi.packageName);
                        if (r == null) continue;
                        if (r.granted.contains(Manifest.permission.READ_SMS) || r.granted.contains(Manifest.permission.RECEIVE_SMS)) counts[0]++;
                        if (r.granted.contains(Manifest.permission.READ_CALL_LOG)) counts[1]++;
                        if (r.granted.contains(Manifest.permission.RECORD_AUDIO)) counts[2]++;
                        if (r.granted.contains(Manifest.permission.CAMERA)) counts[3]++;
                        if (r.granted.contains(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) counts[4]++;
                        for (String reason : r.risk.reasons) if (reason.startsWith("Declares an accessibility")) { counts[5]++; break; }
                        boolean system = (pi.applicationInfo != null && (pi.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0);
                        if (!system && !pi.packageName.equals(a.getPackageName())) out.add(r);
                    }
                    Collections.sort(out, new Comparator<AppCatalog.AppRisk>() {
                        @Override public int compare(AppCatalog.AppRisk x, AppCatalog.AppRisk y) { return y.risk.score - x.risk.score; }
                    });
                    permCounts = counts;
                    apkHash = DeviceSecurity.apkSha256(a);
                    return out;
                }
            }, new MainActivity.Done<List<AppCatalog.AppRisk>>() {
                @Override public void done(List<AppCatalog.AppRisk> r, Exception e) {
                    scanning = false;
                    risks = r == null ? new ArrayList<AppCatalog.AppRisk>() : r;
                    if (permCounts == null) permCounts = new int[6];
                    EventLog.add(a, EventLog.CHECKUP, "Security scan: " + risks.size() + " user apps analysed");
                    if (a.current() == Scanner.this) refresh();
                }
            });
        }
    }

    // ================================================================== App risk detail

    public static final class AppRiskDetail extends Screen {
        private final String pkg;
        private String apkHash;

        public AppRiskDetail(String pkg) { this.pkg = pkg; }

        @Override public String title() { return "App security"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            AppCatalog.AppRisk r = AppCatalog.analyze(a, pkg);
            if (r == null) return Ui.empty(a, R.drawable.ic_warning, "App not found", "It may have been uninstalled.");
            LinearLayout head = Ui.card(a);
            LinearLayout hr = Ui.row(a);
            hr.addView(AppScreens.appIcon(a, pkg, 56));
            LinearLayout ht = Ui.col(a);
            ht.setPadding(dp(14), 0, 0, 0);
            ht.addView(Ui.h2(a, r.label));
            ht.addView(Ui.caption(a, pkg));
            hr.addView(ht, Ui.weight(1));
            int col = "High".equals(r.risk.level) ? Theme.RED : "Medium".equals(r.risk.level) ? Theme.AMBER : Theme.GREEN;
            hr.addView(Ui.pill(a, r.risk.level + " · " + r.risk.score, col));
            head.addView(hr);
            head.addView(Ui.switchRow(a, R.drawable.ic_lock, Theme.accent, "Lock this app", null, AppLockManager.isLocked(a, pkg),
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) { AppLockManager.setLocked(a, pkg, on); }
                    }));
            l.addView(head);

            l.addView(Ui.section(a, "Why this rating"));
            LinearLayout rc = Ui.card(a);
            if (r.risk.reasons.isEmpty()) rc.addView(Ui.caption(a, "No sensitive access found."));
            for (String s : r.risk.reasons) rc.addView(Ui.listRow(a, R.drawable.ic_warning, Theme.AMBER, s, null, null, null));
            l.addView(rc);

            l.addView(Ui.section(a, "Granted permissions (" + r.granted.size() + ")"));
            LinearLayout pc = Ui.card(a);
            for (String p : r.granted) pc.addView(Ui.caption(a, p.replace("android.permission.", "")));
            l.addView(pc);

            l.addView(Ui.section(a, "APK signature & integrity"));
            LinearLayout sc = Ui.card(a);
            sc.addView(Ui.title(a, "Installed by"));
            sc.addView(Ui.caption(a, r.installer == null ? "Unknown / sideloaded" : r.installer));
            List<String> certs = DeviceSecurity.signingCertDigests(a, pkg);
            sc.addView(Ui.space(a, 8));
            sc.addView(Ui.title(a, "Signing certificate SHA-256"));
            for (String cert : certs) {
                TextView t = Ui.text(a, cert, 11, Theme.textDim, Ui.MONO);
                t.setTextIsSelectable(true);
                sc.addView(t);
            }
            sc.addView(Ui.space(a, 8));
            sc.addView(Ui.title(a, "APK file SHA-256"));
            TextView h = Ui.text(a, apkHash == null ? "Tap \"Compute\" to hash the installed APK" : apkHash, 11, Theme.textDim, Ui.MONO);
            h.setTextIsSelectable(true);
            sc.addView(h);
            if (apkHash == null) sc.addView(Ui.ghost(a, "Compute", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    a.work(new MainActivity.Bg<String>() {
                        @Override public String run() throws Exception {
                            try (InputStream in = new FileInputStream(a.getPackageManager().getApplicationInfo(pkg, 0).sourceDir)) {
                                return CryptoCore.sha256Hex(in);
                            }
                        }
                    }, new MainActivity.Done<String>() {
                        @Override public void done(String r2, Exception e) { apkHash = r2 != null ? r2 : "Could not read APK"; refresh(); }
                    });
                }
            }));
            sc.addView(Ui.caption(a, "Compare these values with the ones published by the developer to verify the app wasn't modified."));
            l.addView(sc);
            l.addView(Ui.secondary(a, "Open Android app info", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    a.openExternal(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)));
                }
            }));
            return l;
        }
    }

    // ================================================================== Privacy dashboard

    public static final class Privacy extends Screen {
        @Override public String title() { return "Privacy"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            LinearLayout c = Ui.card(a);
            c.addView(Ui.switchRow(a, R.drawable.ic_block, Theme.PURPLE, "Screenshot protection",
                    "Blocks screenshots, screen recording and recents previews of ShieldLock", Settings.blockScreenshots(a),
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, Settings.BLOCK_SCREENSHOTS, on); a.applySecureFlag(); }
                    }));
            c.addView(Ui.switchRow(a, R.drawable.ic_eye, Theme.PURPLE, "Private notifications", "Hide ShieldLock alert details on the lock screen",
                    Settings.bool(a, Settings.PRIVATE_NOTIFICATIONS, true), new CompoundButton.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, Settings.PRIVATE_NOTIFICATIONS, on); }
                    }));
            final int[] secs = {15, 30, 60, 120};
            c.addView(Ui.listRow(a, R.drawable.ic_key, Theme.PURPLE, "Secure clipboard", "Copied passwords are marked sensitive and cleared after "
                    + Settings.clipboardClearSeconds(a) + " s", null, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dialogs.choice(a, "Clear clipboard after", new String[]{"15 s", "30 s", "60 s", "2 min"}, -1, new Dialogs.Choice() {
                        @Override public void onChoice(int i) { Settings.set(a, Settings.CLIPBOARD_CLEAR_S, secs[i]); refresh(); }
                    });
                }
            }));
            c.addView(SettingsScreens.vaultAutoLockRow(a));
            l.addView(c);

            l.addView(Ui.section(a, "Data leakage prevention"));
            LinearLayout d = Ui.card(a);
            d.addView(Ui.listRow(a, R.drawable.ic_verified, Theme.GREEN, "No internet permission", "ShieldLock cannot upload anything", null, null));
            d.addView(Ui.listRow(a, R.drawable.ic_verified, Theme.GREEN, "Cloud & device-transfer backup disabled", "Your data only leaves via your own encrypted backup file", null, null));
            d.addView(Ui.listRow(a, R.drawable.ic_verified, Theme.GREEN, "Encrypted at rest", "AES-256-GCM, keys in Android Keystore (" + com.shieldlock.app.core.Keystore.keyProtection(com.shieldlock.app.core.Keystore.VAULT_KEY) + ")", null, null));
            d.addView(Ui.listRow(a, R.drawable.ic_verified, Theme.GREEN, "Secure sharing", "Vault files are streamed to the app you choose via a one-time link — no decrypted copy is written", null, null));
            l.addView(d);

            l.addView(Ui.section(a, "Who can access your data"));
            final String[][] groups = {{"Camera", Manifest.permission.CAMERA}, {"Microphone", Manifest.permission.RECORD_AUDIO},
                    {"Location", Manifest.permission.ACCESS_FINE_LOCATION}, {"SMS", Manifest.permission.READ_SMS},
                    {"Contacts", Manifest.permission.READ_CONTACTS}, {"Call log", Manifest.permission.READ_CALL_LOG}};
            LinearLayout pc = Ui.card(a);
            PackageManager pm = a.getPackageManager();
            for (final String[] g : groups) {
                final List<String> apps = new ArrayList<>();
                for (AppCatalog.App ap : AppCatalog.launchable(a, false)) {
                    if (pm.checkPermission(g[1], ap.pkg) == PackageManager.PERMISSION_GRANTED) apps.add(ap.label);
                }
                pc.addView(Ui.listRow(a, R.drawable.ic_eye, apps.isEmpty() ? Theme.GREEN : Theme.AMBER, g[0], apps.size() + " app(s)", null,
                        apps.isEmpty() ? null : new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                StringBuilder sb = new StringBuilder();
                                for (String s : apps) sb.append("• ").append(s).append('\n');
                                Dialogs.info(a, g[0] + " access", sb.toString() + "\nManage in Android Settings > Privacy > Permission manager.");
                            }
                        }));
            }
            l.addView(pc);
            return l;
        }
    }

    // ================================================================== Reports + smart assistant

    public static final class Reports extends Screen {
        @Override public String title() { return "Security reports"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            List<Policies.Check> checks = DeviceSecurity.checks(a);
            int score = Policies.score(checks);
            LinearLayout hero = Ui.card(a);
            hero.setGravity(Gravity.CENTER_HORIZONTAL);
            Views.ScoreRing ring = new Views.ScoreRing(a);
            ring.setScore(score, Policies.scoreLabel(score));
            hero.addView(ring, Ui.lp(dp(160), dp(160)));
            hero.addView(Ui.caption(a, "Last automatic checkup: " + Ui.ago(Settings.lng(a, "last_checkup", 0))));
            hero.addView(Ui.secondary(a, "Run checkup now", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    a.work(new MainActivity.Bg<Integer>() {
                        @Override public Integer run() { return CheckupJobService.run(a); }
                    }, new MainActivity.Done<Integer>() {
                        @Override public void done(Integer r, Exception e) { refresh(); }
                    });
                }
            }));
            l.addView(hero);

            l.addView(Ui.section(a, "Smart assistant"));
            LinearLayout ac = Ui.card(a);
            List<String> tips = insights(checks);
            for (String t : tips) ac.addView(Ui.listRow(a, R.drawable.ic_star, Theme.AMBER, t, null, null, null));
            ac.addView(Ui.caption(a, "Rule-based recommendations computed on this phone from your settings, events and app usage. No AI model or cloud service is used."));
            l.addView(ac);

            l.addView(Ui.section(a, "Score breakdown"));
            LinearLayout bc = Ui.card(a);
            for (Policies.Check c : checks) {
                bc.addView(Ui.listRow(a, c.passed ? R.drawable.ic_verified : R.drawable.ic_warning, c.passed ? Theme.GREEN : Theme.AMBER,
                        c.title, c.passed ? null : c.recommendation, Ui.pill(a, (c.passed ? "+" : "0/") + c.weight, c.passed ? Theme.GREEN : Theme.textFaint), null));
            }
            l.addView(bc);

            // 7-day chart
            l.addView(Ui.section(a, "Failed unlock attempts — last 7 days"));
            LinearLayout cc = Ui.card(a);
            int[] vals = new int[7];
            String[] labels = new String[7];
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
            long today0 = cal.getTimeInMillis();
            String[] dn = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
            for (int i = 0; i < 7; i++) {
                Calendar d = Calendar.getInstance();
                d.setTimeInMillis(today0 - (6 - i) * 86_400_000L);
                labels[i] = dn[d.get(Calendar.DAY_OF_WEEK) - 1];
            }
            for (EventLog.Event e : EventLog.ofTypes(a, EventLog.UNLOCK_FAILED, EventLog.DEVICE_UNLOCK_FAILED)) {
                long diff = today0 - e.time;
                int idx = e.time >= today0 ? 6 : 6 - (int) (diff / 86_400_000L) - 1;
                if (idx >= 0 && idx < 7) vals[idx]++;
            }
            Views.BarChart chart = new Views.BarChart(a);
            chart.setData(vals, labels);
            cc.addView(chart, Ui.lp(Ui.MATCH, dp(160)));
            l.addView(cc);

            // event summary
            long month = System.currentTimeMillis() - 30L * 86_400_000L;
            l.addView(Ui.section(a, "Last 30 days"));
            LinearLayout sc = Ui.card(a);
            String[][] kinds = {{EventLog.UNLOCK_FAILED, "Wrong app-lock attempts"}, {EventLog.LOCKOUT, "Cooldowns triggered"},
                    {EventLog.INTRUDER_PHOTO, "Intruder photos"}, {EventLog.EMERGENCY_ON, "Emergency activations"},
                    {EventLog.PROTECTION_OFF, "Protection turned off"}, {EventLog.SIM_CHANGED, "SIM changes"},
                    {EventLog.TAMPER, "Tamper warnings"}, {EventLog.CONFIG_CHANGED, "Security setting changes"}};
            for (String[] k : kinds) {
                int n = EventLog.countSince(a, k[0], month);
                sc.addView(Ui.listRow(a, eventIcon(k[0]), Theme.severity(n > 0 ? EventLog.severity(k[0]) : 0), k[1], null,
                        Ui.pill(a, String.valueOf(n), n > 0 ? Theme.severity(EventLog.severity(k[0])) : Theme.textFaint), null));
            }
            l.addView(sc);
            l.addView(Ui.secondary(a, "Full event timeline", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new Timeline()); }
            }));
            l.addView(Ui.ghost(a, "Share health report (text)", new View.OnClickListener() {
                @Override public void onClick(View v) { share(); }
            }));
            return l;
        }

        private List<String> insights(List<Policies.Check> checks) {
            List<String> out = new ArrayList<>();
            Map<String, Long> usage = AppCatalog.usage(a, 7);
            for (AppCatalog.Suggestion s : AppCatalog.suggestions(a)) {
                Long t = usage.get(s.app.pkg);
                if (t != null && t > 30 * 60_000L && s.priority >= 75) {
                    out.add("You used " + s.app.label + " for " + (t / 3_600_000L > 0 ? (t / 3_600_000L) + " h" : (t / 60_000) + " min")
                            + " this week but it isn't locked. " + s.reason + ".");
                    if (out.size() >= 2) break;
                }
            }
            if (EventLog.countSince(a, EventLog.UNLOCK_FAILED, System.currentTimeMillis() - 7L * 86_400_000L) >= 5
                    && !Settings.bool(a, Settings.INTRUDER_PHOTO, false)) {
                out.add("Several wrong attempts this week. Turn on Intruder photo to see who is trying.");
            }
            if (Auth.PIN.equals(Auth.type(a)) && Auth.pinLength(a) == 4) out.add("Use a 6-digit PIN or a password: 4 digits have only 10,000 combinations.");
            if (!Settings.bool(a, Settings.RANDOM_KEYPAD, false) && Auth.PIN.equals(Auth.type(a))) out.add("Turn on the random keypad to defeat smudge and shoulder-surfing attacks.");
            if (!Auth.hasSecondary(a, "emergency_hash") && Auth.PIN.equals(Auth.type(a))) out.add("Set an Emergency PIN for situations where you're forced to unlock.");
            if (TrustedContacts.all(a).isEmpty()) out.add("Add a trusted contact for emergencies.");
            for (Policies.Check c : checks) if (!c.passed && out.size() < 6) out.add(c.recommendation);
            if (out.isEmpty()) out.add("Everything looks good. Keep your phone updated and review this report weekly.");
            return out;
        }

        private void share() {
            List<Policies.Check> checks = DeviceSecurity.checks(a);
            StringBuilder sb = new StringBuilder("ShieldLock security health report\n");
            sb.append(Ui.time(System.currentTimeMillis())).append("\nScore: ").append(Policies.score(checks)).append("/100 (")
                    .append(Policies.scoreLabel(Policies.score(checks))).append(")\n\n");
            for (Policies.Check c : checks) sb.append(c.passed ? "[OK]   " : "[FIX]  ").append(c.title).append('\n');
            sb.append("\nLocked apps: ").append(AppLockManager.lockedApps(a).size()).append("\nApp version: ").append(BuildInfo.VERSION_NAME);
            final String text = sb.toString();
            Dialogs.confirm(a, "Share report?", "The report contains your security status (no app names, PINs or vault data). It will leave ShieldLock through the app you pick.",
                    "Share", new Runnable() {
                        @Override public void run() {
                            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                            a.openExternal(Intent.createChooser(i, "Share report"));
                        }
                    });
        }
    }

    // ================================================================== Timeline

    public static final class Timeline extends Screen {
        private String filter = "All";

        @Override public String title() { return "Security timeline"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            HorizontalScrollView hs = new HorizontalScrollView(a);
            LinearLayout chips = Ui.row(a);
            chips.setPadding(0, 0, 0, dp(8));
            for (final String f : new String[]{"All", "Alerts", "Unlocks", "Changes"}) {
                chips.addView(Ui.chip(a, f, f.equals(filter), new View.OnClickListener() {
                    @Override public void onClick(View v) { filter = f; refresh(); }
                }));
            }
            hs.addView(chips);
            l.addView(hs);
            LinearLayout c = Ui.card(a);
            int n = 0;
            for (EventLog.Event e : EventLog.all(a)) {
                boolean show;
                switch (filter) {
                    case "Alerts": show = e.severity() >= 2; break;
                    case "Unlocks": show = e.type.equals(EventLog.UNLOCK_FAILED) || e.type.equals(EventLog.LOCKOUT) || e.type.equals(EventLog.DEVICE_UNLOCK_FAILED); break;
                    case "Changes": show = e.type.equals(EventLog.CONFIG_CHANGED) || e.type.equals(EventLog.BACKUP) || e.type.equals(EventLog.RESTORE); break;
                    default: show = true;
                }
                if (!show) continue;
                c.addView(eventRow(a, e));
                if (++n >= 200) break;
            }
            if (n == 0) c.addView(Ui.caption(a, "No events."));
            l.addView(c);
            l.addView(Ui.ghost(a, "Clear timeline", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    OnboardingScreens.requireConfirm(a, new Runnable() {
                        @Override public void run() { EventLog.clear(a); EventLog.add(a, EventLog.CONFIG_CHANGED, "Security timeline cleared"); }
                    });
                }
            }));
            return l;
        }
    }
}
