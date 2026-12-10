package com.shieldlock.app.service;

import android.app.admin.DevicePolicyManager;
import android.content.Context;

import com.shieldlock.app.core.DeviceSecurity;

public final class EmergencyActions {
    private EmergencyActions() {}

    /** If device admin (force-lock policy) is active, lock the device screen immediately. */
    public static boolean lockScreenIfAllowed(Context c) {
        if (!DeviceSecurity.adminActive(c)) return false;
        DevicePolicyManager dpm = c.getSystemService(DevicePolicyManager.class);
        try {
            dpm.lockNow();
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }
}
