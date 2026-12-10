package com.shieldlock.app.core;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.hardware.biometrics.BiometricManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Debug;
import android.os.Process;
import android.provider.Settings.Global;
import android.provider.Settings.Secure;
import android.view.accessibility.AccessibilityManager;

import com.shieldlock.app.service.AdminReceiver;
import com.shieldlock.app.service.LockAccessibilityService;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Local device and app integrity checks. All checks are client-side heuristics: they raise the
 * cost of attacks and inform the user, but a determined attacker with root can defeat any of
 * them. Results are never presented as proof that a device is or is not compromised.
 */
public final class DeviceSecurity {
    private DeviceSecurity() {}

    // ------------------------------------------------------------------ protection status

    public static boolean accessibilityEnabled(Context c) {
        AccessibilityManager am = c.getSystemService(AccessibilityManager.class);
        if (am == null) return false;
        for (AccessibilityServiceInfo i : am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (i.getResolveInfo() != null && i.getResolveInfo().serviceInfo != null
                    && c.getPackageName().equals(i.getResolveInfo().serviceInfo.packageName)
                    && LockAccessibilityService.class.getName().equals(i.getResolveInfo().serviceInfo.name)) {
                return true;
            }
        }
        // Fallback: secure setting string
        String s = Secure.getString(c.getContentResolver(), Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(c.getPackageName() + "/");
    }

    public static ComponentName adminComponent(Context c) { return new ComponentName(c, AdminReceiver.class); }

    public static boolean adminActive(Context c) {
        DevicePolicyManager dpm = c.getSystemService(DevicePolicyManager.class);
        return dpm != null && dpm.isAdminActive(adminComponent(c));
    }

    public static boolean deviceOwner(Context c) {
        DevicePolicyManager dpm = c.getSystemService(DevicePolicyManager.class);
        return dpm != null && dpm.isDeviceOwnerApp(c.getPackageName());
    }

    public static boolean usageAccess(Context c) {
        AppOpsManager ops = c.getSystemService(AppOpsManager.class);
        if (ops == null) return false;
        @SuppressWarnings("deprecation")
        int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    public static boolean deviceSecure(Context c) {
        KeyguardManager km = c.getSystemService(KeyguardManager.class);
        return km != null && km.isDeviceSecure();
    }

    /** 0 = can authenticate, 1 = hardware but nothing enrolled, 2 = no hardware / unknown. */
    public static int biometricStatus(Context c) {
        if (Build.VERSION.SDK_INT < 29) {
            return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ? 1 : 2;
        }
        BiometricManager bm = c.getSystemService(BiometricManager.class);
        if (bm == null) return 2;
        int r;
        if (Build.VERSION.SDK_INT >= 30) r = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG
                | BiometricManager.Authenticators.BIOMETRIC_WEAK);
        else //noinspection deprecation
            r = bm.canAuthenticate();
        if (r == BiometricManager.BIOMETRIC_SUCCESS) return 0;
        if (r == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) return 1;
        return 2;
    }

    // ------------------------------------------------------------------ device risks

    public static boolean adbEnabled(Context c) {
        return Global.getInt(c.getContentResolver(), Global.ADB_ENABLED, 0) == 1;
    }

    public static boolean developerOptions(Context c) {
        return Global.getInt(c.getContentResolver(), Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
    }

    private static final String[] SU_PATHS = {"/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
            "/system/app/Superuser.apk", "/data/local/xbin/su", "/data/local/bin/su", "/system/sd/xbin/su",
            "/data/adb/magisk", "/system/bin/.ext/su"};
    private static final String[] ROOT_APPS = {"com.topjohnwu.magisk", "eu.chainfire.supersu", "com.koushikdutta.superuser",
            "com.noshufou.android.su", "me.weishu.kernelsu", "com.kingroot.kinguser"};

    /** Root risk indicators found (empty = none found, which is NOT proof of no root). */
    public static List<String> rootIndicators(Context c) {
        List<String> out = new ArrayList<>();
        for (String p : SU_PATHS) if (new File(p).exists()) out.add("Found " + p);
        String tags = Build.TAGS;
        if (tags != null && tags.contains("test-keys")) out.add("System is signed with test keys");
        PackageManager pm = c.getPackageManager();
        for (String p : ROOT_APPS) {
            try {
                pm.getPackageInfo(p, 0);
                out.add("Root manager app installed: " + p);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        return out;
    }

    public static boolean emulatorLikely() {
        return Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.contains("emulator")
                || Build.MODEL.contains("Emulator") || Build.MODEL.contains("Android SDK built for")
                || Build.HARDWARE.contains("goldfish") || Build.HARDWARE.contains("ranchu");
    }

    public static boolean debuggerAttached() { return Debug.isDebuggerConnected() || Debug.waitingForDebugger(); }

    public static boolean appDebuggable(Context c) {
        return (c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    /** Days since the Android security patch, or -1 if unknown. */
    public static int patchAgeDays() {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(Build.VERSION.SECURITY_PATCH);
            if (d == null) return -1;
            return (int) ((System.currentTimeMillis() - d.getTime()) / 86_400_000L);
        } catch (ParseException e) {
            return -1;
        }
    }

    public static boolean storageEncrypted(Context c) {
        DevicePolicyManager dpm = c.getSystemService(DevicePolicyManager.class);
        if (dpm == null) return false;
        int s = dpm.getStorageEncryptionStatus();
        return s == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE
                || s == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER
                || s == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY;
    }

    // ------------------------------------------------------------------ app integrity

    @SuppressWarnings("deprecation")
    public static List<String> signingCertDigests(Context c, String pkg) {
        List<String> out = new ArrayList<>();
        try {
            PackageManager pm = c.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                sigs = pi.signingInfo == null ? new Signature[0]
                        : pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners()
                        : pi.signingInfo.getSigningCertificateHistory();
            } else {
                sigs = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            if (sigs != null) for (Signature s : sigs) out.add(CryptoCore.hex(md.digest(s.toByteArray())));
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Returns null if the signature is as expected, otherwise a description of the problem. */
    public static String signatureProblem(Context c) {
        List<String> certs = signingCertDigests(c, c.getPackageName());
        if (certs.isEmpty()) return "Could not read the app signature";
        String expected = BuildInfo.EXPECTED_CERT_SHA256;
        if (expected == null || expected.isEmpty()) {
            String first = Settings.str(c, "tofu_cert", null);
            if (first == null) {
                Settings.set(c, "tofu_cert", certs.get(certs.size() - 1));
                return null;
            }
            expected = first;
        }
        for (String s : certs) if (s.equalsIgnoreCase(expected)) return null;
        return "Signing certificate does not match the official build (possible repackaging)";
    }

    public static String installer(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            if (Build.VERSION.SDK_INT >= 30) return pm.getInstallSourceInfo(c.getPackageName()).getInstallingPackageName();
            //noinspection deprecation
            return pm.getInstallerPackageName(c.getPackageName());
        } catch (Exception e) {
            return null;
        }
    }

    /** SHA-256 of the installed APK file, to compare with the published checksum. */
    public static String apkSha256(Context c) {
        try (InputStream in = new FileInputStream(c.getApplicationInfo().sourceDir)) {
            return CryptoCore.sha256Hex(in);
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ network

    public static final class NetworkReport {
        public boolean connected, wifi, cellular, vpn, validated, privateDns, metered;
        public String wifiSecurity; // may be null when unknown
    }

    public static NetworkReport network(Context c) {
        NetworkReport r = new NetworkReport();
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (cm == null) return r;
        Network n = cm.getActiveNetwork();
        if (n == null) return r;
        NetworkCapabilities nc = cm.getNetworkCapabilities(n);
        if (nc == null) return r;
        r.connected = true;
        r.wifi = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        r.cellular = nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        r.vpn = nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        r.validated = nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        r.metered = !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        if (Build.VERSION.SDK_INT >= 28) {
            LinkProperties lp = cm.getLinkProperties(n);
            r.privateDns = lp != null && lp.isPrivateDnsActive();
        }
        if (r.wifi && Build.VERSION.SDK_INT >= 31) {
            try {
                android.net.wifi.WifiInfo wi = (android.net.wifi.WifiInfo) nc.getTransportInfo();
                if (wi != null) {
                    int t = wi.getCurrentSecurityType();
                    r.wifiSecurity = t == android.net.wifi.WifiInfo.SECURITY_TYPE_OPEN ? "Open (no password)"
                            : t == android.net.wifi.WifiInfo.SECURITY_TYPE_OWE ? "Enhanced Open (OWE)"
                            : t == android.net.wifi.WifiInfo.SECURITY_TYPE_WEP ? "WEP (insecure)"
                            : t == android.net.wifi.WifiInfo.SECURITY_TYPE_PSK ? "WPA2-Personal"
                            : t == android.net.wifi.WifiInfo.SECURITY_TYPE_SAE ? "WPA3-Personal"
                            : t == android.net.wifi.WifiInfo.SECURITY_TYPE_UNKNOWN ? null : "Enterprise / other";
                }
            } catch (RuntimeException ignored) {
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ security score

    public static List<Policies.Check> checks(Context c) {
        List<Policies.Check> l = new ArrayList<>();
        l.add(new Policies.Check("lock_set", "ShieldLock credential set", 10, Auth.isSetUp(c), "Set up a PIN, pattern or password."));
        l.add(new Policies.Check("service", "App-lock service running", 15, accessibilityEnabled(c),
                "Turn on the ShieldLock accessibility service so locked apps are protected."));
        l.add(new Policies.Check("locked_apps", "At least one app is locked", 8, !AppLockManager.lockedApps(c).isEmpty(),
                "Lock your messaging, social, banking and gallery apps."));
        l.add(new Policies.Check("screen_lock", "Device screen lock enabled", 12, deviceSecure(c),
                "Set a screen lock in Android Settings > Security."));
        int pa = patchAgeDays();
        l.add(new Policies.Check("patch", "Security patch less than 90 days old", 10, pa >= 0 && pa <= 90,
                "Install the latest system update (patch level " + Build.VERSION.SECURITY_PATCH + ")."));
        l.add(new Policies.Check("adb", "USB debugging off", 8, !adbEnabled(c), "Turn off USB debugging in Developer options."));
        l.add(new Policies.Check("root", "No root indicators found", 10, rootIndicators(c).isEmpty(),
                "Root access weakens Android's security model. Consider unrooting."));
        l.add(new Policies.Check("signature", "App signature verified", 8, signatureProblem(c) == null,
                "Reinstall ShieldLock from your trusted build."));
        l.add(new Policies.Check("admin", "Uninstall protection (device admin) on", 5, adminActive(c),
                "Enable device admin so removing ShieldLock needs an extra confirmation."));
        l.add(new Policies.Check("notif", "Security alerts allowed", 5, Notifier.canPost(c), "Allow notifications for break-in alerts."));
        l.add(new Policies.Check("recovery", "Recovery code created", 4, Auth.hasRecoveryCode(c),
                "Create a recovery code so you can regain access if you forget your PIN."));
        long lastBackup = Settings.lng(c, "last_backup", 0);
        l.add(new Policies.Check("backup", "Encrypted backup in the last 30 days", 5,
                lastBackup > 0 && System.currentTimeMillis() - lastBackup < 30L * 86_400_000L,
                "Create an encrypted backup in Settings > Backup & restore."));
        return l;
    }
}
