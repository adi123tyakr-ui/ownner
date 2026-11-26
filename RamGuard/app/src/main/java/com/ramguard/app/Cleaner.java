package com.ramguard.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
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
    public static long clean(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean("smart", true)) {
            long[] r = ram(c);
            int threshold = p.getInt("threshold", 35);
            if (r[0] * 100 / Math.max(1, r[1]) >= threshold) return 0;
        }
        Set<String> protectedApps = new HashSet<>(p.getStringSet("protected", new HashSet<String>()));
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        long before = ram(c)[0];
        for (ApplicationInfo ai : c.getPackageManager().getInstalledApplications(0)) {
            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            if (system || ai.packageName.equals(c.getPackageName())
                    || protectedApps.contains(ai.packageName)) continue;
            try { am.killBackgroundProcesses(ai.packageName); } catch (Exception ignored) {}
        }
        try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
        long freed = Math.max(0, ram(c)[0] - before);
        p.edit().putLong("freedTotal", p.getLong("freedTotal", 0) + freed)
                .putLong("lastClean", System.currentTimeMillis()).apply();
        return freed;
    }
}
