package com.shieldlock.app.core;

import android.content.ComponentName;
import android.content.Context;
import android.service.quicksettings.TileService;

import com.shieldlock.app.service.EmergencyTileService;
import com.shieldlock.app.service.EmergencyWidget;

/**
 * Emergency lock: clears every unlock session, forces "relock on exit" for all protected apps,
 * ignores schedules and trusted Wi-Fi, locks the vault and switches ShieldLock's notifications to
 * private. Leaving emergency mode requires the Recovery PIN (or the main credential if no
 * Recovery PIN is set).
 */
public final class Emergency {
    private Emergency() {}

    public static boolean isActive(Context c) {
        if (!Settings.bool(c, "emergency_active", false)) return false;
        long until = Settings.lng(c, "emergency_until", 0);
        if (until > 0 && System.currentTimeMillis() > until) { // temporary security mode expired
            deactivate(c);
            return false;
        }
        return true;
    }

    /** Remaining time of a temporary security mode, or 0 if not temporary. */
    public static long temporaryRemainingMs(Context c) {
        long until = Settings.lng(c, "emergency_until", 0);
        return until <= 0 ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    /** Temporary security mode: the emergency protections for a fixed time, without contact alerts. */
    public static void activateTemporary(Context c, int minutes) {
        Settings.set(c, "emergency_active", true);
        Settings.set(c, "emergency_at", System.currentTimeMillis());
        Settings.set(c, "emergency_until", System.currentTimeMillis() + minutes * 60_000L);
        AppLockManager.clearSessions();
        Vault.lockNow();
        EventLog.add(c, EventLog.EMERGENCY_ON, "Temporary security mode for " + minutes + " min");
        Notifier.emergencyActive(c);
        refreshSurfaces(c);
    }

    public static long activatedAt(Context c) { return Settings.lng(c, "emergency_at", 0); }

    public static void activate(Context c, String reason) {
        Settings.set(c, "emergency_until", 0L);
        Settings.set(c, "emergency_active", true);
        Settings.set(c, "emergency_at", System.currentTimeMillis());
        AppLockManager.clearSessions();
        Vault.lockNow();
        Auth.endSession();
        EventLog.add(c, EventLog.EMERGENCY_ON, reason);
        Notifier.emergencyActive(c);
        refreshSurfaces(c);
        TrustedContacts.alertIfEnabled(c, "Emergency lock was activated on my phone (" + reason + ").");
    }

    public static void deactivate(Context c) {
        Settings.set(c, "emergency_active", false);
        Settings.set(c, "emergency_until", 0L);
        Settings.set(c, "theft_mode", false);
        EventLog.add(c, EventLog.EMERGENCY_OFF, "Emergency lock turned off");
        Notifier.cancel(c, Notifier.ID_EMERGENCY);
        refreshSurfaces(c);
    }

    /** Lost-device mode = emergency lock + owner message on every lock screen + contact alert. */
    public static void theftMode(Context c, String ownerMessage) {
        Settings.set(c, "theft_mode", true);
        if (ownerMessage != null) Settings.set(c, Settings.OWNER_MESSAGE, ownerMessage);
        EventLog.add(c, EventLog.THEFT_MODE, "Lost-device mode enabled");
        activate(c, "Lost-device mode");
    }

    public static boolean theftModeActive(Context c) { return Settings.bool(c, "theft_mode", false); }

    public static void refreshSurfaces(Context c) {
        try {
            TileService.requestListeningState(c, new ComponentName(c, EmergencyTileService.class));
        } catch (RuntimeException ignored) {
        }
        EmergencyWidget.updateAll(c);
    }
}
