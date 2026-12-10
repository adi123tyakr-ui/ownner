package com.shieldlock.app.service;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.UserHandle;

import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.Notifier;
import com.shieldlock.app.core.Settings;
import com.shieldlock.app.core.TrustedContacts;

/**
 * Optional device administrator. Policies used: watch-login (count failed screen unlocks) and
 * force-lock (emergency lock can turn the screen off and lock the device). While active, Android
 * requires the owner to deactivate it before uninstalling - a deliberate extra step, never a block:
 * the owner can always deactivate it in Settings > Security > Device admin apps.
 */
public class AdminReceiver extends DeviceAdminReceiver {

    @Override public void onEnabled(Context c, Intent i) {
        EventLog.add(c, EventLog.ADMIN_ENABLED, "Uninstall protection (device admin) enabled");
    }

    @Override public CharSequence onDisableRequested(Context c, Intent i) {
        EventLog.add(c, EventLog.ADMIN_DISABLE_REQUEST, "Someone opened the screen to deactivate device admin");
        return "Turning this off removes ShieldLock's uninstall protection and break-in detection for the device screen lock.";
    }

    @Override public void onDisabled(Context c, Intent i) {
        EventLog.add(c, EventLog.ADMIN_DISABLED, "Device admin was deactivated");
        Notifier.alert(c, Notifier.ID_ADMIN, "Uninstall protection turned off",
                "ShieldLock's device admin was deactivated. If this wasn't you, check your phone.", "protection");
    }

    @Override public void onPasswordFailed(Context c, Intent i, UserHandle user) {
        int n = Settings.integer(c, "device_fail_streak", 0) + 1;
        Settings.set(c, "device_fail_streak", n);
        EventLog.add(c, EventLog.DEVICE_UNLOCK_FAILED, "Wrong device screen-lock attempt (" + n + " in a row)");
        if (n == 5) {
            Notifier.alert(c, Notifier.ID_BREAK_IN, "Repeated screen unlock failures",
                    n + " wrong attempts to unlock this phone.", "intruder");
            TrustedContacts.alertIfEnabled(c, n + " failed attempts to unlock my phone.");
        }
    }

    @Override public void onPasswordSucceeded(Context c, Intent i, UserHandle user) {
        Settings.set(c, "device_fail_streak", 0);
    }
}
