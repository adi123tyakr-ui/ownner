package com.shieldlock.app.core;

import android.content.Context;

/**
 * Credential management. Every secret (main credential, decoy PIN, emergency PIN, recovery PIN,
 * vault PIN, recovery code) is stored only as a salted PBKDF2 hash inside the encrypted store.
 * Failed-attempt counters live in the encrypted store too, so killing the app does not reset the
 * brute-force cooldown.
 */
public final class Auth {
    private Auth() {}

    public static final String PIN = "pin", PATTERN = "pattern", PASSWORD = "password";

    public enum Outcome { OK, DECOY, EMERGENCY, FAIL, LOCKED }

    public static final class Result {
        public final Outcome outcome;
        public final long waitMs;
        public final int failures;

        Result(Outcome o, long w, int f) { outcome = o; waitMs = w; failures = f; }
    }

    private static SecureStore st(Context c) { return SecureStore.get(c, "main"); }

    public static boolean isSetUp(Context c) { return st(c).has("cred_hash"); }

    public static String type(Context c) { return st(c).getString("cred_type", PIN); }

    /** User-facing name: "PIN", "pattern" or "password". */
    public static String typeName(String type) { return PIN.equals(type) ? "PIN" : type; }

    public static String typeName(Context c) { return typeName(type(c)); }

    public static int pinLength(Context c) { return st(c).getInt("pin_len", 0); }

    /** Stores the main credential. Caller must already have validated it. */
    public static void setPrimary(Context c, String type, char[] secret) {
        SecureStore s = st(c);
        boolean existed = s.has("cred_hash");
        s.put("cred_type", type);
        s.put("pin_len", PIN.equals(type) ? secret.length : 0);
        s.put("cred_hash", CryptoCore.hashSecret(secret));
        if (!PIN.equals(type)) { // decoy / emergency PINs only work on the PIN keypad
            s.remove("decoy_hash");
            s.remove("emergency_hash");
        }
        CryptoCore.wipe(secret);
        resetFailures(c);
        if (existed) EventLog.add(c, EventLog.CONFIG_CHANGED, "Main " + type + " was changed");
    }

    /** Checks only the main credential (used before sensitive setting changes). No counters. */
    public static boolean checkPrimary(Context c, char[] secret) {
        return CryptoCore.verifySecret(secret, st(c).getString("cred_hash", null));
    }

    public static long lockedForMs(Context c) {
        long until = st(c).getLong("lock_until", 0);
        long now = System.currentTimeMillis();
        // A clock moved backwards must not shorten the cooldown below its original length.
        long setAt = st(c).getLong("lock_set_at", 0);
        if (now < setAt) return until - setAt;
        return Math.max(0, until - now);
    }

    public static int failures(Context c) { return st(c).getInt("fail_count", 0); }

    public static void resetFailures(Context c) {
        SecureStore s = st(c);
        s.put("fail_count", 0);
        s.put("lock_until", 0L);
    }

    /**
     * Verifies what the user typed on a lock screen. Must be called off the main thread (PBKDF2).
     * @param pkg the protected app being unlocked, or null for ShieldLock itself
     */
    public static Result verify(Context c, char[] secret, String pkg) {
        try {
            long wait = lockedForMs(c);
            if (wait > 0) return new Result(Outcome.LOCKED, wait, failures(c));
            SecureStore s = st(c);
            if (CryptoCore.verifySecret(secret, s.getString("cred_hash", null))) {
                resetFailures(c);
                return new Result(Outcome.OK, 0, 0);
            }
            if (CryptoCore.verifySecret(secret, s.getString("emergency_hash", null))) {
                resetFailures(c);
                Emergency.activate(c, "Emergency PIN entered on lock screen");
                return new Result(Outcome.EMERGENCY, 0, 0);
            }
            if (CryptoCore.verifySecret(secret, s.getString("decoy_hash", null))) {
                EventLog.add(c, EventLog.DECOY_USED, "Decoy PIN used" + (pkg != null ? " on " + AppLabels.label(c, pkg) : ""), pkg, null);
                return new Result(Outcome.DECOY, 0, 0);
            }
            return fail(c, pkg != null ? AppLabels.label(c, pkg) : "ShieldLock", pkg);
        } finally {
            CryptoCore.wipe(secret);
        }
    }

    /** Records a failed attempt, applies the cooldown, alerts and (optionally) auto-emergency. */
    private static Result fail(Context c, String where, String pkg) {
        SecureStore s = st(c);
        int f = s.getInt("fail_count", 0) + 1;
        s.put("fail_count", f);
        long cd = Policies.cooldownMs(f);
        EventLog.add(c, EventLog.UNLOCK_FAILED, "Wrong credential on " + where + " (attempt " + f + ")", pkg, null);
        if (cd > 0) {
            long now = System.currentTimeMillis();
            s.put("lock_until", now + cd);
            s.put("lock_set_at", now);
            EventLog.add(c, EventLog.LOCKOUT, "Locked for " + (cd / 1000) + " s after " + f + " failed attempts", pkg, null);
        }
        int autoEm = Settings.autoEmergencyAfter(c);
        if (autoEm > 0 && f == autoEm && !Emergency.isActive(c)) {
            Emergency.activate(c, "Automatic: " + f + " failed unlock attempts");
        }
        Notifier.maybeBreakIn(c, f, where);
        return new Result(Outcome.FAIL, cd, f);
    }

    /** Vault unlock (vault PIN if set, else main credential). Shares the brute-force counter. */
    public static Result verifyVault(Context c, char[] secret) {
        try {
            long wait = lockedForMs(c);
            if (wait > 0) return new Result(Outcome.LOCKED, wait, failures(c));
            boolean ok = hasSecondary(c, "vault_hash") ? checkSecondary(c, "vault_hash", secret) : checkPrimary(c, secret);
            if (ok) { resetFailures(c); return new Result(Outcome.OK, 0, 0); }
            return fail(c, "Private Vault", null);
        } finally {
            CryptoCore.wipe(secret);
        }
    }

    /** Main credential only (re-authentication before sensitive changes). Counted. */
    public static Result verifyPrimary(Context c, char[] secret, String where) {
        try {
            long wait = lockedForMs(c);
            if (wait > 0) return new Result(Outcome.LOCKED, wait, failures(c));
            if (checkPrimary(c, secret)) { resetFailures(c); return new Result(Outcome.OK, 0, 0); }
            return fail(c, where, null);
        } finally {
            CryptoCore.wipe(secret);
        }
    }

    /** Recovery PIN (leaving emergency mode); falls back to the main credential if not set. */
    public static Result verifyRecoveryPin(Context c, char[] secret) {
        try {
            long wait = lockedForMs(c);
            if (wait > 0) return new Result(Outcome.LOCKED, wait, failures(c));
            boolean ok = hasSecondary(c, "recovery_pin_hash") ? checkSecondary(c, "recovery_pin_hash", secret) : checkPrimary(c, secret);
            if (ok) { resetFailures(c); return new Result(Outcome.OK, 0, 0); }
            return fail(c, "Emergency unlock", null);
        } finally {
            CryptoCore.wipe(secret);
        }
    }

    /** Biometric success. Not accepted during a cooldown or in emergency mode. */
    public static boolean biometricAllowed(Context c) {
        return Settings.bool(c, Settings.BIOMETRIC, false) && lockedForMs(c) == 0 && !Emergency.isActive(c);
    }

    // ------------------------------------------------------------------ secondary PINs

    /** Returns an error message, or null on success. */
    public static String setSecondaryPin(Context c, String key, char[] pin) {
        String err = Policies.validatePin(new String(pin));
        if (err != null) return err;
        SecureStore s = st(c);
        if (!"vault_hash".equals(key) && !"recovery_pin_hash".equals(key)) {
            if (!PIN.equals(type(c))) return "Decoy and emergency PINs require a PIN as main lock";
        }
        String[] others = {"cred_hash", "decoy_hash", "emergency_hash", "recovery_pin_hash"};
        for (String o : others) {
            if (o.equals(key)) continue;
            if (CryptoCore.verifySecret(pin, s.getString(o, null))) return "This PIN is already used for another purpose";
        }
        s.put(key, CryptoCore.hashSecret(pin));
        CryptoCore.wipe(pin);
        EventLog.add(c, EventLog.CONFIG_CHANGED, label(key) + " was set");
        return null;
    }

    public static void clearSecondary(Context c, String key) {
        st(c).remove(key);
        EventLog.add(c, EventLog.CONFIG_CHANGED, label(key) + " was removed");
    }

    public static boolean hasSecondary(Context c, String key) { return st(c).has(key); }

    public static boolean checkSecondary(Context c, String key, char[] pin) {
        return CryptoCore.verifySecret(pin, st(c).getString(key, null));
    }

    private static String label(String key) {
        switch (key) {
            case "decoy_hash": return "Decoy PIN";
            case "emergency_hash": return "Emergency PIN";
            case "recovery_pin_hash": return "Recovery PIN";
            case "vault_hash": return "Vault PIN";
            default: return key;
        }
    }

    // ------------------------------------------------------------------ recovery code

    /** Creates a new one-time recovery code; only its hash is kept. Show it to the user once. */
    public static String newRecoveryCode(Context c) {
        String code = CryptoCore.recoveryCode();
        st(c).put("recovery_code_hash", CryptoCore.hashSecret(normalizeCode(code).toCharArray()));
        st(c).put("recovery_code_at", System.currentTimeMillis());
        return code;
    }

    public static boolean hasRecoveryCode(Context c) { return st(c).has("recovery_code_hash"); }

    /** Recovery attempts share the brute-force cooldown with normal unlocks. */
    public static Result useRecoveryCode(Context c, String code) {
        long wait = lockedForMs(c);
        if (wait > 0) return new Result(Outcome.LOCKED, wait, failures(c));
        boolean ok = CryptoCore.verifySecret(normalizeCode(code).toCharArray(), st(c).getString("recovery_code_hash", null));
        if (ok) {
            st(c).remove("recovery_code_hash"); // one-time use
            resetFailures(c);
            EventLog.add(c, EventLog.RECOVERY_USED, "Recovery code used to reset the lock");
            return new Result(Outcome.OK, 0, 0);
        }
        SecureStore s = st(c);
        int f = s.getInt("fail_count", 0) + 1;
        s.put("fail_count", f);
        long cd = Policies.cooldownMs(f);
        if (cd > 0) {
            long now = System.currentTimeMillis();
            s.put("lock_until", now + cd);
            s.put("lock_set_at", now);
        }
        EventLog.add(c, EventLog.UNLOCK_FAILED, "Wrong recovery code (attempt " + f + ")");
        return new Result(Outcome.FAIL, cd, f);
    }

    static String normalizeCode(String code) {
        return code == null ? "" : code.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    // ------------------------------------------------------------------ ShieldLock's own session

    private static long sessionUntil = 0;
    public static final long SESSION_GRACE_MS = 30_000;

    public static void startSession() { sessionUntil = Long.MAX_VALUE; }
    /** Called when the app goes to background: session expires after a short grace period. */
    public static void backgrounded() { if (sessionUntil > 0) sessionUntil = System.currentTimeMillis() + SESSION_GRACE_MS; }
    public static void foregrounded() { if (sessionUntil != 0 && System.currentTimeMillis() <= sessionUntil) sessionUntil = Long.MAX_VALUE; }
    public static boolean sessionValid() { return System.currentTimeMillis() <= sessionUntil; }
    public static void endSession() { sessionUntil = 0; }
}
