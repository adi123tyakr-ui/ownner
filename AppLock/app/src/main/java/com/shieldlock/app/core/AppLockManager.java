package com.shieldlock.app.core;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which apps are protected (per security profile), unlock sessions, schedules and trusted
 * conditions. Unlock sessions are kept in memory only: if the process dies, every app relocks.
 */
public final class AppLockManager {
    private AppLockManager() {}

    private static SecureStore st(Context c) { return SecureStore.get(c, "main"); }

    private static final Map<String, Long> UNLOCKED_AT = new HashMap<>();
    private static final Map<String, Long> LEFT_AT = new HashMap<>();

    // ------------------------------------------------------------------ profiles

    public static final String DEFAULT_PROFILE = "Default";

    public static String activeProfile(Context c) { return st(c).getString("profile", DEFAULT_PROFILE); }

    public static List<String> profiles(Context c) {
        JSONObject p = st(c).getObject("profiles");
        List<String> out = new ArrayList<>();
        out.add(DEFAULT_PROFILE);
        Iterator<String> it = p.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (!DEFAULT_PROFILE.equals(k)) out.add(k);
        }
        return out;
    }

    public static synchronized Set<String> lockedApps(Context c) {
        JSONArray a = st(c).getObject("profiles").optJSONArray(activeProfile(c));
        Set<String> s = new LinkedHashSet<>();
        if (a != null) for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
        return s;
    }

    private static synchronized void saveLocked(Context c, String profile, Set<String> set) {
        JSONObject p = st(c).getObject("profiles");
        JSONArray a = new JSONArray();
        for (String s : set) a.put(s);
        try { p.put(profile, a); } catch (Exception ignored) { }
        st(c).put("profiles", p);
    }

    public static void addProfile(Context c, String name) {
        if (name == null || name.trim().isEmpty()) return;
        saveLocked(c, name.trim(), new LinkedHashSet<String>(lockedApps(c)));
        EventLog.add(c, EventLog.CONFIG_CHANGED, "Security profile \"" + name.trim() + "\" created");
    }

    public static void deleteProfile(Context c, String name) {
        if (DEFAULT_PROFILE.equals(name)) return;
        JSONObject p = st(c).getObject("profiles");
        p.remove(name);
        st(c).put("profiles", p);
        if (name.equals(activeProfile(c))) st(c).put("profile", DEFAULT_PROFILE);
    }

    public static void switchProfile(Context c, String name) {
        st(c).put("profile", name);
        clearSessions();
        EventLog.add(c, EventLog.CONFIG_CHANGED, "Switched to security profile \"" + name + "\"");
    }

    // ------------------------------------------------------------------ protected apps

    public static boolean isLocked(Context c, String pkg) { return lockedApps(c).contains(pkg); }

    public static void setLocked(Context c, String pkg, boolean locked) {
        Set<String> s = lockedApps(c);
        boolean changed = locked ? s.add(pkg) : s.remove(pkg);
        if (changed) {
            saveLocked(c, activeProfile(c), s);
            if (!locked) EventLog.add(c, EventLog.CONFIG_CHANGED, "Lock removed from " + AppLabels.label(c, pkg), pkg, null);
        }
    }

    public static void setLockedMany(Context c, Set<String> pkgs, boolean locked) {
        Set<String> s = lockedApps(c);
        Set<String> trusted = trustedApps(c);
        for (String p : pkgs) {
            if (locked && trusted.contains(p)) continue;
            if (locked) s.add(p); else s.remove(p);
        }
        saveLocked(c, activeProfile(c), s);
        EventLog.add(c, EventLog.CONFIG_CHANGED, (locked ? "Locked " : "Unlocked ") + pkgs.size() + " apps");
    }

    public static Set<String> trustedApps(Context c) { return st(c).getSet("trusted_apps"); }

    public static void setTrusted(Context c, String pkg, boolean trusted) {
        Set<String> s = trustedApps(c);
        if (trusted) s.add(pkg); else s.remove(pkg);
        st(c).putSet("trusted_apps", s);
        if (trusted) setLocked(c, pkg, false);
    }

    // ------------------------------------------------------------------ sessions

    public static synchronized void markUnlocked(String pkg) {
        UNLOCKED_AT.put(pkg, System.currentTimeMillis());
        LEFT_AT.remove(pkg);
    }

    public static synchronized void markLeft(String pkg) {
        if (UNLOCKED_AT.containsKey(pkg)) LEFT_AT.put(pkg, System.currentTimeMillis());
    }

    public static synchronized void clearSessions() {
        UNLOCKED_AT.clear();
        LEFT_AT.clear();
    }

    public static synchronized int openSessions() { return UNLOCKED_AT.size(); }

    /** Decision used by the accessibility service each time an app comes to the foreground. */
    public static boolean shouldLock(Context c, String pkg) {
        if (!Auth.isSetUp(c) || !isLocked(c, pkg)) return false;
        long unlocked, left;
        synchronized (AppLockManager.class) {
            Long u = UNLOCKED_AT.get(pkg), l = LEFT_AT.get(pkg);
            unlocked = u == null ? 0 : u;
            left = l == null ? 0 : l;
        }
        if (Emergency.isActive(c)) {
            return Policies.needsLock(true, true, false, Policies.RELOCK_ON_EXIT, 0, unlocked, left, System.currentTimeMillis());
        }
        return Policies.needsLock(true, scheduleAllows(c), trustedConditionMet(c),
                Settings.relockMode(c), Settings.relockDelay(c), unlocked, left, System.currentTimeMillis());
    }

    // ------------------------------------------------------------------ schedules

    public static List<Policies.Schedule> schedules(Context c) {
        JSONArray a = st(c).getArray("schedules");
        List<Policies.Schedule> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Policies.Schedule s = Policies.Schedule.parse(a.optString(i));
            if (s != null) out.add(s);
        }
        return out;
    }

    public static void saveSchedules(Context c, List<Policies.Schedule> list) {
        JSONArray a = new JSONArray();
        for (Policies.Schedule s : list) a.put(s.serialize());
        st(c).put("schedules", a);
    }

    /** With scheduling on, apps are locked only inside one of the configured windows. */
    public static boolean scheduleAllows(Context c) {
        if (!Settings.bool(c, Settings.SCHEDULE_ENABLED, false)) return true;
        List<Policies.Schedule> list = schedules(c);
        if (list.isEmpty()) return true;
        Calendar now = Calendar.getInstance();
        for (Policies.Schedule s : list) if (s.activeAt(now)) return true;
        return false;
    }

    // ------------------------------------------------------------------ trusted Wi-Fi

    public static Set<String> trustedWifi(Context c) { return st(c).getSet("trusted_wifi"); }

    public static void setTrustedWifi(Context c, Set<String> ssids) { st(c).putSet("trusted_wifi", ssids); }

    /** Current Wi-Fi name, or null if unknown (Android requires location permission for it). */
    @SuppressWarnings("deprecation")
    public static String currentSsid(Context c) {
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null;
        WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm == null) return null;
        WifiInfo info = wm.getConnectionInfo();
        if (info == null) return null;
        String s = info.getSSID();
        if (s == null || s.contains("unknown ssid")) return null;
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) s = s.substring(1, s.length() - 1);
        return s;
    }

    public static boolean trustedConditionMet(Context c) {
        if (!Settings.bool(c, Settings.TRUSTED_WIFI_ENABLED, false)) return false;
        String ssid = currentSsid(c);
        return ssid != null && trustedWifi(c).contains(ssid);
    }
}
