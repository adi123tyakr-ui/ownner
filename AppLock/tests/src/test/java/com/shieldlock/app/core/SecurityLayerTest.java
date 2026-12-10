package com.shieldlock.app.core;

import android.content.Context;
import android.net.Uri;

import org.robolectric.RuntimeEnvironment;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.Assert.*;

/** Runs the real storage, authentication, vault and backup code on Robolectric's Android runtime. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SecurityLayerTest {
    private Context c;

    @Before public void setUp() {
        FakeAndroidKeyStore.install();
        FakeAndroidKeyStore.KEYS.clear();
        SecureStore.clearCache();
        c = RuntimeEnvironment.getApplication();
    }

    @Test public void secureStoreIsEncryptedAndPersistent() throws Exception {
        SecureStore s = SecureStore.get(c, "main");
        s.put("note", "very-private-value");
        s.put("n", 42);
        SecureStore.clearCache();
        SecureStore s2 = SecureStore.get(c, "main");
        assertEquals("very-private-value", s2.getString("note", null));
        assertEquals(42, s2.getInt("n", 0));
        File f = new File(c.getFilesDir(), "secure/main.bin");
        assertTrue(f.exists());
        byte[] raw = java.nio.file.Files.readAllBytes(f.toPath());
        assertFalse("plaintext on disk", new String(raw, StandardCharsets.ISO_8859_1).contains("very-private-value"));
    }

    @Test public void tamperedStoreIsQuarantinedNotTrusted() throws Exception {
        SecureStore.get(c, "main").put("k", "v");
        SecureStore.clearCache();
        File f = new File(c.getFilesDir(), "secure/main.bin");
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) { r.seek(r.length() - 3); r.write(0x55); }
        SecureStore s = SecureStore.get(c, "main");
        assertNull("tampered data must not be returned", s.getString("k", null));
    }

    private static char[] p(String s) { return s.toCharArray(); }

    @Test public void pinLifecycleCooldownDecoyEmergency() {
        assertFalse(Auth.isSetUp(c));
        Auth.setPrimary(c, Auth.PIN, p("482915"));
        assertTrue(Auth.isSetUp(c));
        assertEquals(6, Auth.pinLength(c));
        String raw = SecureStore.get(c, "main").getString("cred_hash", "");
        assertFalse(raw.contains("482915"));

        assertEquals(Auth.Outcome.OK, Auth.verify(c, p("482915"), null).outcome);
        for (int i = 1; i <= Policies.FREE_ATTEMPTS; i++) {
            Auth.Result r = Auth.verify(c, p("000000"), null);
            assertEquals(Auth.Outcome.FAIL, r.outcome);
            assertEquals(0, r.waitMs);
        }
        Auth.Result fifth = Auth.verify(c, p("000000"), null);
        assertEquals(30_000, fifth.waitMs);
        assertEquals("correct PIN refused during cooldown", Auth.Outcome.LOCKED, Auth.verify(c, p("482915"), null).outcome);
        assertTrue(EventLog.countSince(c, EventLog.UNLOCK_FAILED, 0) >= 5);
        assertEquals(1, EventLog.countSince(c, EventLog.LOCKOUT, 0));
        assertFalse("no biometric bypass during cooldown", Auth.biometricAllowed(c));

        // counters survive a restart (cache cleared) and are encrypted
        SecureStore.clearCache();
        assertEquals(5, Auth.failures(c));
        Auth.resetFailures(c);

        assertNull(Auth.setSecondaryPin(c, "decoy_hash", p("731946")));
        assertNotNull("must differ from main", Auth.setSecondaryPin(c, "emergency_hash", p("482915")));
        assertNotNull("must differ from decoy", Auth.setSecondaryPin(c, "emergency_hash", p("731946")));
        assertNull(Auth.setSecondaryPin(c, "emergency_hash", p("258036")));
        assertEquals(Auth.Outcome.DECOY, Auth.verify(c, p("731946"), null).outcome);
        assertFalse(Emergency.isActive(c));
        assertEquals(Auth.Outcome.EMERGENCY, Auth.verify(c, p("258036"), null).outcome);
        assertTrue(Emergency.isActive(c));
        assertFalse("biometrics off in emergency", Auth.biometricAllowed(c));
        Emergency.deactivate(c);
        assertFalse(Emergency.isActive(c));
    }

    @Test public void recoveryCodeIsOneTime() {
        Auth.setPrimary(c, Auth.PASSWORD, p("long password"));
        String code = Auth.newRecoveryCode(c);
        assertEquals(Auth.Outcome.FAIL, Auth.useRecoveryCode(c, "AAAA-BBBB-CCCC-DDDD").outcome);
        assertEquals(Auth.Outcome.OK, Auth.useRecoveryCode(c, code.toLowerCase().replace("-", " ")).outcome);
        assertFalse(Auth.hasRecoveryCode(c));
        assertEquals(Auth.Outcome.FAIL, Auth.useRecoveryCode(c, code).outcome);
    }

    @Test public void vaultImportOpenDeleteAndBackupRoundTrip() throws Exception {
        Auth.setPrimary(c, Auth.PIN, p("482915"));
        Vault.unlock(Vault.MAIN);
        byte[] photo = CryptoCore.random(200_000);
        File src = new File(c.getCacheDir(), "holiday.jpg");
        try (FileOutputStream o = new FileOutputStream(src)) { o.write(photo); }
        Vault.Item it = Vault.importUri(c, Uri.fromFile(src), false);
        assertEquals(200_000, it.size);
        try (InputStream in = Vault.open(c, it.id)) { assertArrayEquals(photo, CryptoCore.readAll(in)); }
        byte[] stored = java.nio.file.Files.readAllBytes(Vault.fileFor(c, it.id).toPath());
        assertFalse("vault file is not plaintext", Arrays.equals(Arrays.copyOf(stored, 64), Arrays.copyOf(photo, 64)));
        JSONObject note = new JSONObject().put("title", "Bank").put("body", "PIN hint");
        Vault.save(c, "notes", note);
        assertEquals(1, Vault.count(c, "notes"));

        // decoy space is isolated
        Vault.unlock(Vault.DECOY);
        assertTrue(Vault.items(c, null).isEmpty());
        assertEquals(0, Vault.count(c, "notes"));
        Vault.unlock(Vault.MAIN);

        File backup = new File(c.getCacheDir(), "b.slbk");
        Backup.Summary s = Backup.export(c, Uri.fromFile(backup), p("backup-pass-1"));
        assertEquals(1, s.files);
        assertFalse(new String(java.nio.file.Files.readAllBytes(backup.toPath()), StandardCharsets.ISO_8859_1).contains("PIN hint"));

        // simulate a new phone: wipe everything including keys
        Vault.delete(c, it.id);
        Vault.remove(c, "notes", note.getString("id"));
        FakeAndroidKeyStore.KEYS.clear();
        deleteTree(c.getFilesDir());
        SecureStore.clearCache();
        assertFalse(Auth.isSetUp(c));

        try { Backup.restore(c, Uri.fromFile(backup), p("wrong-password")); fail("wrong password accepted"); }
        catch (SecurityException expected) { }
        Backup.Summary r = Backup.restore(c, Uri.fromFile(backup), p("backup-pass-1"));
        assertEquals(1, r.files);
        SecureStore.clearCache();
        assertTrue(Auth.isSetUp(c));
        assertEquals(Auth.Outcome.OK, Auth.verify(c, p("482915"), null).outcome);
        Vault.unlock(Vault.MAIN);
        assertEquals(1, Vault.items(c, null).size());
        try (InputStream in = Vault.open(c, Vault.items(c, null).get(0).id)) { assertArrayEquals(photo, CryptoCore.readAll(in)); }
        assertEquals("Bank", Vault.list(c, "notes").getJSONObject(0).getString("title"));
    }

    @Test public void lockDecisionUsesProfilesAndTrust() {
        Auth.setPrimary(c, Auth.PIN, p("482915"));
        AppLockManager.setLocked(c, "com.whatsapp", true);
        assertTrue(AppLockManager.isLocked(c, "com.whatsapp"));
        assertTrue(AppLockManager.shouldLock(c, "com.whatsapp"));
        AppLockManager.markUnlocked("com.whatsapp");
        assertFalse(AppLockManager.shouldLock(c, "com.whatsapp"));
        AppLockManager.markLeft("com.whatsapp");
        assertTrue("relock on exit", AppLockManager.shouldLock(c, "com.whatsapp"));
        assertFalse(AppLockManager.shouldLock(c, "com.example.notlocked"));
        AppLockManager.addProfile(c, "Work");
        AppLockManager.switchProfile(c, "Work");
        assertTrue("a new profile starts as a copy of the current list", AppLockManager.isLocked(c, "com.whatsapp"));
        AppLockManager.setLocked(c, "com.whatsapp", false);
        AppLockManager.setLocked(c, "com.slack", true);
        assertFalse(AppLockManager.isLocked(c, "com.whatsapp"));
        AppLockManager.switchProfile(c, AppLockManager.DEFAULT_PROFILE);
        assertTrue("profiles keep separate lists", AppLockManager.isLocked(c, "com.whatsapp"));
        assertFalse(AppLockManager.isLocked(c, "com.slack"));
    }

    private static void deleteTree(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File x : k) { if (x.isDirectory()) deleteTree(x); x.delete(); }
    }
}
