package com.shieldlock.app.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.shieldlock.app.core.AppLabels;
import com.shieldlock.app.core.AppLockManager;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.core.Notifier;

/** Handles notification actions and the home-screen widget (explicit, non-exported). */
public class ActionReceiver extends BroadcastReceiver {
    public static final String ACTION_LOCK_APP = "com.shieldlock.app.LOCK_APP";
    public static final String ACTION_PANIC = "com.shieldlock.app.PANIC";

    @Override public void onReceive(Context c, Intent i) {
        if (ACTION_LOCK_APP.equals(i.getAction())) {
            String pkg = i.getStringExtra("pkg");
            if (pkg == null) return;
            AppLockManager.setLocked(c, pkg, true);
            Notifier.cancel(c, Notifier.ID_NEW_APP_BASE + (pkg.hashCode() & 0xfff));
            Notifier.status(c, Notifier.ID_NEW_APP_BASE + (pkg.hashCode() & 0xfff), "App locked",
                    AppLabels.label(c, pkg) + " is now protected.", "apps");
        } else if (ACTION_PANIC.equals(i.getAction())) {
            if (!Emergency.isActive(c)) {
                Emergency.activate(c, "Home-screen widget");
                EmergencyActions.lockScreenIfAllowed(c);
            }
        }
    }
}
