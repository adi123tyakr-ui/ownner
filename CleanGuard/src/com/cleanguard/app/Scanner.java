package com.cleanguard.app;

import android.app.admin.DevicePolicyManager;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Offline heuristic scanner. It has NO virus-signature database, so it cannot prove an app is
 * malware or clean. It flags risky behaviour (sideloading, powerful permissions, signature
 * mismatch) and matches hashes against a list the user provides.
 */
final class Scanner {
    private Scanner() {}

    static final Set<String> STORES = new HashSet<>(Arrays.asList(
            "com.android.vending", "com.sec.android.app.samsungapps", "com.amazon.venezia",
            "com.huawei.appmarket", "com.heytap.market", "com.xiaomi.mipicks", "com.xiaomi.market",
            "com.oppo.market", "com.vivo.appstore", "com.google.android.feedback"));

    static final String EICAR = "EICAR-STANDARD-ANTIVIRUS-TEST-FILE";

    /** SHA-256 values (one per line, # comments) from Download/cleanguard-hashes.txt or app storage. */
    static Set<String> blocklist(Context c) {
        Set<String> s = new HashSet<>(Defs.load(c));
        File[] files = {
                new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "cleanguard-hashes.txt"),
                new File(c.getFilesDir(), "hashes.txt")};
        for (File f : files) {
            if (!f.isFile() || f.length() > 5_000_000) continue;
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                int n = in.read(b);
                for (String line : new String(b, 0, Math.max(n, 0), "UTF-8").split("\\r?\\n")) {
                    line = line.trim().toLowerCase(java.util.Locale.ROOT);
                    int sp = line.indexOf(' ');
                    if (sp > 0) line = line.substring(0, sp);
                    if (line.matches("[0-9a-f]{64}")) s.add(line);
                }
            } catch (Exception ignored) { }
        }
        return s;
    }

    static Set<String> trusted(Context c) {
        Set<String> t = new HashSet<>();
        for (String l : Defs.prefs(c).getString("trusted", "").split("\\n")) if (!l.trim().isEmpty()) t.add(l.trim());
        return t;
    }

    static String installer(PackageManager pm, String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) return pm.getInstallSourceInfo(pkg).getInstallingPackageName();
            return pm.getInstallerPackageName(pkg);
        } catch (Exception e) { return null; }
    }

    static Set<String> accessibilityPackages(Context c) {
        Set<String> s = new HashSet<>();
        try {
            String v = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (v != null) for (String part : v.split(":")) {
                ComponentName cn = ComponentName.unflattenFromString(part);
                if (cn != null) s.add(cn.getPackageName());
            }
        } catch (Exception ignored) { }
        return s;
    }

    static Set<String> adminPackages(Context c) {
        Set<String> s = new HashSet<>();
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
            List<ComponentName> l = dpm.getActiveAdmins();
            if (l != null) for (ComponentName cn : l) s.add(cn.getPackageName());
        } catch (Exception ignored) { }
        return s;
    }

    static boolean has(String[] perms, String... want) {
        if (perms == null) return false;
        for (String p : perms) for (String w : want) if (p.equals("android.permission." + w)) return true;
        return false;
    }

    /** Scans installed user apps. Returns findings sorted by risk (highest first). */
    static List<Finding> scanApps(Context c, int[] outCounts) {
        PackageManager pm = c.getPackageManager();
        Set<String> acc = accessibilityPackages(c), adm = adminPackages(c), bad = blocklist(c), trust = trusted(c);
        List<Finding> out = new ArrayList<>();
        int total = 0;
        List<PackageInfo> pkgs = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS);
        final java.util.Map<String, String> hashes = new java.util.concurrent.ConcurrentHashMap<>();
        if (!bad.isEmpty()) { // hash all APKs in parallel (4 threads) so large blocklists stay fast
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            for (final PackageInfo p0 : pkgs) {
                if (p0.applicationInfo == null || p0.applicationInfo.sourceDir == null) continue;
                final String sd = p0.applicationInfo.sourceDir, name = p0.packageName;
                pool.execute(new Runnable() { public void run() { hashes.put(name, Util.sha256(new File(sd))); } });
            }
            pool.shutdown();
            try { pool.awaitTermination(5, java.util.concurrent.TimeUnit.MINUTES); } catch (InterruptedException ignored) { }
        }
        for (PackageInfo pi : pkgs) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null || pi.packageName.equals(c.getPackageName())) continue;
            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            if (system || trust.contains(pi.packageName)) continue;
            total++;
            String ins = installer(pm, pi.packageName);
            boolean side = ins == null || !STORES.contains(ins);
            int score = 0;
            List<String> why = new ArrayList<>();
            String[] p = pi.requestedPermissions;
            if (!bad.isEmpty() && hashes.get(pi.packageName) != null && bad.contains(hashes.get(pi.packageName))) {
                score += 10; why.add("APK hash is on YOUR blocklist (known bad)");
            }
            if (side) { score += 1; why.add(ins == null ? "installed outside any app store" : "installed by " + ins); }
            if (has(p, "READ_SMS", "RECEIVE_SMS", "SEND_SMS")) { score += side ? 2 : 1; why.add("can read/send SMS"); }
            if (acc.contains(pi.packageName)) { score += side ? 3 : 1; why.add("accessibility service is ON (can read screen & tap)"); }
            if (adm.contains(pi.packageName)) { score += 2; why.add("is an active device administrator"); }
            if (has(p, "SYSTEM_ALERT_WINDOW")) { score += side ? 2 : 0; if (side) why.add("can draw over other apps"); }
            if (has(p, "REQUEST_INSTALL_PACKAGES") && side) { score += 1; why.add("can install other apps"); }
            if (has(p, "BIND_NOTIFICATION_LISTENER_SERVICE", "BIND_DEVICE_ADMIN") && side) { score += 1; why.add("special system access"); }
            if (side && has(p, "RECORD_AUDIO") && has(p, "CAMERA") && has(p, "INTERNET")) { score += 1; why.add("mic + camera + internet"); }
            if (side && has(p, "READ_CONTACTS", "READ_CALL_LOG")) { score += 1; why.add("reads contacts / call log"); }
            if ((ai.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) { score += 1; why.add("debuggable build"); }
            if (ai.targetSdkVersion < 23) { score += 1; why.add("very old target SDK " + ai.targetSdkVersion); }
            if (score >= 2) {
                int lvl = score >= 6 ? Finding.HIGH : score >= 4 ? Finding.MED : Finding.LOW;
                Finding f = new Finding(String.valueOf(pm.getApplicationLabel(ai)), join(why), lvl);
                f.pkg = pi.packageName;
                f.size = ai.sourceDir == null ? 0 : new File(ai.sourceDir).length();
                f.checked = false;
                out.add(f);
            }
        }
        Collections.sort(out, new java.util.Comparator<Finding>() {
            public int compare(Finding a, Finding b) { return b.level - a.level; }
        });
        if (outCounts != null) { outCounts[0] = total; outCounts[1] = out.size(); }
        return out;
    }

    static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(" • "); sb.append(s); }
        return sb.toString();
    }

    static byte[] signer(PackageInfo pi) {
        try {
            if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) {
                Signature[] s = pi.signingInfo.getApkContentsSigners();
                if (s != null && s.length > 0) return s[0].toByteArray();
            }
        } catch (Exception ignored) { }
        return null;
    }

    /** Checks one APK file on storage. Returns null if it looks unremarkable. */
    static Finding checkApk(Context c, File apk, Set<String> bad) {
        PackageManager pm = c.getPackageManager();
        List<String> why = new ArrayList<>();
        int level = Finding.LOW;
        String name = apk.getName();
        String sha = Util.sha256(apk);
        if (bad.contains(sha)) { why.add("hash is on YOUR blocklist (known bad)"); level = Finding.HIGH; }
        try {
            int flags = PackageManager.GET_PERMISSIONS | (Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : 0);
            PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (pi == null) {
                why.add("not a valid / readable APK (corrupt or incomplete download)");
            } else {
                pi.applicationInfo.sourceDir = apk.getAbsolutePath();
                pi.applicationInfo.publicSourceDir = apk.getAbsolutePath();
                name = pm.getApplicationLabel(pi.applicationInfo) + " (" + pi.packageName + ")";
                String[] p = pi.requestedPermissions;
                if (has(p, "READ_SMS", "RECEIVE_SMS", "SEND_SMS")) { why.add("asks for SMS access"); level = Math.max(level, Finding.MED); }
                if (has(p, "BIND_ACCESSIBILITY_SERVICE", "BIND_DEVICE_ADMIN", "SYSTEM_ALERT_WINDOW")) { why.add("asks for powerful screen/admin access"); level = Math.max(level, Finding.MED); }
                if (has(p, "REQUEST_INSTALL_PACKAGES")) why.add("can install other apps");
                try {
                    PackageInfo inst = pm.getPackageInfo(pi.packageName,
                            Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : 0);
                    byte[] a = signer(pi), b = signer(inst);
                    if (a != null && b != null && !java.util.Arrays.equals(a, b)) {
                        why.add("SIGNATURE DIFFERS from the installed " + pi.packageName + " (possible fake update)");
                        level = Finding.HIGH;
                    } else why.add("same app already installed");
                } catch (PackageManager.NameNotFoundException e) {
                    why.add("not installed yet");
                }
            }
        } catch (Exception e) { why.add("could not be inspected"); }
        if (why.size() == 1 && why.get(0).equals("not installed yet")) why.add("leftover installer file");
        Finding f = new Finding(name, join(why) + "\n" + apk.getAbsolutePath(), level);
        f.path = apk.getAbsolutePath();
        f.size = apk.length();
        f.checked = false;
        return f;
    }

    /** EICAR is the industry-standard harmless antivirus test string. */
    static boolean isEicar(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) Math.min(f.length(), 256)];
            int n = in.read(b);
            return n > 0 && new String(b, 0, n, "ISO-8859-1").contains(EICAR);
        } catch (Exception e) { return false; }
    }

    /** Quick device security checklist. */
    static List<Finding> deviceCheck(Context c) {
        List<Finding> l = new ArrayList<>();
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean secure = km != null && km.isDeviceSecure();
        l.add(new Finding("Screen lock", secure ? "PIN / pattern / password is set" : "No secure screen lock. Anyone can open the phone.", secure ? Finding.OK : Finding.HIGH));
        boolean adb = Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
        l.add(new Finding("USB debugging", adb ? "ON. Turn off unless you are developing." : "Off", adb ? Finding.MED : Finding.OK));
        boolean dev = Settings.Global.getInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
        l.add(new Finding("Developer options", dev ? "ON" : "Off", dev ? Finding.LOW : Finding.OK));
        String patch = Build.VERSION.SDK_INT >= 23 ? Build.VERSION.SECURITY_PATCH : "unknown";
        int lvl = Finding.OK;
        try {
            java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(patch);
            long days = (System.currentTimeMillis() - d.getTime()) / 86400000L;
            lvl = days > 365 ? Finding.HIGH : days > 180 ? Finding.MED : Finding.OK;
        } catch (Exception ignored) { }
        l.add(new Finding("Security patch", "Android " + Build.VERSION.RELEASE + ", patch " + patch + (lvl == Finding.OK ? "" : " (old, update the phone)"), lvl));
        boolean root = Build.TAGS != null && Build.TAGS.contains("test-keys");
        for (String p : new String[]{"/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/system/app/Superuser.apk", "/data/adb/magisk"}) if (new File(p).exists()) root = true;
        l.add(new Finding("Root / modified system", root ? "Signs of root or a custom ROM found. Banking and UPI apps are less safe on rooted phones." : "No root signs found", root ? Finding.MED : Finding.OK));
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            String net = nc == null ? "Offline" : nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ? "Mobile data" : "Other";
            boolean vpn = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
            l.add(new Finding("Network", net + (vpn ? ", VPN is ON" : ", no VPN") + (net.equals("Wi-Fi") ? ". On public Wi-Fi use a VPN for banking." : ""), Finding.OK));
        } catch (Exception ignored) { }
        String proxy = System.getProperty("http.proxyHost");
        if (proxy != null && !proxy.isEmpty()) l.add(new Finding("Proxy", "A network proxy is set (" + proxy + "). Traffic may be inspected.", Finding.MED));
        String dns = Settings.Global.getString(c.getContentResolver(), "private_dns_mode");
        l.add(new Finding("Private DNS", dns == null ? "Not reported" : dns, Finding.OK));
        Set<String> acc = accessibilityPackages(c);
        l.add(new Finding("Accessibility services", acc.isEmpty() ? "None enabled" : "Enabled for: " + acc, acc.isEmpty() ? Finding.OK : Finding.LOW));
        Set<String> adm = adminPackages(c);
        l.add(new Finding("Device administrators", adm.isEmpty() ? "None" : "Active: " + adm, adm.isEmpty() ? Finding.OK : Finding.LOW));
        boolean unknown = Build.VERSION.SDK_INT < 26 && Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1;
        if (Build.VERSION.SDK_INT < 26) l.add(new Finding("Unknown sources", unknown ? "ON" : "Off", unknown ? Finding.MED : Finding.OK));
        return l;
    }
}
