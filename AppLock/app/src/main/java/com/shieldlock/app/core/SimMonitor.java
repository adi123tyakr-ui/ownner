package com.shieldlock.app.core;

import android.content.Context;
import android.telephony.TelephonyManager;

/**
 * SIM change detection without phone-identity permissions: compares SIM state, operator code and
 * country with the values recorded when the owner enabled the feature. Android 10+ hides SIM
 * serial numbers from ordinary apps, so swapping two SIMs of the same operator cannot be detected.
 */
public final class SimMonitor {
    private SimMonitor() {}

    public static String fingerprint(Context c) {
        TelephonyManager tm = c.getSystemService(TelephonyManager.class);
        if (tm == null) return "no-telephony";
        int state = tm.getSimState();
        if (state != TelephonyManager.SIM_STATE_READY) {
            return state == TelephonyManager.SIM_STATE_ABSENT ? "absent" : "state:" + state;
        }
        return "ready:" + tm.getSimOperator() + ":" + tm.getSimCountryIso();
    }

    public static String describe(Context c) {
        TelephonyManager tm = c.getSystemService(TelephonyManager.class);
        if (tm == null) return "No telephony on this device";
        if (tm.getSimState() == TelephonyManager.SIM_STATE_ABSENT) return "No SIM inserted";
        if (tm.getSimState() != TelephonyManager.SIM_STATE_READY) return "SIM not ready";
        String name = tm.getSimOperatorName();
        if (name == null || name.isEmpty()) name = tm.getSimOperator();
        if (name == null || name.isEmpty()) name = "Unknown carrier";
        String iso = tm.getSimCountryIso();
        return iso == null || iso.isEmpty() ? name : name + " (" + iso.toUpperCase() + ")";
    }

    /** Records the current SIM as the trusted one. */
    public static void trustCurrent(Context c) { Settings.set(c, "sim_fp", fingerprint(c)); }

    /** Returns true if a change was detected (and alerts were raised). */
    public static boolean check(Context c) {
        if (!Settings.bool(c, Settings.SIM_ALERTS, false)) return false;
        String now = fingerprint(c);
        String known = Settings.str(c, "sim_fp", null);
        if (known == null) { Settings.set(c, "sim_fp", now); return false; }
        if (now.equals(known) || now.startsWith("state:")) return false; // transient states are ignored
        String last = Settings.str(c, "sim_alerted_fp", "");
        if (now.equals(last)) return false; // already alerted for this SIM
        Settings.set(c, "sim_alerted_fp", now);
        String msg = "absent".equals(now) ? "The SIM card was removed." : "A different SIM card was inserted: " + describe(c) + ".";
        EventLog.add(c, EventLog.SIM_CHANGED, msg);
        Notifier.alert(c, Notifier.ID_SIM, "SIM card changed", msg + " If this wasn't you, open ShieldLock.", "theft");
        TrustedContacts.alertIfEnabled(c, "SIM change detected on my phone. " + msg);
        return true;
    }
}
