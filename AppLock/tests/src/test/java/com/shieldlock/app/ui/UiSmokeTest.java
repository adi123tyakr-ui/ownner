package com.shieldlock.app.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.FakeAndroidKeyStore;
import com.shieldlock.app.core.SecureStore;
import com.shieldlock.app.core.Vault;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/**
 * Launches the real activities on Robolectric's Android 14 runtime and builds every screen with
 * real data. Saves a PNG of each screen to target/screenshots (native graphics) for UI review.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UiSmokeTest {
    private static final File SHOTS = new File("target/screenshots");

    @Before public void setUp() {
        FakeAndroidKeyStore.install();
        FakeAndroidKeyStore.KEYS.clear();
        SecureStore.clearCache();
        Auth.endSession();
        MainActivity.decoy = false;
        SHOTS.mkdirs();
    }

    @After public void tearDown() { Auth.endSession(); Vault.lockNow(); }

    static void settle() {
        for (int i = 0; i < 30; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100));
            try { Thread.sleep(15); } catch (InterruptedException ignored) { }
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    static void shot(android.app.Activity a, String name) throws Exception {
        View root = a.getWindow().getDecorView();
        int w = root.getWidth() > 0 ? root.getWidth() : 822, h = root.getHeight() > 0 ? root.getHeight() : 1782;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new android.graphics.Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(SHOTS, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    static List<View> find(View v, String text) {
        List<View> out = new ArrayList<>();
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) out.addAll(find(((ViewGroup) v).getChildAt(i), text));
        return out;
    }

    static boolean contains(View v, String fragment) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(fragment)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (contains(((ViewGroup) v).getChildAt(i), fragment)) return true;
        return false;
    }

    static void type(View root, String digits) {
        for (char ch : digits.toCharArray()) {
            List<View> keys = find(root, String.valueOf(ch));
            assertFalse("no key " + ch, keys.isEmpty());
            keys.get(0).performClick();
        }
    }

    static List<View> byDesc(View v, String desc) {
        List<View> out = new ArrayList<>();
        if (v.getContentDescription() != null && desc.contentEquals(v.getContentDescription())) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) out.addAll(byDesc(((ViewGroup) v).getChildAt(i), desc));
        return out;
    }

    /** Presses the keypad's confirm key (used when the PIN length is not fixed). */
    static void confirm(View root) {
        List<View> k = byDesc(root, "Confirm");
        assertFalse("no confirm key", k.isEmpty());
        k.get(0).performClick();
    }

    private MainActivity launch() {
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        settle();
        return ctl.get();
    }

    @Test public void firstRunShowsOnboarding() throws Exception {
        MainActivity a = launch();
        assertTrue(a.current() instanceof OnboardingScreens.Welcome);
        shot(a, "01-welcome");
        a.push(new OnboardingScreens.ChooseLock()); settle(); shot(a, "02-choose-lock");
        a.push(new OnboardingScreens.CredentialSetup(OnboardingScreens.PRIMARY, Auth.PIN)); settle();
        shot(a, "03-set-pin");
        View root = a.getWindow().getDecorView();
        type(root, "482915");
        confirm(root);
        settle();
        type(a.getWindow().getDecorView(), "482915");
        confirm(a.getWindow().getDecorView());
        settle();
        assertTrue("PIN saved through the real UI", Auth.isSetUp(a));
        assertTrue(Auth.checkPrimary(a, "482915".toCharArray()));
        shot(a, "04-after-pin-setup");
    }

    @Test public void gateUnlocksWithCorrectPinAndCountsWrongOnes() throws Exception {
        Auth.setPrimary(RuntimeEnvironmentHolder.app(), Auth.PIN, "482915".toCharArray());
        MainActivity a = launch();
        View root = a.getWindow().getDecorView();
        assertTrue("lock gate shown", contains(root, "Unlock") || contains(root, "PIN"));
        shot(a, "05-lock-gate");
        type(root, "000000");
        settle();
        assertEquals(1, Auth.failures(a));
        assertTrue(EventLog.countSince(a, EventLog.UNLOCK_FAILED, 0) >= 1);
        type(a.getWindow().getDecorView(), "482915");
        settle();
        assertTrue("session started after correct PIN", Auth.sessionValid());
        assertTrue(a.current() instanceof HomeScreens.Dashboard);
        shot(a, "06-dashboard");
    }

    @Test public void everyScreenBuilds() throws Exception {
        Auth.setPrimary(RuntimeEnvironmentHolder.app(), Auth.PIN, "482915".toCharArray());
        Auth.startSession();
        MainActivity a = launch();
        assertTrue(a.current() instanceof HomeScreens.Dashboard);
        Object[][] screens = {
                {"10-dashboard", new HomeScreens.Dashboard()},
                {"11-apps", new AppScreens.InstalledApps()},
                {"12-suggestions", new AppScreens.Suggestions(false)},
                {"13-lock-management", new AppScreens.LockManagement()},
                {"14-vault-locked", new VaultScreens.VaultHome()},
                {"15-intruder", new SecurityScreens.Intruder()},
                {"16-anti-theft", new SecurityScreens.AntiTheft()},
                {"17-protection", new SecurityScreens.Protection()},
                {"18-scanner", new SecurityScreens.Scanner()},
                {"19-app-risk", new SecurityScreens.AppRiskDetail("com.shieldlock.app")},
                {"20-privacy", new SecurityScreens.Privacy()},
                {"21-reports", new SecurityScreens.Reports()},
                {"22-timeline", new SecurityScreens.Timeline()},
                {"23-emergency", new EmergencyScreen()},
                {"24-emergency-exit", new EmergencyScreen.Exit()},
                {"25-settings", new SettingsScreens.Main()},
                {"26-backup", new SettingsScreens.BackupRestore()},
                {"27-automation", new SettingsScreens.Automation()},
                {"28-about", new SettingsScreens.About()},
                {"29-more", new HomeScreens.More()},
                {"30-permissions", new OnboardingScreens.Permissions(false)},
                {"31-biometric", new OnboardingScreens.BiometricSetup(false)},
                {"32-recovery-code", new OnboardingScreens.RecoveryCode(false)},
                {"33-recover-access", new OnboardingScreens.RecoverAccess()},
                {"34-confirm", new OnboardingScreens.Confirm(new Runnable() { @Override public void run() { } })},
        };
        for (Object[] s : screens) {
            Screen sc = (Screen) s[1];
            a.push(sc);
            settle();
            assertSame(s[0] + " is current", sc, a.current());
            assertNotNull(sc.title());
            shot(a, (String) s[0]);
        }

        // Vault: unlock through the real vault panel with the PIN, then open each vault screen
        a.setRoot(new VaultScreens.VaultHome());
        settle();
        type(a.getWindow().getDecorView(), "482915");
        settle();
        assertTrue("vault unlocked via PIN", Vault.isUnlocked(a));
        shot(a, "40-vault");
        Object[][] vault = {
                {"41-notes", new VaultScreens.Notes()},
                {"42-note-editor", new VaultScreens.NoteEditor(null)},
                {"43-passwords", new VaultScreens.Passwords()},
                {"44-password-editor", new VaultScreens.PasswordEditor(null)},
        };
        for (Object[] s : vault) {
            a.push((Screen) s[1]);
            settle();
            assertFalse("vault stays unlocked", contains(a.getWindow().getDecorView(), "Unlock vault"));
            shot(a, (String) s[0]);
        }

        // Scanner end-to-end: run a scan with the real package manager
        SecurityScreens.Scanner sc = new SecurityScreens.Scanner();
        a.setRoot(sc);
        settle();
        find(a.getWindow().getDecorView(), "Start scan").get(0).performClick();
        settle();
        assertTrue("scan finished", contains(a.getWindow().getDecorView(), "Scan again"));
        shot(a, "45-scan-result");

        // theme switch
        com.shieldlock.app.core.Settings.set(a, com.shieldlock.app.core.Settings.THEME, "light");
        a.setRoot(new HomeScreens.Dashboard());
        settle();
        shot(a, "46-dashboard-light");
    }

    @Test public void decoyPinOpensSeparateSpace() throws Exception {
        android.app.Application app = RuntimeEnvironmentHolder.app();
        Auth.setPrimary(app, Auth.PIN, "482915".toCharArray());
        assertNull(Auth.setSecondaryPin(app, "decoy_hash", "731946".toCharArray()));
        MainActivity a = launch();
        type(a.getWindow().getDecorView(), "731946");
        confirm(a.getWindow().getDecorView());
        settle();
        assertTrue(MainActivity.decoy);
        assertTrue(a.current() instanceof VaultScreens.DecoyHome);
        assertEquals(Vault.DECOY, Vault.space());
        shot(a, "50-decoy-home");
    }

    @Test public void appLockScreenShowsForProtectedApp() throws Exception {
        android.app.Application app = RuntimeEnvironmentHolder.app();
        Auth.setPrimary(app, Auth.PIN, "482915".toCharArray());
        Intent i = new Intent(app, LockActivity.class).putExtra(LockActivity.EXTRA_PKG, "com.whatsapp");
        ActivityController<LockActivity> ctl = Robolectric.buildActivity(LockActivity.class, i).setup();
        settle();
        LockActivity la = ctl.get();
        shot(la, "60-app-lock");
        type(la.getWindow().getDecorView(), "482915");
        settle();
        assertTrue("lock screen closes after correct PIN", la.isFinishing());
    }
}
