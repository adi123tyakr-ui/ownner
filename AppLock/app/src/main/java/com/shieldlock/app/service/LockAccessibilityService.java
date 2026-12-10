package com.shieldlock.app.service;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import com.shieldlock.app.core.AppLockManager;
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.Notifier;
import com.shieldlock.app.core.Settings;
import com.shieldlock.app.core.SimMonitor;
import com.shieldlock.app.core.Vault;
import com.shieldlock.app.ui.LockActivity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Detects which app comes to the foreground (window-state events only) and shows the lock screen
 * for protected apps. It does not read, store or transmit screen content, with one exception that
 * the owner opts into: when "Protect uninstall" is on, it checks whether a Settings / package
 * installer screen is about ShieldLock itself so it can ask for the PIN first.
 */
public class LockAccessibilityService extends AccessibilityService {

    private static volatile boolean running = false;
    private String current = null;
    private final Set<String> ignored = new HashSet<>();
    private long lastGuardCheck = 0;
    private BroadcastReceiver screenOff, packageAdded, simChanged;

    public static boolean isRunning() { return running; }

    private static final Set<String> GUARDED = new HashSet<>();
    static {
        GUARDED.add("com.android.settings");
        GUARDED.add("com.google.android.packageinstaller");
        GUARDED.add("com.android.packageinstaller");
        GUARDED.add("com.samsung.android.packageinstaller");
        GUARDED.add("com.miui.securitycenter");
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        running = true;
        refreshIgnored();
        Notifier.cancel(this, Notifier.ID_PROTECTION);
        if (Settings.bool(this, "svc_off_logged", false)) {
            EventLog.add(this, EventLog.PROTECTION_ON, "App-lock service turned back on");
        }
        Settings.set(this, "svc_off_logged", false);
        Settings.set(this, "svc_ever_on", true);

        screenOff = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                AppLockManager.clearSessions();
                Vault.lockNow();
                Auth.endSession();
                current = null;
            }
        };
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));

        packageAdded = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false) || i.getData() == null) return;
                String pkg = i.getData().getSchemeSpecificPart();
                if (!Settings.bool(c, Settings.NEW_APP_ALERTS, true) || !Auth.isSetUp(c)) return;
                if (c.getPackageManager().getLaunchIntentForPackage(pkg) != null) Notifier.newApp(c, pkg);
            }
        };
        IntentFilter pf = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        pf.addDataScheme("package");
        registerReceiver(packageAdded, pf);

        simChanged = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { SimMonitor.check(c); }
        };
        IntentFilter sf = new IntentFilter("android.intent.action.SIM_STATE_CHANGED");
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(simChanged, sf, Context.RECEIVER_EXPORTED);
        else registerReceiver(simChanged, sf);
    }

    /** Launcher, system UI and keyboards never count as "leaving" or "entering" an app. */
    private void refreshIgnored() {
        ignored.clear();
        ignored.add(getPackageName());
        ignored.add("com.android.systemui");
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) for (InputMethodInfo i : imm.getInputMethodList()) ignored.add(i.getPackageName());
        launchers.clear();
        for (ResolveInfo ri : getPackageManager().queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)) {
            launchers.add(ri.activityInfo.packageName);
        }
    }

    private final Set<String> launchers = new HashSet<>();

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        int type = e.getEventType();

        if (GUARDED.contains(pkg) && Settings.bool(this, Settings.PROTECT_UNINSTALL, false) && Auth.isSetUp(this)) {
            long now = System.currentTimeMillis();
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || now - lastGuardCheck > 600) {
                lastGuardCheck = now;
                if (aboutShieldLock(e) && !LockActivity.guardUnlockedRecently()) {
                    EventLog.add(this, EventLog.UNINSTALL_ATTEMPT, "Settings/uninstall screen for ShieldLock opened - PIN required", pkg, null);
                    showLock(pkg, LockActivity.MODE_GUARD);
                    return;
                }
            }
        }

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (ignored.contains(pkg)) return;

        if (launchers.contains(pkg)) {
            if (current != null) AppLockManager.markLeft(current);
            current = null;
            return;
        }
        if (!pkg.equals(current)) {
            if (current != null) AppLockManager.markLeft(current);
            current = pkg;
        }
        if (AppLockManager.shouldLock(this, pkg)) {
            showLock(pkg, LockActivity.MODE_APP);
        }
    }

    private void showLock(String pkg, int mode) {
        Intent i = new Intent(this, LockActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(LockActivity.EXTRA_PKG, pkg)
                .putExtra(LockActivity.EXTRA_MODE, mode);
        startActivity(i);
    }

    /** Is the visible Settings / installer screen specifically about ShieldLock? */
    private boolean aboutShieldLock(AccessibilityEvent e) {
        String name = getString(com.shieldlock.app.R.string.app_name);
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        try {
            List<AccessibilityNodeInfo> named = root.findAccessibilityNodeInfosByText(name);
            if (named == null || named.isEmpty()) return false;
            String[] actions = {"Uninstall", "Force stop", "Deactivate", "Use " + name, "Turn off", "Disable"};
            for (String a : actions) {
                List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByText(a);
                if (l != null && !l.isEmpty()) return true;
            }
            return false;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override public void onInterrupt() { }

    @Override public boolean onUnbind(Intent intent) {
        markOff();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        markOff();
        try { unregisterReceiver(screenOff); } catch (RuntimeException ignored2) { }
        try { unregisterReceiver(packageAdded); } catch (RuntimeException ignored2) { }
        try { unregisterReceiver(simChanged); } catch (RuntimeException ignored2) { }
        super.onDestroy();
    }

    private void markOff() {
        if (!running) return;
        running = false;
        if (Auth.isSetUp(this) && !Settings.bool(this, "svc_off_logged", false)) {
            Settings.set(this, "svc_off_logged", true);
            EventLog.add(this, EventLog.PROTECTION_OFF, "App-lock accessibility service was turned off");
            Notifier.protectionOff(this, "The ShieldLock accessibility service was turned off.");
        }
    }
}
