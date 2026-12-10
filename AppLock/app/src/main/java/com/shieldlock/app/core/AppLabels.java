package com.shieldlock.app.core;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.util.HashMap;
import java.util.Map;

public final class AppLabels {
    private AppLabels() {}

    private static final Map<String, String> CACHE = new HashMap<>();

    public static synchronized String label(Context c, String pkg) {
        if (pkg == null) return "";
        String l = CACHE.get(pkg);
        if (l != null) return l;
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            l = String.valueOf(pm.getApplicationLabel(ai));
        } catch (PackageManager.NameNotFoundException e) {
            l = pkg;
        }
        CACHE.put(pkg, l);
        return l;
    }
}
