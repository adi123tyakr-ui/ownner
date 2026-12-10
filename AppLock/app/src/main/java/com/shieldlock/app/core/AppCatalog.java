package com.shieldlock.app.core;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Installed apps, categories, smart (rule-based) suggestions, risk analysis and usage. */
public final class AppCatalog {
    private AppCatalog() {}

    public static final String[] CATEGORIES = {"Messaging", "Social", "Finance", "Photos & Media", "Email & Work",
            "Shopping", "Browsers", "Games", "System", "Other"};

    public static final class App {
        public final String pkg, label, category;
        public final boolean system;
        public final long installed;

        App(String pkg, String label, String category, boolean system, long installed) {
            this.pkg = pkg; this.label = label; this.category = category; this.system = system; this.installed = installed;
        }
    }

    private static List<App> cache;
    private static long cacheAt;

    public static synchronized List<App> launchable(Context c, boolean refresh) {
        if (!refresh && cache != null && System.currentTimeMillis() - cacheAt < 60_000) return cache;
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, App> map = new LinkedHashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String p = ri.activityInfo.packageName;
            if (p.equals(c.getPackageName()) || map.containsKey(p)) continue;
            ApplicationInfo ai = ri.activityInfo.applicationInfo;
            long inst = 0;
            try { inst = pm.getPackageInfo(p, 0).firstInstallTime; } catch (PackageManager.NameNotFoundException ignored) { }
            String label = String.valueOf(ri.loadLabel(pm));
            map.put(p, new App(p, label, categorize(p, ai), (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0, inst));
        }
        // Settings and the Play Store are worth protecting even if a launcher hides them.
        for (String extra : new String[]{"com.android.settings", "com.android.vending"}) {
            if (map.containsKey(extra)) continue;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(extra, 0);
                map.put(extra, new App(extra, String.valueOf(pm.getApplicationLabel(ai)), "System", true, 0));
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        List<App> list = new ArrayList<>(map.values());
        Collections.sort(list, new Comparator<App>() {
            @Override public int compare(App a, App b) { return a.label.compareToIgnoreCase(b.label); }
        });
        cache = list;
        cacheAt = System.currentTimeMillis();
        return list;
    }

    private static boolean has(String p, String... keys) {
        for (String k : keys) if (p.contains(k)) return true;
        return false;
    }

    /** Category from the app's declared category, refined with well-known package names. */
    public static String categorize(String p, ApplicationInfo ai) {
        p = p.toLowerCase();
        if (has(p, "whatsapp", "telegram", "org.thoughtcrime.securesms", "messenger", "messaging", ".mms", ".sms",
                "viber", "wechat", "line.android", "discord", "skype", "teams", "slack", "signal")) return "Messaging";
        if (has(p, "facebook", "instagram", "twitter", "snapchat", "musically", "tiktok", "linkedin", "reddit",
                "pinterest", "tumblr", "threads", "sharechat", "moj")) return "Social";
        if (has(p, "bank", "wallet", ".pay", "paytm", "phonepe", "paisa", "upi", "finance", "trading", "zerodha",
                "groww", "crypto", "coinbase", "binance", "paypal", "venmo", "cashapp", "revolut", "sbi", "icici",
                "hdfc", "axis")) return "Finance";
        if (has(p, "gallery", "photos", "camera", "video", "music", "player", "youtube", "netflix", "spotify"))
            return "Photos & Media";
        if (has(p, ".gm", "mail", "outlook", "drive", "docs", "office", "notes", "keep", "calendar", "files",
                "filemanager", "dropbox", "onedrive", "notion", "evernote")) return "Email & Work";
        if (has(p, "amazon", "flipkart", "ebay", "myntra", "meesho", "aliexpress", "shop", "store") && !p.equals("com.android.vending"))
            return "Shopping";
        if (has(p, "chrome", "firefox", "browser", "opera", "brave", "duckduckgo", "edge")) return "Browsers";
        if (p.equals("com.android.settings") || p.equals("com.android.vending") || has(p, "packageinstaller"))
            return "System";
        if (ai != null) {
            switch (ai.category) {
                case ApplicationInfo.CATEGORY_GAME: return "Games";
                case ApplicationInfo.CATEGORY_SOCIAL: return "Social";
                case ApplicationInfo.CATEGORY_IMAGE: case ApplicationInfo.CATEGORY_VIDEO: case ApplicationInfo.CATEGORY_AUDIO:
                    return "Photos & Media";
                case ApplicationInfo.CATEGORY_PRODUCTIVITY: return "Email & Work";
                default: break;
            }
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return "System";
        }
        return "Other";
    }

    public static final class Suggestion {
        public final App app;
        public final String reason;
        public final int priority;

        Suggestion(App a, String r, int p) { app = a; reason = r; priority = p; }
    }

    /**
     * Rule-based suggestions: apps that usually hold private data and are not yet locked.
     * Recently installed apps get a small boost. No data leaves the device.
     */
    public static List<Suggestion> suggestions(Context c) {
        Set<String> locked = AppLockManager.lockedApps(c);
        Set<String> trusted = AppLockManager.trustedApps(c);
        List<Suggestion> out = new ArrayList<>();
        long week = System.currentTimeMillis() - 7L * 86_400_000L;
        for (App a : launchable(c, false)) {
            if (locked.contains(a.pkg) || trusted.contains(a.pkg)) continue;
            int pr; String why;
            switch (a.category) {
                case "Finance": pr = 100; why = "Banking/payment app: protects money and OTPs"; break;
                case "Messaging": pr = 90; why = "Private conversations and verification codes"; break;
                case "Photos & Media":
                    if (!a.pkg.contains("photo") && !a.pkg.contains("gallery")) continue;
                    pr = 85; why = "Personal photos and videos"; break;
                case "Social": pr = 80; why = "Personal messages and account access"; break;
                case "Email & Work": pr = 75; why = "Email can reset passwords for your other accounts"; break;
                case "System":
                    if (a.pkg.equals("com.android.settings")) { pr = 70; why = "Stops others changing security settings or uninstalling apps"; break; }
                    if (a.pkg.equals("com.android.vending")) { pr = 60; why = "Prevents unwanted purchases and installs"; break; }
                    continue;
                case "Shopping": pr = 55; why = "Saved cards and addresses"; break;
                default: continue;
            }
            if (a.installed > week && !a.system) { pr += 5; why += " · recently installed"; }
            out.add(new Suggestion(a, why, pr));
        }
        Collections.sort(out, new Comparator<Suggestion>() {
            @Override public int compare(Suggestion x, Suggestion y) { return y.priority - x.priority; }
        });
        return out;
    }

    public static List<App> recentlyInstalled(Context c, int days) {
        long since = System.currentTimeMillis() - days * 86_400_000L;
        List<App> out = new ArrayList<>();
        for (App a : launchable(c, false)) if (!a.system && a.installed > since) out.add(a);
        Collections.sort(out, new Comparator<App>() {
            @Override public int compare(App a, App b) { return Long.compare(b.installed, a.installed); }
        });
        return out;
    }

    // ------------------------------------------------------------------ risk

    public static final class AppRisk {
        public final String pkg, label;
        public final Policies.Risk risk;
        public final List<String> granted;
        public final String installer;

        AppRisk(String pkg, String label, Policies.Risk r, List<String> g, String inst) {
            this.pkg = pkg; this.label = label; risk = r; granted = g; installer = inst;
        }
    }

    private static final Set<String> STORES = new HashSet<>();
    static {
        Collections.addAll(STORES, "com.android.vending", "com.google.android.feedback", "com.amazon.venezia",
                "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.market", "com.heytap.market",
                "com.oppo.market", "com.vivo.appstore", "org.fdroid.fdroid");
    }

    @SuppressWarnings("deprecation")
    public static AppRisk analyze(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        try {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS | PackageManager.GET_SERVICES
                    | PackageManager.GET_RECEIVERS);
            Set<String> granted = new HashSet<>();
            List<String> grantedList = new ArrayList<>();
            if (pi.requestedPermissions != null) {
                for (int i = 0; i < pi.requestedPermissions.length; i++) {
                    boolean g = pi.requestedPermissionsFlags != null
                            && (pi.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                    if (g) { granted.add(pi.requestedPermissions[i]); grantedList.add(pi.requestedPermissions[i]); }
                }
            }
            boolean acc = false, nl = false;
            if (pi.services != null) for (ServiceInfo si : pi.services) {
                if ("android.permission.BIND_ACCESSIBILITY_SERVICE".equals(si.permission)) acc = true;
                if ("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE".equals(si.permission)) nl = true;
            }
            boolean admin = false;
            if (pi.receivers != null) for (android.content.pm.ActivityInfo ri : pi.receivers) {
                if ("android.permission.BIND_DEVICE_ADMIN".equals(ri.permission)) admin = true;
            }
            String inst = null;
            try {
                inst = android.os.Build.VERSION.SDK_INT >= 30 ? pm.getInstallSourceInfo(pkg).getInstallingPackageName()
                        : pm.getInstallerPackageName(pkg);
            } catch (Exception ignored) { }
            boolean system = (pi.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean sideloaded = inst == null || !STORES.contains(inst);
            Policies.Risk r = Policies.assessApp(granted, system, acc, nl, admin, sideloaded);
            return new AppRisk(pkg, String.valueOf(pm.getApplicationLabel(pi.applicationInfo)), r, grantedList, inst);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Usage time (ms) per package over the last {@code days}; empty if usage access is not granted. */
    public static Map<String, Long> usage(Context c, int days) {
        Map<String, Long> out = new HashMap<>();
        if (!DeviceSecurity.usageAccess(c)) return out;
        UsageStatsManager um = c.getSystemService(UsageStatsManager.class);
        if (um == null) return out;
        long end = System.currentTimeMillis();
        Map<String, UsageStats> m = um.queryAndAggregateUsageStats(end - days * 86_400_000L, end);
        if (m == null) return out;
        for (Map.Entry<String, UsageStats> e : m.entrySet()) {
            long t = e.getValue().getTotalTimeInForeground();
            if (t > 0) out.put(e.getKey(), t);
        }
        return out;
    }
}
