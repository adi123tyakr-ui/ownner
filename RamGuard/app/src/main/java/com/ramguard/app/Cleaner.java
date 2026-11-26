package com.ramguard.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.os.Build;
import java.util.HashSet;
import java.util.Set;

public class Cleaner {
    public static final String PREFS = "rg";

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Returns {availMB, totalMB}. */
    public static long[] ram(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return new long[]{mi.availMem / 1048576L, mi.totalMem / 1048576L};
    }

    /** Kills background processes of user apps except protected ones. Returns freed MB (>=0). */
    public static final int NORMAL = 0, FORCE = 1, GAME = 2;

    public static boolean isGame(ApplicationInfo ai) {
        if (Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME) return true;
        return (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
    }

    public static boolean hasUsageAccess(Context c) {
        android.app.AppOpsManager a = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        int m = a.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName());
        return m == android.app.AppOpsManager.MODE_ALLOWED;
    }

    /** Package currently in foreground (needs Usage access), or null. */
    public static String foreground(Context c) {
        if (!hasUsageAccess(c)) return null;
        UsageStatsManager u = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        long now = System.currentTimeMillis();
        UsageEvents ev = u.queryEvents(now - 60_000, now);
        UsageEvents.Event e = new UsageEvents.Event();
        String last = null;
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) last = e.getPackageName();
        }
        return last;
    }

    public static boolean isGamePkg(Context c, String pkg) {
        try { return isGame(c.getPackageManager().getApplicationInfo(pkg, 0)); }
        catch (Exception e) { return false; }
    }

    public static long clean(Context c) { return clean(c, NORMAL, null); }

    public static long clean(Context c, int mode, String keepPkg) {
        SharedPreferences p = prefs(c);
        if (mode != FORCE) {
            p.edit().putLong("lastCheck", System.currentTimeMillis()).apply();
            boolean smart = p.getBoolean("smart", false);
            int threshold = p.getInt("threshold", 35);
            if (mode == GAME) { smart = true; threshold = Math.max(threshold, 50); }
            long[] r = ram(c);
            if (smart && r[0] * 100 / Math.max(1, r[1]) >= threshold) return 0;
        }
        boolean keepGames = p.getBoolean("keepGames", true);
        Set<String> protectedApps = new HashSet<>(p.getStringSet("protected", new HashSet<String>()));
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        long before = ram(c)[0];
        int tried = 0;
        for (ApplicationInfo ai : c.getPackageManager().getInstalledApplications(0)) {
            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            if (system || ai.packageName.equals(c.getPackageName())
                    || protectedApps.contains(ai.packageName)
                    || ai.packageName.equals(keepPkg)
                    || (keepGames && isGame(ai))) continue;
            try { am.killBackgroundProcesses(ai.packageName); tried++; } catch (Exception ignored) {}
        }
        try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
        long freed = Math.max(0, ram(c)[0] - before);
        p.edit().putLong("freedTotal", p.getLong("freedTotal", 0) + freed)
                .putLong("lastClean", System.currentTimeMillis())
                .putLong("lastFreed", freed).putInt("lastTried", tried).apply();
        return freed;
    }
}
