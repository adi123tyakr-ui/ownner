package com.shieldlock.app.core;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;

import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;

/**
 * AES-256-GCM keys held in the Android Keystore. Key material never leaves the secure hardware
 * (TEE / StrongBox where available); the app only receives an opaque handle.
 */
public final class Keystore {
    private Keystore() {}

    public static final String STORE_KEY = "shieldlock_store_v1";
    public static final String VAULT_KEY = "shieldlock_vault_v1";
    private static final String PROVIDER = "AndroidKeyStore";

    public static synchronized SecretKey key(String alias) throws GeneralSecurityException {
        try {
            KeyStore ks = KeyStore.getInstance(PROVIDER);
            ks.load(null);
            KeyStore.Entry e = ks.getEntry(alias, null);
            if (e instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) e).getSecretKey();
            return create(alias, Build.VERSION.SDK_INT >= 28);
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
    }

    private static SecretKey create(String alias, boolean strongBox) throws GeneralSecurityException {
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true);
        if (strongBox && Build.VERSION.SDK_INT >= 28) b.setIsStrongBoxBacked(true);
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
        try {
            g.init(b.build());
            return g.generateKey();
        } catch (GeneralSecurityException | RuntimeException e) {
            if (strongBox) return create(alias, false); // no StrongBox chip on this device
            throw e;
        }
    }

    public static CryptoCore.KeyWrapper wrapper(final String alias) {
        return new CryptoCore.KeyWrapper() {
            @Override public byte[] wrap(byte[] plain) throws GeneralSecurityException {
                return CryptoCore.encrypt(key(alias), plain, alias.getBytes());
            }
            @Override public byte[] unwrap(byte[] wrapped) throws GeneralSecurityException {
                return CryptoCore.decrypt(key(alias), wrapped, alias.getBytes());
            }
        };
    }

    /** "StrongBox", "Hardware (TEE)" or "Software" - shown in the security report. */
    public static String keyProtection(String alias) {
        try {
            SecretKey k = key(alias);
            SecretKeyFactory f = SecretKeyFactory.getInstance(k.getAlgorithm(), PROVIDER);
            KeyInfo info = (KeyInfo) f.getKeySpec(k, KeyInfo.class);
            if (Build.VERSION.SDK_INT >= 31) {
                int level = info.getSecurityLevel();
                if (level == KeyProperties.SECURITY_LEVEL_STRONGBOX) return "StrongBox";
                if (level == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT) return "Hardware (TEE)";
                if (level == KeyProperties.SECURITY_LEVEL_SOFTWARE) return "Software";
                return "Unknown";
            }
            //noinspection deprecation
            return info.isInsideSecureHardware() ? "Hardware" : "Software";
        } catch (GeneralSecurityException | RuntimeException e) {
            return "Unavailable";
        }
    }

    public static void deleteAll() {
        try {
            KeyStore ks = KeyStore.getInstance(PROVIDER);
            ks.load(null);
            ks.deleteEntry(STORE_KEY);
            ks.deleteEntry(VAULT_KEY);
        } catch (Exception ignored) {
        }
    }
}
