package com.shieldlock.app.ui;

import android.Manifest;
import android.app.admin.DevicePolicyManager;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PersistableBundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.CryptoCore;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.Notifier;
import com.shieldlock.app.core.Policies;

import java.util.Arrays;
import java.util.List;

import static com.shieldlock.app.ui.Theme.dp;

/** Welcome, credential setup, recovery code, biometrics, permissions and account recovery. */
public final class OnboardingScreens {
    private OnboardingScreens() {}

    public static final int PRIMARY = 0, DECOY = 1, EMERGENCY = 2, RECOVERY_PIN = 3, VAULT = 4;

    static String purposeKey(int p) {
        switch (p) {
            case DECOY: return "decoy_hash";
            case EMERGENCY: return "emergency_hash";
            case RECOVERY_PIN: return "recovery_pin_hash";
            case VAULT: return "vault_hash";
            default: return "cred_hash";
        }
    }

    static String purposeName(int p) {
        switch (p) {
            case DECOY: return "Decoy PIN";
            case EMERGENCY: return "Emergency PIN";
            case RECOVERY_PIN: return "Recovery PIN";
            case VAULT: return "Vault PIN";
            default: return "Lock";
        }
    }

    // ================================================================== Welcome

    public static final class Welcome extends Screen {
        @Override public String title() { return ""; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            l.setGravity(Gravity.CENTER_HORIZONTAL);
            Views.ShieldView sv = new Views.ShieldView(a);
            sv.setState(0);
            l.addView(sv, Ui.lp(dp(170), dp(170)));
            TextView h = Ui.h1(a, "Welcome to ShieldLock");
            h.setGravity(Gravity.CENTER);
            h.setPadding(0, dp(12), 0, dp(6));
            l.addView(h);
            TextView s = Ui.body(a, "Lock your apps, hide private files and stay in control if your phone is lost or someone tries to get in.");
            s.setGravity(Gravity.CENTER);
            l.addView(s);
            l.addView(Ui.space(a, 18));
            LinearLayout card = Ui.card(a);
            card.addView(Ui.listRow(a, R.drawable.ic_lock, Theme.accent, "App lock", "PIN, pattern, password, fingerprint or face", null, null));
            card.addView(Ui.listRow(a, R.drawable.ic_vault, Theme.PURPLE, "Encrypted vault", "Photos, videos, files, notes and passwords", null, null));
            card.addView(Ui.listRow(a, R.drawable.ic_emergency, Theme.RED, "Emergency lock", "One tap locks everything", null, null));
            card.addView(Ui.listRow(a, R.drawable.ic_camera, Theme.AMBER, "Intruder alerts", "Know when someone tries your PIN", null, null));
            l.addView(card);
            l.addView(Ui.banner(a, Theme.GREEN, R.drawable.ic_verified, "Private by design",
                    "ShieldLock has no internet permission. Everything is encrypted on this phone and never uploaded.", null, null));
            l.addView(Ui.primary(a, "Get started", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new ChooseLock()); }
            }));
            return l;
        }
    }

    // ================================================================== Choose lock type

    public static final class ChooseLock extends Screen {
        @Override public String title() { return "Choose your lock"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            l.addView(Ui.body(a, "This protects ShieldLock and every app you lock. You can change it later."));
            l.addView(Ui.space(a, 12));
            l.addView(option(R.drawable.ic_keypad, "PIN", "4 to 6 digits. Supports decoy & emergency PINs and a random keypad.", Auth.PIN));
            l.addView(option(R.drawable.ic_pattern, "Pattern", "Connect at least 4 dots. Can be made invisible.", Auth.PATTERN));
            l.addView(option(R.drawable.ic_key, "Password", "6 to 64 characters. Strongest option.", Auth.PASSWORD));
            return l;
        }

        private View option(int icon, String t, String s, final String type) {
            LinearLayout card = Ui.card(a);
            card.addView(Ui.listRow(a, icon, Theme.accent, t, s, null, new View.OnClickListener() {
                @Override public void onClick(View v) { go(new CredentialSetup(PRIMARY, type)); }
            }));
            return card;
        }
    }

    // ================================================================== Credential setup

    public static final class CredentialSetup extends Screen {
        private final int purpose;
        private final String type;
        private char[] first;
        private String error = null;

        public CredentialSetup(int purpose, String type) {
            this.purpose = purpose;
            this.type = purpose == PRIMARY ? type : Auth.PIN;
        }

        @Override public String title() { return purpose == PRIMARY ? "Set " + Auth.typeName(type) : "Set " + purposeName(purpose); }

        @Override public void onHidden() { CryptoCore.wipe(first); }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            l.setGravity(Gravity.CENTER_HORIZONTAL);
            String step = first == null ? "Create" : "Confirm";
            TextView h = Ui.h2(a, step + " your " + (purpose == PRIMARY ? Auth.typeName(type) : purposeName(purpose)));
            h.setGravity(Gravity.CENTER);
            l.addView(h);
            TextView d = Ui.body(a, describe());
            d.setGravity(Gravity.CENTER);
            d.setPadding(0, dp(6), 0, dp(6));
            l.addView(d);
            TextView err = Ui.text(a, error == null ? "" : error, 14, Theme.RED, Ui.MEDIUM);
            err.setGravity(Gravity.CENTER);
            err.setMinHeight(dp(28));
            err.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            l.addView(err);
            if (Auth.PIN.equals(type)) {
                PinPad pad = new PinPad(a, 0, false);
                pad.setListener(new PinPad.Listener() {
                    @Override public void onSubmit(char[] pin) { accept(pin); }
                });
                l.addView(pad);
            } else if (Auth.PATTERN.equals(type)) {
                PatternView pv = new PatternView(a, false);
                pv.setListener(new PatternView.Listener() {
                    @Override public void onPattern(List<Integer> nodes) {
                        String e = Policies.validatePattern(nodes);
                        if (e != null) { error = e; refresh(); return; }
                        accept(Policies.patternToSecret(nodes).toCharArray());
                    }
                });
                l.addView(pv);
            } else {
                final EditText e = Ui.input(a, first == null ? "New password" : "Repeat password",
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                l.addView(e);
                final TextView strength = Ui.caption(a, "");
                l.addView(strength);
                e.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                    @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                        String[] names = {"Too weak", "Weak", "Fair", "Good", "Strong"};
                        strength.setText("Strength: " + names[CryptoCore.strength(s.toString())]);
                    }
                    @Override public void afterTextChanged(android.text.Editable s) { }
                });
                l.addView(Ui.primary(a, first == null ? "Next" : "Save", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        char[] c = new char[e.length()];
                        e.getText().getChars(0, c.length, c, 0);
                        e.setText("");
                        accept(c);
                    }
                }));
            }
            if (first != null) l.addView(Ui.ghost(a, "Start over", new View.OnClickListener() {
                @Override public void onClick(View v) { CryptoCore.wipe(first); first = null; error = null; refresh(); }
            }));
            return l;
        }

        private String describe() {
            switch (purpose) {
                case DECOY: return "Entering this PIN opens an empty decoy space in ShieldLock, and on a locked app it simply closes the app. Must differ from your real PIN.";
                case EMERGENCY: return "Entering this PIN on any lock screen looks like a wrong PIN but silently activates Emergency Lock.";
                case RECOVERY_PIN: return "Required to turn Emergency Lock off. Keep it different from your normal PIN.";
                case VAULT: return "A separate PIN just for the Private Vault.";
                default:
                    if (Auth.PIN.equals(type)) return "Use 4 to 6 digits. Avoid birthdays and simple sequences.";
                    if (Auth.PATTERN.equals(type)) return "Connect at least 4 dots.";
                    return "At least 6 characters. Mix letters, numbers and symbols.";
            }
        }

        private void accept(char[] secret) {
            String s = new String(secret);
            String e = Auth.PIN.equals(type) ? Policies.validatePin(s)
                    : Auth.PASSWORD.equals(type) ? Policies.validatePassword(s) : null;
            if (first == null) {
                if (e != null) { error = e; CryptoCore.wipe(secret); refresh(); return; }
                first = secret;
                error = null;
                refresh();
                return;
            }
            if (!Arrays.equals(first, secret)) {
                CryptoCore.wipe(secret);
                CryptoCore.wipe(first);
                first = null;
                error = "Didn't match. Try again.";
                refresh();
                return;
            }
            CryptoCore.wipe(first);
            first = null;
            final boolean onboarding = !Auth.isSetUp(a);
            if (purpose == PRIMARY) {
                Auth.setPrimary(a, type, secret);
                Auth.startSession();
                if (onboarding || !Auth.hasRecoveryCode(a)) a.replace(new RecoveryCode(onboarding));
                else { Ui.toast(a, "Lock updated"); a.pop(); }
            } else {
                String err = Auth.setSecondaryPin(a, purposeKey(purpose), secret);
                if (err != null) { error = err; refresh(); return; }
                Ui.toast(a, purposeName(purpose) + " saved");
                a.pop();
            }
        }
    }

    // ================================================================== Recovery code

    public static final class RecoveryCode extends Screen {
        private final boolean onboarding;
        private String code;

        public RecoveryCode(boolean onboarding) { this.onboarding = onboarding; }

        @Override public String title() { return "Recovery code"; }

        @Override public boolean onBack() { return onboarding; } // must acknowledge during setup

        @Override public void onHidden() { code = null; }

        @Override public View build() {
            if (code == null) code = Auth.newRecoveryCode(a);
            LinearLayout l = Ui.col(a);
            l.addView(Ui.body(a, "If you ever forget your lock, this one-time code lets you set a new one. Write it down and keep it somewhere safe — ShieldLock stores only a hash of it and cannot show it again."));
            LinearLayout card = Ui.card(a);
            card.setGravity(Gravity.CENTER);
            TextView t = Ui.text(a, code, 26, Theme.text, Ui.MONO);
            t.setGravity(Gravity.CENTER);
            t.setLetterSpacing(0.06f);
            t.setTextIsSelectable(false);
            card.addView(t);
            Ui.margin(card, 0, 16, 0, 12);
            l.addView(card);
            l.addView(Ui.secondary(a, "Copy (clipboard clears automatically)", new View.OnClickListener() {
                @Override public void onClick(View v) { SecureClipboard.copy(a, "Recovery code", code); }
            }));
            l.addView(Ui.banner(a, Theme.AMBER, R.drawable.ic_warning, "Anyone with this code can reset your lock",
                    "Don't store it in a screenshot or share it.", null, null));
            l.addView(Ui.primary(a, "I've saved it", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    code = null;
                    if (onboarding) a.replace(new BiometricSetup(true));
                    else a.pop();
                }
            }));
            return l;
        }
    }

    // ================================================================== Biometrics

    public static final class BiometricSetup extends Screen {
        private final boolean onboarding;
        private String result;

        public BiometricSetup(boolean onboarding) { this.onboarding = onboarding; }

        @Override public String title() { return "Fingerprint & face"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            l.setGravity(Gravity.CENTER_HORIZONTAL);
            int st = DeviceSecurity.biometricStatus(a);
            Views.PulseIcon pi = new Views.PulseIcon(a, R.drawable.ic_fingerprint, st == 0 ? Theme.accent : Theme.textFaint);
            l.addView(pi, Ui.lp(dp(150), dp(150)));
            TextView h = Ui.h2(a, st == 0 ? "Unlock with your fingerprint or face"
                    : st == 1 ? "No fingerprint or face enrolled" : "Biometrics not available");
            h.setGravity(Gravity.CENTER);
            h.setPadding(0, dp(10), 0, dp(6));
            l.addView(h);
            TextView d = Ui.body(a, st == 0
                    ? "Uses Android's secure biometric prompt; ShieldLock never sees your fingerprint or face data. Face unlock works where your phone offers it to apps. Your " + Auth.typeName(a) + " is always required during emergency mode or after too many wrong attempts."
                    : st == 1 ? "Add a fingerprint or face in Android settings, then come back."
                    : Build.VERSION.SDK_INT < 28 ? "Biometric unlock needs Android 9 or newer. Your " + Auth.typeName(a) + " still protects everything."
                    : "This device does not offer biometric authentication to apps.");
            d.setGravity(Gravity.CENTER);
            l.addView(d);
            l.addView(Ui.space(a, 12));
            if (st == 0) {
                LinearLayout card = Ui.card(a);
                card.addView(Ui.switchRow(a, R.drawable.ic_fingerprint, Theme.accent, "Use biometrics to unlock", null,
                        com.shieldlock.app.core.Settings.bool(a, com.shieldlock.app.core.Settings.BIOMETRIC, false),
                        new CompoundButton.OnCheckedChangeListener() {
                            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                                com.shieldlock.app.core.Settings.set(a, com.shieldlock.app.core.Settings.BIOMETRIC, on);
                            }
                        }));
                l.addView(card);
                if (result != null) {
                    TextView r = Ui.text(a, result, 14, result.startsWith("Success") ? Theme.GREEN : Theme.AMBER, Ui.MEDIUM);
                    r.setGravity(Gravity.CENTER);
                    l.addView(r);
                }
                l.addView(Ui.secondary(a, "Test now", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Bio.prompt(a, "Test biometric unlock", "Touch the sensor or look at the screen", new Bio.Callback() {
                            @Override public void onSuccess() { result = "Success — biometric unlock works"; refresh(); }
                            @Override public void onFail(String m) { result = m == null ? "Cancelled" : m; refresh(); }
                        });
                    }
                }));
            } else if (st == 1) {
                l.addView(Ui.secondary(a, "Open Android security settings", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        a.openExternal(new Intent(Build.VERSION.SDK_INT >= 30 ? Settings.ACTION_BIOMETRIC_ENROLL : Settings.ACTION_SECURITY_SETTINGS));
                    }
                }));
            }
            if (onboarding) l.addView(Ui.primary(a, "Continue", new View.OnClickListener() {
                @Override public void onClick(View v) { a.replace(new Permissions(true)); }
            }));
            return l;
        }
    }

    // ================================================================== Permissions

    public static final class Permissions extends Screen {
        private final boolean onboarding;
        static final int REQ_NOTIF = 11, REQ_CAMERA = 12, REQ_SMS = 13, REQ_LOCATION = 14;

        public Permissions(boolean onboarding) { this.onboarding = onboarding; }

        @Override public String title() { return onboarding ? "Turn on protection" : "Permissions"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            l.addView(Ui.body(a, "ShieldLock asks only for what each feature needs. Optional permissions are requested only when you turn the related feature on, and you can revoke any of them at any time."));
            l.addView(Ui.section(a, "Required for app lock"));
            LinearLayout req = Ui.card(a);
            final boolean acc = DeviceSecurity.accessibilityEnabled(a);
            req.addView(row(R.drawable.ic_eye, "App-lock service (Accessibility)", acc,
                    "Detects which app opens so the lock screen can appear.", new View.OnClickListener() {
                        @Override public void onClick(View v) { accessibilityDisclosure(); }
                    }));
            l.addView(req);

            l.addView(Ui.section(a, "Recommended"));
            LinearLayout rec = Ui.card(a);
            rec.addView(row(R.drawable.ic_warning, "Notifications", Notifier.canPost(a),
                    "Break-in, SIM-change and protection-off alerts.", new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (Build.VERSION.SDK_INT >= 33) a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                            else appNotificationSettings();
                        }
                    }));
            rec.addView(row(R.drawable.ic_shield, "Uninstall protection (Device admin)", DeviceSecurity.adminActive(a),
                    "Adds a confirmation step before ShieldLock can be removed; counts failed screen unlocks; lets Emergency Lock lock the screen.",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (DeviceSecurity.adminActive(a)) {
                                Dialogs.info(a, "Device admin is on", "To turn it off: Android Settings > Security > Device admin apps > ShieldLock. ShieldLock will log that change.");
                                return;
                            }
                            Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, DeviceSecurity.adminComponent(a))
                                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, a.getString(R.string.admin_description));
                            a.openExternal(i);
                        }
                    }));
            rec.addView(row(R.drawable.ic_chart, "Usage access", DeviceSecurity.usageAccess(a),
                    "Optional. Shows real app-usage statistics on the dashboard.", new View.OnClickListener() {
                        @Override public void onClick(View v) { a.openExternal(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
                    }));
            l.addView(rec);

            if (!onboarding) {
                l.addView(Ui.section(a, "Optional (feature-specific)"));
                LinearLayout opt = Ui.card(a);
                opt.addView(row(R.drawable.ic_camera, "Camera", granted(Manifest.permission.CAMERA),
                        "Only for Intruder Photo (off by default).", reqOrSettings(Manifest.permission.CAMERA, REQ_CAMERA)));
                opt.addView(row(R.drawable.ic_phone, "SMS", granted(Manifest.permission.SEND_SMS),
                        "Only for emergency alerts to your trusted contacts (off by default).", reqOrSettings(Manifest.permission.SEND_SMS, REQ_SMS)));
                opt.addView(row(R.drawable.ic_location, "Location", granted(Manifest.permission.ACCESS_FINE_LOCATION),
                        "Only for trusted Wi-Fi rules (Android requires it to read the Wi-Fi name) and optional location in emergency SMS.",
                        reqOrSettings(Manifest.permission.ACCESS_FINE_LOCATION, REQ_LOCATION)));
                l.addView(opt);
                l.addView(Ui.secondary(a, "Open Android app settings", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        a.openExternal(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
                    }
                }));
            }
            if (onboarding) {
                l.addView(Ui.primary(a, acc ? "Continue" : "Continue without app lock for now", new View.OnClickListener() {
                    @Override public void onClick(View v) { a.replace(new AppScreens.Suggestions(true)); }
                }));
            }
            return l;
        }

        private boolean granted(String p) { return a.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED; }

        private View.OnClickListener reqOrSettings(final String perm, final int code) {
            return new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (granted(perm)) {
                        Dialogs.info(a, "Already granted", "You can revoke it in Android Settings > Apps > ShieldLock > Permissions.");
                    } else {
                        a.requestPermissions(new String[]{perm}, code);
                    }
                }
            };
        }

        private void appNotificationSettings() {
            a.openExternal(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
        }

        private View row(int icon, String title, boolean on, String sub, View.OnClickListener l) {
            TextView st = Ui.pill(a, on ? "ON" : "OFF", on ? Theme.GREEN : Theme.AMBER);
            return Ui.listRow(a, icon, on ? Theme.GREEN : Theme.accent, title, sub, st, l);
        }

        /** Prominent disclosure before sending the user to the accessibility settings. */
        private void accessibilityDisclosure() {
            Dialogs.confirm(a, "How ShieldLock uses Accessibility",
                    "ShieldLock uses the Accessibility service ONLY to:\n\n"
                            + "• detect which app is opened, so it can show the lock screen for apps you chose;\n"
                            + "• if you turn on \"Protect uninstall\", recognise Settings screens about ShieldLock so it can ask for your PIN.\n\n"
                            + "It does not read, store or send messages, passwords or other screen content, and ShieldLock has no internet access. "
                            + "You can turn it off any time in Android Settings > Accessibility.\n\n"
                            + "On the next screen, open \"Installed apps\" or \"Downloaded apps\" > ShieldLock and turn it on.",
                    "Agree & open settings", new Runnable() {
                        @Override public void run() { a.openExternal(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    });
        }

        @Override public void onPermissionResult(int req, boolean granted) {
            if (req == REQ_NOTIF && granted) com.shieldlock.app.core.Settings.set(a, "notif_was_allowed", true);
            if (!granted) Ui.toast(a, "Permission not granted");
            refresh();
        }
    }

    // ================================================================== Recovery with code

    public static final class RecoverAccess extends Screen {
        private String msg;

        @Override public String title() { return "Recover access"; }

        @Override public View build() {
            LinearLayout l = Ui.col(a);
            if (Auth.sessionValid()) {
                l.addView(Ui.body(a, "You're already signed in. To change your lock, go to Settings > Security."));
                return l;
            }
            l.addView(Ui.body(a, "Enter the one-time recovery code you saved when you set up ShieldLock. You'll then choose a new lock. Wrong codes count as failed attempts."));
            if (!Auth.hasRecoveryCode(a)) {
                l.addView(Ui.banner(a, Theme.AMBER, R.drawable.ic_warning, "No recovery code exists",
                        "Without a recovery code the only way back in is to clear ShieldLock's data in Android Settings (Apps > ShieldLock > Storage > Clear storage). This erases the vault.",
                        null, null));
                return l;
            }
            final EditText e = Ui.input(a, "XXXX-XXXX-XXXX-XXXX", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            l.addView(e);
            if (msg != null) {
                TextView m = Ui.text(a, msg, 14, Theme.RED, Ui.MEDIUM);
                l.addView(m);
            }
            l.addView(Ui.primary(a, "Verify code", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    final String code = e.getText().toString();
                    a.work(new MainActivity.Bg<Auth.Result>() {
                        @Override public Auth.Result run() { return Auth.useRecoveryCode(a, code); }
                    }, new MainActivity.Done<Auth.Result>() {
                        @Override public void done(Auth.Result r, Exception err) {
                            if (r == null) return;
                            if (r.outcome == Auth.Outcome.OK) {
                                Auth.startSession();
                                a.setRoot(new HomeScreens.Dashboard());
                                a.push(new ChooseLock());
                                Ui.toast(a, "Code accepted. Choose a new lock.");
                            } else if (r.outcome == Auth.Outcome.LOCKED) {
                                msg = "Too many attempts. Wait " + (r.waitMs / 1000 + 1) + " s.";
                                refresh();
                            } else {
                                msg = "That code is not valid.";
                                refresh();
                            }
                        }
                    });
                }
            }));
            return l;
        }
    }

    // ================================================================== Confirm (re-auth)

    /** Asks for the main credential before a sensitive change, then runs {@code onOk}. */
    public static final class Confirm extends Screen {
        private final Runnable onOk;
        private LockPanel panel;

        public Confirm(Runnable onOk) { this.onOk = onOk; }

        @Override public String title() { return "Confirm"; }

        @Override public void onHidden() { if (panel != null) panel.dispose(); }

        @Override public View build() {
            if (panel != null) panel.dispose();
            panel = new LockPanel(a, LockPanel.CONFIRM, null, new LockPanel.Callback() {
                @Override public void onResult(Auth.Outcome o) {
                    if (o == Auth.Outcome.OK) { a.pop(); onOk.run(); }
                }
            });
            return panel;
        }
    }

    public static void requireConfirm(MainActivity a, Runnable r) { a.push(new Confirm(r)); }

    // ================================================================== secure clipboard

    public static final class SecureClipboard {
        private SecureClipboard() {}

        /** Copies text marked as sensitive (hidden from clipboard previews) and clears it after a timeout. */
        public static void copy(final android.content.Context c, String label, String text) {
            final ClipboardManager cm = c.getSystemService(ClipboardManager.class);
            if (cm == null) return;
            ClipData clip = ClipData.newPlainText(label, text);
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(Build.VERSION.SDK_INT >= 33 ? ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE", true);
            clip.getDescription().setExtras(extras);
            cm.setPrimaryClip(clip);
            int secs = com.shieldlock.app.core.Settings.clipboardClearSeconds(c);
            Ui.toast(c, "Copied. Clipboard clears in " + secs + " s");
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                        ClipData cur = cm.getPrimaryClip();
                        if (cur != null && cur.getDescription().getExtras() != null
                                && cur.getDescription().getExtras().getBoolean(Build.VERSION.SDK_INT >= 33
                                ? ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE")) {
                            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
                            else cm.setPrimaryClip(ClipData.newPlainText("", ""));
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
            }, secs * 1000L);
        }
    }
}
