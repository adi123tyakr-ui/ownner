package com.shieldlock.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.AppLabels;
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.CryptoCore;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.core.IntruderCamera;
import com.shieldlock.app.core.Policies;
import com.shieldlock.app.core.Settings;

import java.util.List;

import static com.shieldlock.app.ui.Theme.dp;

/**
 * The lock screen UI shared by every place that asks for a credential. All verification runs on a
 * background thread (PBKDF2) and goes through {@link Auth}, which enforces the brute-force
 * cooldown, logs events and raises alerts.
 */
public final class LockPanel extends LinearLayout {

    public static final int APP = 0, SELF = 1, GUARD = 2, VAULT = 3, CONFIRM = 4, EMERGENCY_EXIT = 5;

    public interface Callback { void onResult(Auth.Outcome outcome); }

    private final Activity a;
    private final int mode;
    private final String pkg;
    private final Callback cb;
    private final TextView status;
    private PinPad pad;
    private PatternView pattern;
    private EditText pwd;
    private View pwdBtn;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean busy = false;
    private CancellationSignal bioSignal;

    public LockPanel(Activity act, int mode, String pkg, Callback cb) {
        super(act);
        this.a = act; this.mode = mode; this.pkg = pkg; this.cb = cb;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(dp(24), dp(24), dp(24), dp(24));

        // header
        View head;
        String title, sub;
        if ((mode == APP || mode == GUARD) && pkg != null) {
            ImageView iv = new ImageView(act);
            try {
                Drawable d = act.getPackageManager().getApplicationIcon(pkg);
                iv.setImageDrawable(d);
            } catch (PackageManager.NameNotFoundException e) {
                iv.setImageResource(R.drawable.ic_lock);
                iv.setImageTintList(android.content.res.ColorStateList.valueOf(Theme.text));
            }
            iv.setLayoutParams(Ui.lp(dp(72), dp(72)));
            head = iv;
            title = mode == GUARD ? "Confirm it's you" : AppLabels.label(act, pkg);
            sub = mode == GUARD ? "This screen can remove ShieldLock protection" : "Locked by ShieldLock";
        } else if (mode == VAULT) {
            head = new Views.PulseIcon(act, R.drawable.ic_vault, Theme.accent);
            head.setLayoutParams(Ui.lp(dp(96), dp(96)));
            title = "Private Vault";
            sub = Auth.hasSecondary(act, "vault_hash") ? "Enter your vault PIN" : "Enter your " + Auth.typeName(act) + " to open the vault";
        } else if (mode == EMERGENCY_EXIT) {
            head = new Views.PulseIcon(act, R.drawable.ic_emergency, Theme.RED);
            head.setLayoutParams(Ui.lp(dp(96), dp(96)));
            title = "Turn off emergency lock";
            sub = Auth.hasSecondary(act, "recovery_pin_hash") ? "Enter your Recovery PIN" : "Enter your " + Auth.typeName(act);
        } else {
            Views.ShieldView sv = new Views.ShieldView(act);
            sv.setState(Emergency.isActive(act) ? 2 : 0);
            sv.setLayoutParams(Ui.lp(dp(110), dp(110)));
            head = sv;
            title = mode == CONFIRM ? "Confirm your " + Auth.typeName(act) : "ShieldLock";
            sub = mode == CONFIRM ? "Required before changing security settings" : "Enter your " + Auth.typeName(act) + " to continue";
        }
        addView(head);
        TextView t = Ui.h2(act, title);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(14), 0, dp(4));
        addView(t);
        TextView s = Ui.body(act, sub);
        s.setGravity(Gravity.CENTER);
        addView(s);

        if (Emergency.theftModeActive(act) && (mode == APP || mode == SELF || mode == GUARD)) {
            String msg = Settings.str(act, Settings.OWNER_MESSAGE, "");
            addView(Ui.margin(Ui.banner(act, Theme.RED, R.drawable.ic_emergency, "This phone is reported lost",
                    msg.isEmpty() ? "Please contact the owner." : msg, null, null), 0, 12, 0, 0));
        }
        if (IntruderCamera.allowed(act) && mode != CONFIRM && mode != EMERGENCY_EXIT) {
            LinearLayout notice = Ui.row(act);
            notice.setGravity(Gravity.CENTER);
            notice.addView(Ui.icon(act, R.drawable.ic_camera, Theme.AMBER, 16));
            TextView nt = Ui.caption(act, "  Intruder photo is on: a front-camera photo is taken after "
                    + Settings.intruderThreshold(act) + " wrong attempts.");
            nt.setTextColor(Theme.AMBER);
            notice.addView(nt);
            notice.setPadding(0, dp(10), 0, 0);
            addView(notice);
        }

        status = Ui.text(act, "", 14, Theme.RED, Ui.MEDIUM);
        status.setGravity(Gravity.CENTER);
        status.setMinHeight(dp(36));
        status.setPadding(0, dp(10), 0, dp(4));
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(status);

        buildInput();
        buildFooter();
        refreshLockout();
    }

    private boolean usePin() {
        if (mode == VAULT && Auth.hasSecondary(a, "vault_hash")) return true;
        if (mode == EMERGENCY_EXIT && Auth.hasSecondary(a, "recovery_pin_hash")) return true;
        return Auth.PIN.equals(Auth.type(a));
    }

    private void buildInput() {
        String type = usePin() ? Auth.PIN : Auth.typeName(a);
        if (Auth.PIN.equals(type)) {
            boolean secondaries = Auth.hasSecondary(a, "decoy_hash") || Auth.hasSecondary(a, "emergency_hash");
            // Auto-submit at the main PIN length only when no other PIN of a different purpose could be typed here.
            boolean separatePin = (mode == VAULT && Auth.hasSecondary(a, "vault_hash"))
                    || (mode == EMERGENCY_EXIT && Auth.hasSecondary(a, "recovery_pin_hash"));
            boolean mainModes = mode == APP || mode == SELF || mode == GUARD;
            int auto = separatePin || (mainModes && secondaries) ? 0 : Auth.pinLength(a);
            pad = new PinPad(a, auto, Settings.bool(a, Settings.RANDOM_KEYPAD, false));
            pad.setListener(new PinPad.Listener() {
                @Override public void onSubmit(char[] pin) { submit(pin); }
            });
            addView(pad);
        } else if (Auth.PATTERN.equals(type)) {
            pattern = new PatternView(a, Settings.bool(a, Settings.INVISIBLE_PATTERN, false));
            pattern.setListener(new PatternView.Listener() {
                @Override public void onPattern(List<Integer> nodes) {
                    if (nodes.size() < 4) { status.setText("Connect at least 4 dots"); pattern.showError(); return; }
                    submit(Policies.patternToSecret(nodes).toCharArray());
                }
            });
            addView(pattern);
        } else {
            pwd = Ui.input(a, "Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            pwd.setImeOptions(EditorInfo.IME_ACTION_DONE);
            pwd.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) { submitPwd(); return true; }
            });
            addView(pwd);
            pwdBtn = Ui.primary(a, "Unlock", new OnClickListener() {
                @Override public void onClick(View v) { submitPwd(); }
            });
            addView(pwdBtn);
        }
    }

    private void submitPwd() {
        if (pwd == null) return;
        char[] c = new char[pwd.length()];
        pwd.getText().getChars(0, c.length, c, 0);
        pwd.setText("");
        if (c.length == 0) return;
        submit(c);
    }

    private void buildFooter() {
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER);
        boolean bioMode = mode == APP || mode == SELF || mode == GUARD || mode == VAULT;
        if (bioMode && Bio.supported(a) && Auth.biometricAllowed(a)
                && !(mode == VAULT && Auth.hasSecondary(a, "vault_hash"))) {
            View bio = Ui.listRow(a, R.drawable.ic_fingerprint, Theme.accent, "Use fingerprint / face", null, null,
                    new OnClickListener() { @Override public void onClick(View v) { startBio(); } });
            addView(Ui.margin(bio, 0, 8, 0, 0));
            if (mode == APP || mode == SELF) post(new Runnable() { @Override public void run() { startBio(); } });
        }
        if (mode == APP || mode == GUARD) {
            row.addView(Ui.ghost(a, "Forgot?", new OnClickListener() {
                @Override public void onClick(View v) {
                    a.startActivity(new Intent(a, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(MainActivity.EXTRA_SCREEN, "recover"));
                }
            }));
        } else if (mode == SELF) {
            row.addView(Ui.ghost(a, "Forgot? Use recovery code", new OnClickListener() {
                @Override public void onClick(View v) { cb.onResult(null); } // null = recovery requested
            }));
        }
        if (row.getChildCount() > 0) addView(row);
    }

    private void startBio() {
        if (!Auth.biometricAllowed(a)) return;
        if (bioSignal != null) bioSignal.cancel();
        bioSignal = Bio.prompt(a, mode == APP && pkg != null ? "Unlock " + AppLabels.label(a, pkg) : "Unlock ShieldLock",
                "Use your fingerprint or face", new Bio.Callback() {
                    @Override public void onSuccess() {
                        Auth.resetFailures(a);
                        success(Auth.Outcome.OK);
                    }
                    @Override public void onFail(String m) { if (m != null) status.setText(m); }
                });
    }

    private void submit(final char[] secret) {
        if (busy) { CryptoCore.wipe(secret); return; }
        busy = true;
        status.setTextColor(Theme.textDim);
        status.setText("Checking…");
        new Thread(new Runnable() {
            @Override public void run() {
                final Auth.Result r;
                switch (mode) {
                    case VAULT: r = Auth.verifyVault(a, secret); break;
                    case CONFIRM: r = Auth.verifyPrimary(a, secret, "settings confirmation"); break;
                    case EMERGENCY_EXIT: r = Auth.verifyRecoveryPin(a, secret); break;
                    default: r = Auth.verify(a, secret, mode == SELF ? null : pkg);
                }
                h.post(new Runnable() { @Override public void run() { busy = false; handle(r); } });
            }
        }, "verify").start();
    }

    private void handle(Auth.Result r) {
        switch (r.outcome) {
            case OK:
                success(Auth.Outcome.OK);
                return;
            case DECOY:
                if (mode == SELF || mode == APP) { success(Auth.Outcome.DECOY); return; }
                showWrong(0);
                return;
            case EMERGENCY:
                showWrong(0); // deliberately indistinguishable from a wrong PIN
                return;
            case LOCKED:
                refreshLockout();
                return;
            default:
                showWrong(r.failures);
                if (r.failures > 0 && IntruderCamera.allowed(a) && r.failures % Settings.intruderThreshold(a) == 0) {
                    IntruderCamera.capture(a, mode == SELF ? null : pkg, r.failures);
                }
                if (r.waitMs > 0) refreshLockout();
        }
    }

    private void showWrong(int failures) {
        status.setTextColor(Theme.RED);
        String what = usePin() ? "PIN" : Auth.typeName(a);
        status.setText("Wrong " + what + (failures >= 3 ? " · " + failures + " attempts" : ""));
        if (pad != null) pad.error();
        if (pattern != null) pattern.showError();
    }

    private void success(Auth.Outcome o) {
        if (bioSignal != null) bioSignal.cancel();
        status.setTextColor(Theme.GREEN);
        status.setText("Unlocked");
        cb.onResult(o);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() { refreshLockout(); }
    };

    private void refreshLockout() {
        long wait = Auth.lockedForMs(a);
        boolean locked = wait > 0;
        if (pad != null) pad.setLocked(locked);
        if (pattern != null) pattern.setLocked(locked);
        if (pwd != null) { pwd.setEnabled(!locked); pwdBtn.setEnabled(!locked); }
        h.removeCallbacks(tick);
        if (locked) {
            status.setTextColor(Theme.AMBER);
            long s = (wait + 999) / 1000;
            status.setText("Too many attempts. Try again in " + (s >= 60 ? (s / 60) + " min " + (s % 60) + " s" : s + " s"));
            h.postDelayed(tick, 1000);
        } else if (status.getText().toString().startsWith("Too many")) {
            status.setText("");
        }
    }

    public void dispose() {
        h.removeCallbacks(tick);
        if (bioSignal != null) bioSignal.cancel();
    }
}
