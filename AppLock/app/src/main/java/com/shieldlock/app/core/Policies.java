package com.shieldlock.app.core;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Set;

/** Pure decision logic (no Android imports) shared by the app and the JVM unit tests. */
public final class Policies {
    private Policies() {}

    // ------------------------------------------------------------------ brute-force protection

    /** Failed attempts allowed before the first cooldown. */
    public static final int FREE_ATTEMPTS = 4;
    public static final long MAX_COOLDOWN_MS = 30 * 60 * 1000L;

    /**
     * Cooldown after {@code consecutiveFailures} wrong attempts: none for the first 4, then 30 s
     * doubling with every further failure, capped at 30 minutes.
     */
    public static long cooldownMs(int consecutiveFailures) {
        if (consecutiveFailures <= FREE_ATTEMPTS) return 0;
        int extra = Math.min(consecutiveFailures - FREE_ATTEMPTS - 1, 10);
        long ms = 30_000L << extra;
        return Math.min(ms, MAX_COOLDOWN_MS);
    }

    // ------------------------------------------------------------------ credential rules

    /** Returns null when acceptable, otherwise a user-facing reason. */
    public static String validatePin(String pin) {
        if (pin == null || !pin.matches("[0-9]{4,6}")) return "PIN must be 4 to 6 digits";
        if (pin.matches("(\\d)\\1+")) return "PIN cannot repeat a single digit";
        if ("0123456789".contains(pin) || "9876543210".contains(pin)) return "PIN cannot be a simple sequence";
        return null;
    }

    public static String validatePassword(String pw) {
        if (pw == null || pw.length() < 6) return "Password must be at least 6 characters";
        if (pw.length() > 64) return "Password must be at most 64 characters";
        return null;
    }

    /** Pattern nodes are 0..8; at least 4 distinct nodes. */
    public static String validatePattern(List<Integer> nodes) {
        if (nodes == null || nodes.size() < 4) return "Connect at least 4 dots";
        return null;
    }

    public static String patternToSecret(List<Integer> nodes) {
        StringBuilder sb = new StringBuilder("P:");
        for (Integer n : nodes) sb.append(n);
        return sb.toString();
    }

    // ------------------------------------------------------------------ schedules

    /**
     * Weekly time window. daysMask bit (d-1) set for Calendar.DAY_OF_WEEK d (bit0 = Sunday).
     * Minutes are 0..1439. start > end means the window crosses midnight (e.g. 22:00-07:00).
     */
    public static final class Schedule {
        public final int daysMask, startMin, endMin;

        public Schedule(int daysMask, int startMin, int endMin) {
            this.daysMask = daysMask & 0x7f;
            this.startMin = clampMin(startMin);
            this.endMin = clampMin(endMin);
        }

        private static int clampMin(int m) { return Math.max(0, Math.min(1439, m)); }

        public boolean activeAt(int dayOfWeek, int minuteOfDay) {
            if (startMin == endMin) return dayOn(dayOfWeek); // whole day
            if (startMin < endMin) return dayOn(dayOfWeek) && minuteOfDay >= startMin && minuteOfDay < endMin;
            // overnight: the part after start belongs to today, the part before end to yesterday
            if (minuteOfDay >= startMin) return dayOn(dayOfWeek);
            if (minuteOfDay < endMin) return dayOn(dayOfWeek == Calendar.SUNDAY ? Calendar.SATURDAY : dayOfWeek - 1);
            return false;
        }

        public boolean activeAt(Calendar c) {
            return activeAt(c.get(Calendar.DAY_OF_WEEK), c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE));
        }

        private boolean dayOn(int dow) { return (daysMask & (1 << (dow - 1))) != 0; }

        public String serialize() { return daysMask + "," + startMin + "," + endMin; }

        public static Schedule parse(String s) {
            try {
                String[] p = s.split(",");
                return new Schedule(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            } catch (RuntimeException e) {
                return null;
            }
        }

        public String describe() {
            String[] names = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
            StringBuilder d = new StringBuilder();
            if (daysMask == 0x7f) d.append("Every day");
            else if (daysMask == 0x3e) d.append("Weekdays");
            else if (daysMask == 0x41) d.append("Weekends");
            else for (int i = 0; i < 7; i++) if ((daysMask & (1 << i)) != 0) d.append(d.length() > 0 ? " " : "").append(names[i]);
            if (startMin == endMin) return d + ", all day";
            return d + ", " + hm(startMin) + "–" + hm(endMin);
        }

        public static String hm(int m) { return String.format("%02d:%02d", m / 60, m % 60); }
    }

    // ------------------------------------------------------------------ relock decision

    public static final int RELOCK_ON_EXIT = 0, RELOCK_AFTER_DELAY = 1, RELOCK_ON_SCREEN_OFF = 2;

    /**
     * Whether an app must show the lock screen now.
     * @param unlockedAt  time the app was last unlocked (0 = never / session cleared)
     * @param leftAt      time the user last left that app (0 = still inside / unknown)
     */
    public static boolean needsLock(boolean protectedApp, boolean scheduleAllows, boolean trustedConditionMet,
                                    int relockMode, long delayMs, long unlockedAt, long leftAt, long now) {
        if (!protectedApp || !scheduleAllows || trustedConditionMet) return false;
        if (unlockedAt <= 0) return true;
        switch (relockMode) {
            case RELOCK_ON_EXIT:
                return leftAt > 0 && leftAt >= unlockedAt;
            case RELOCK_AFTER_DELAY:
                return leftAt > 0 && leftAt >= unlockedAt && now - leftAt >= delayMs;
            case RELOCK_ON_SCREEN_OFF:
            default:
                return false; // session is cleared by the screen-off receiver
        }
    }

    // ------------------------------------------------------------------ installed-app risk

    public static final class Risk {
        public final int score;       // 0..100, higher = more access to sensitive data
        public final String level;    // Low / Medium / High
        public final List<String> reasons;

        Risk(int score, List<String> reasons) {
            this.score = Math.min(100, score);
            this.level = this.score >= 60 ? "High" : this.score >= 30 ? "Medium" : "Low";
            this.reasons = reasons;
        }
    }

    private static final String[][] PERM_WEIGHTS = {
            {"android.permission.READ_SMS", "18", "Can read your SMS messages"},
            {"android.permission.RECEIVE_SMS", "10", "Can receive SMS (including one-time codes)"},
            {"android.permission.SEND_SMS", "12", "Can send SMS (may cost money)"},
            {"android.permission.READ_CALL_LOG", "14", "Can read your call history"},
            {"android.permission.READ_CONTACTS", "10", "Can read your contacts"},
            {"android.permission.ACCESS_FINE_LOCATION", "10", "Can access precise location"},
            {"android.permission.ACCESS_BACKGROUND_LOCATION", "16", "Can access location in the background"},
            {"android.permission.RECORD_AUDIO", "12", "Can record audio with the microphone"},
            {"android.permission.CAMERA", "8", "Can use the camera"},
            {"android.permission.READ_PHONE_STATE", "5", "Can read phone status and identity"},
            {"android.permission.SYSTEM_ALERT_WINDOW", "10", "Can draw over other apps"},
            {"android.permission.REQUEST_INSTALL_PACKAGES", "10", "Can request to install other apps"},
            {"android.permission.MANAGE_EXTERNAL_STORAGE", "14", "Has access to all files"},
            {"android.permission.READ_EXTERNAL_STORAGE", "5", "Can read shared storage"},
            {"android.permission.READ_MEDIA_IMAGES", "4", "Can read your photos"},
            {"android.permission.BODY_SENSORS", "6", "Can read body sensors"},
            {"android.permission.PACKAGE_USAGE_STATS", "6", "Can see which apps you use"},
            {"android.permission.QUERY_ALL_PACKAGES", "3", "Can see all installed apps"},
    };

    /**
     * Permission-based risk estimate. This is NOT malware detection: it only describes how much
     * sensitive access an app currently holds.
     */
    public static Risk assessApp(Set<String> grantedPermissions, boolean isSystemApp, boolean hasAccessibility,
                                 boolean hasNotificationListener, boolean hasDeviceAdmin, boolean sideloaded) {
        int s = 0;
        List<String> reasons = new ArrayList<>();
        for (String[] w : PERM_WEIGHTS) {
            if (grantedPermissions.contains(w[0])) {
                s += Integer.parseInt(w[1]);
                reasons.add(w[2]);
            }
        }
        if (hasAccessibility) { s += 20; reasons.add("Declares an accessibility service (can read the screen if enabled)"); }
        if (hasNotificationListener) { s += 12; reasons.add("Can read notifications if enabled"); }
        if (hasDeviceAdmin) { s += 10; reasons.add("Declares device-admin capability"); }
        if (sideloaded && !isSystemApp) { s += 8; reasons.add("Installed from outside a known app store"); }
        if (isSystemApp) s = s / 2; // pre-installed system apps legitimately hold broad access
        return new Risk(s, reasons);
    }

    // ------------------------------------------------------------------ security score

    public static final class Check {
        public final String id, title, recommendation;
        public final int weight;
        public final boolean passed;

        public Check(String id, String title, int weight, boolean passed, String recommendation) {
            this.id = id; this.title = title; this.weight = weight; this.passed = passed;
            this.recommendation = recommendation;
        }
    }

    public static int score(List<Check> checks) {
        int total = 0, got = 0;
        for (Check c : checks) {
            total += c.weight;
            if (c.passed) got += c.weight;
        }
        return total == 0 ? 0 : Math.round(got * 100f / total);
    }

    public static String scoreLabel(int score) {
        if (score >= 85) return "Excellent";
        if (score >= 70) return "Good";
        if (score >= 50) return "Fair";
        return "At risk";
    }
}
