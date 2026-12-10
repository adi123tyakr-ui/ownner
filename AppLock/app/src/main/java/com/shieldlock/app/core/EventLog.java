package com.shieldlock.app.core;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Encrypted security timeline (max 500 entries). Never contains secrets or PIN digits. */
public final class EventLog {
    private EventLog() {}

    public static final String UNLOCK_FAILED = "unlock_failed";
    public static final String UNLOCK_OK = "unlock_ok";
    public static final String LOCKOUT = "lockout";
    public static final String INTRUDER_PHOTO = "intruder_photo";
    public static final String DECOY_USED = "decoy_used";
    public static final String EMERGENCY_ON = "emergency_on";
    public static final String EMERGENCY_OFF = "emergency_off";
    public static final String PROTECTION_OFF = "protection_off";
    public static final String PROTECTION_ON = "protection_on";
    public static final String ADMIN_DISABLE_REQUEST = "admin_disable_request";
    public static final String ADMIN_DISABLED = "admin_disabled";
    public static final String ADMIN_ENABLED = "admin_enabled";
    public static final String DEVICE_UNLOCK_FAILED = "device_unlock_failed";
    public static final String SIM_CHANGED = "sim_changed";
    public static final String TAMPER = "tamper";
    public static final String PERMISSION_LOST = "permission_lost";
    public static final String BACKUP = "backup";
    public static final String RESTORE = "restore";
    public static final String CONFIG_CHANGED = "config_changed";
    public static final String UNINSTALL_ATTEMPT = "uninstall_attempt";
    public static final String CHECKUP = "checkup";
    public static final String THEFT_MODE = "theft_mode";
    public static final String RECOVERY_USED = "recovery_used";

    private static final int MAX = 500;

    public static final class Event {
        public final long time;
        public final String type, message, pkg, photo;

        Event(JSONObject o) {
            time = o.optLong("t");
            type = o.optString("type");
            message = o.optString("msg");
            pkg = o.optString("pkg", null);
            photo = o.optString("photo", null);
        }

        /** 0 = info, 1 = warning, 2 = critical. */
        public int severity() { return EventLog.severity(type); }
    }

    public static int severity(String type) {
        switch (type) {
            case INTRUDER_PHOTO: case EMERGENCY_ON: case ADMIN_DISABLED: case SIM_CHANGED:
            case TAMPER: case PROTECTION_OFF: case LOCKOUT: case THEFT_MODE: case UNINSTALL_ATTEMPT:
                return 2;
            case UNLOCK_FAILED: case DEVICE_UNLOCK_FAILED: case ADMIN_DISABLE_REQUEST: case PERMISSION_LOST:
            case DECOY_USED: case RECOVERY_USED:
                return 1;
            default:
                return 0;
        }
    }

    public static void add(Context c, String type, String message) { add(c, type, message, null, null); }

    public static synchronized void add(Context c, String type, String message, String pkg, String photo) {
        SecureStore s = SecureStore.get(c, "events");
        JSONArray a = s.getArray("e");
        try {
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("type", type);
            o.put("msg", message);
            if (pkg != null) o.put("pkg", pkg);
            if (photo != null) o.put("photo", photo);
            a.put(o);
            JSONArray trimmed = a;
            if (a.length() > MAX) {
                trimmed = new JSONArray();
                for (int i = a.length() - MAX; i < a.length(); i++) trimmed.put(a.get(i));
            }
            s.put("e", trimmed);
        } catch (Exception ignored) {
        }
    }

    /** Newest first. */
    public static synchronized List<Event> all(Context c) {
        JSONArray a = SecureStore.get(c, "events").getArray("e");
        List<Event> out = new ArrayList<>();
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(new Event(o));
        }
        return out;
    }

    public static List<Event> ofTypes(Context c, String... types) {
        List<Event> out = new ArrayList<>();
        for (Event e : all(c)) for (String t : types) if (t.equals(e.type)) { out.add(e); break; }
        return out;
    }

    public static int countSince(Context c, String type, long since) {
        int n = 0;
        for (Event e : all(c)) if (e.time >= since && e.type.equals(type)) n++;
        return n;
    }

    public static synchronized void clear(Context c) { SecureStore.get(c, "events").put("e", new JSONArray()); }
}
