package com.shieldlock.app.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.core.Notifier;
import com.shieldlock.app.core.SimMonitor;

/** After boot or an app update: restore notifications/jobs and check that protection is on. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        Notifier.createChannels(c);
        CheckupJobService.schedule(c);
        if (!Auth.isSetUp(c)) return;
        SimMonitor.check(c);
        if (Emergency.isActive(c)) Notifier.emergencyActive(c);
        if (!DeviceSecurity.accessibilityEnabled(c)) {
            Notifier.protectionOff(c, "The app-lock service is not enabled.");
        }
    }
}
