package com.shieldlock.app.ui;

import android.app.Activity;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

import com.shieldlock.app.core.DeviceSecurity;

/**
 * Fingerprint / face unlock through the system BiometricPrompt (Android 9+). Face unlock is used
 * only where the device offers it through BiometricPrompt (BIOMETRIC_WEAK class on Android 11+).
 * The biometric data never reaches ShieldLock - the system only reports success or failure.
 */
public final class Bio {
    private Bio() {}

    public interface Callback {
        void onSuccess();
        void onFail(String message);
    }

    public static boolean supported(Activity a) {
        return Build.VERSION.SDK_INT >= 28 && DeviceSecurity.biometricStatus(a) == 0;
    }

    public static CancellationSignal prompt(Activity a, String title, String sub, final Callback cb) {
        if (Build.VERSION.SDK_INT < 28) { cb.onFail("Biometric unlock needs Android 9 or newer"); return null; }
        BiometricPrompt.Builder b = new BiometricPrompt.Builder(a)
                .setTitle(title)
                .setSubtitle(sub)
                .setNegativeButton("Use PIN", a.getMainExecutor(), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { cb.onFail(null); }
                });
        if (Build.VERSION.SDK_INT >= 29) b.setConfirmationRequired(false);
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.BIOMETRIC_WEAK);
        }
        CancellationSignal cs = new CancellationSignal();
        try {
            b.build().authenticate(cs, a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { cb.onSuccess(); }
                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    cb.onFail(code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                            ? null : String.valueOf(msg));
                }
            });
        } catch (RuntimeException e) {
            cb.onFail("Biometric prompt unavailable");
        }
        return cs;
    }
}
