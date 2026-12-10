package com.shieldlock.app.core;

import android.content.Context;

/** Typed accessors for user settings (kept in the encrypted "main" store). */
public final class Settings {
    private Settings() {}

    public static SecureStore st(Context c) { return SecureStore.get(c, "main"); }

    public static boolean bool(Context c, String k, boolean def) { return st(c).getBool(k, def); }
    public static void set(Context c, String k, Object v) { st(c).put(k, v); }
    public static int integer(Context c, String k, int def) { return st(c).getInt(k, def); }
    public static String str(Context c, String k, String def) { return st(c).getString(k, def); }
    public static long lng(Context c, String k, long def) { return st(c).getLong(k, def); }

    // Authentication
    public static final String BIOMETRIC = "bio";
    public static final String RANDOM_KEYPAD = "random_keypad";
    public static final String INVISIBLE_PATTERN = "invisible_pattern";
    public static final String HAPTICS = "haptics";
    public static final String SOUNDS = "sounds";

    // App lock
    public static final String RELOCK_MODE = "relock_mode";
    public static final String RELOCK_DELAY_MS = "relock_delay_ms";
    public static final String NEW_APP_ALERTS = "new_app_alerts";
    public static final String PROTECT_UNINSTALL = "protect_uninstall";
    public static final String PROTECTION_PAUSED = "protection_paused";

    // Intruder
    public static final String INTRUDER_PHOTO = "intruder_photo";
    public static final String INTRUDER_THRESHOLD = "intruder_threshold";
    public static final String BREAK_IN_ALERTS = "break_in_alerts";
    public static final String AUTO_EMERGENCY_AFTER = "auto_emergency_after";

    // Privacy / vault
    public static final String VAULT_AUTOLOCK_MS = "vault_autolock_ms";
    public static final String BLOCK_SCREENSHOTS = "block_screenshots";
    public static final String CLIPBOARD_CLEAR_S = "clipboard_clear_s";
    public static final String PRIVATE_NOTIFICATIONS = "private_notifications";

    // Anti-theft
    public static final String SIM_ALERTS = "sim_alerts";
    public static final String SMS_ALERTS = "sms_alerts";
    public static final String SMS_INCLUDE_LOCATION = "sms_location";
    public static final String OWNER_MESSAGE = "owner_message";

    // Automation
    public static final String DAILY_CHECKUP = "daily_checkup";
    public static final String SCHEDULE_ENABLED = "schedule_enabled";
    public static final String TRUSTED_WIFI_ENABLED = "trusted_wifi_enabled";

    // Appearance
    public static final String THEME = "theme";          // "dark" | "light" | "system"
    public static final String ACCENT = "accent";        // index into Theme.ACCENTS
    public static final String LARGE_TEXT = "large_text";
    public static final String REDUCE_MOTION = "reduce_motion";

    public static int relockMode(Context c) { return integer(c, RELOCK_MODE, Policies.RELOCK_ON_EXIT); }
    public static long relockDelay(Context c) { return lng(c, RELOCK_DELAY_MS, 60_000L); }
    public static int autoEmergencyAfter(Context c) { return integer(c, AUTO_EMERGENCY_AFTER, 0); }
    public static int intruderThreshold(Context c) { return integer(c, INTRUDER_THRESHOLD, 2); }
    public static long vaultAutoLock(Context c) { return lng(c, VAULT_AUTOLOCK_MS, 60_000L); }
    public static boolean blockScreenshots(Context c) { return bool(c, BLOCK_SCREENSHOTS, true); }
    public static int clipboardClearSeconds(Context c) { return integer(c, CLIPBOARD_CLEAR_S, 30); }
}
