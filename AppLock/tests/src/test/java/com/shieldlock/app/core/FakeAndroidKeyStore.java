package com.shieldlock.app.core;

import android.security.keystore.KeyGenParameterSpec;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.Key;
import java.security.KeyStoreSpi;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.spec.AlgorithmParameterSpec;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.KeyGeneratorSpi;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * Test-only stand-in for the "AndroidKeyStore" JCA provider, which Robolectric does not emulate.
 * Keys live in memory (software); on a phone the real provider keeps them in TEE/StrongBox.
 */
public final class FakeAndroidKeyStore extends Provider {
    public static final ConcurrentHashMap<String, SecretKey> KEYS = new ConcurrentHashMap<>();

    public FakeAndroidKeyStore() {
        super("AndroidKeyStore", 1.0, "test fake");
        put("KeyStore.AndroidKeyStore", Store.class.getName());
        put("KeyGenerator.AES", Gen.class.getName());
    }

    public static synchronized void install() {
        Provider p = Security.getProvider("AndroidKeyStore");
        // Each Robolectric sandbox has its own class loader: replace a provider left by another one.
        if (p != null && p.getClass() == FakeAndroidKeyStore.class) return;
        if (p != null) Security.removeProvider("AndroidKeyStore");
        Security.addProvider(new FakeAndroidKeyStore());
    }

    public static final class Gen extends KeyGeneratorSpi {
        private String alias;
        @Override protected void engineInit(SecureRandom r) { throw new IllegalStateException("spec required"); }
        @Override protected void engineInit(AlgorithmParameterSpec p, SecureRandom r) {
            KeyGenParameterSpec s = (KeyGenParameterSpec) p;
            if (s.isStrongBoxBacked()) throw new IllegalStateException("no StrongBox in tests"); // exercises fallback
            alias = s.getKeystoreAlias();
        }
        @Override protected void engineInit(int size, SecureRandom r) { throw new IllegalStateException("spec required"); }
        @Override protected SecretKey engineGenerateKey() {
            SecretKey k = new SecretKeySpec(CryptoCore.random(32), "AES");
            KEYS.put(alias, k);
            return k;
        }
    }

    public static final class Store extends KeyStoreSpi {
        @Override public Key engineGetKey(String a, char[] p) { return KEYS.get(a); }
        @Override public java.security.KeyStore.Entry engineGetEntry(String a, java.security.KeyStore.ProtectionParameter p) {
            SecretKey k = KEYS.get(a);
            return k == null ? null : new java.security.KeyStore.SecretKeyEntry(k);
        }
        @Override public Certificate[] engineGetCertificateChain(String a) { return null; }
        @Override public Certificate engineGetCertificate(String a) { return null; }
        @Override public Date engineGetCreationDate(String a) { return new Date(); }
        @Override public void engineSetKeyEntry(String a, Key k, char[] p, Certificate[] c) { KEYS.put(a, (SecretKey) k); }
        @Override public void engineSetKeyEntry(String a, byte[] k, Certificate[] c) { throw new UnsupportedOperationException(); }
        @Override public void engineSetCertificateEntry(String a, Certificate c) { throw new UnsupportedOperationException(); }
        @Override public void engineDeleteEntry(String a) { KEYS.remove(a); }
        @Override public Enumeration<String> engineAliases() { return Collections.enumeration(KEYS.keySet()); }
        @Override public boolean engineContainsAlias(String a) { return KEYS.containsKey(a); }
        @Override public int engineSize() { return KEYS.size(); }
        @Override public boolean engineIsKeyEntry(String a) { return KEYS.containsKey(a); }
        @Override public boolean engineIsCertificateEntry(String a) { return false; }
        @Override public String engineGetCertificateAlias(Certificate c) { return null; }
        @Override public void engineStore(OutputStream o, char[] p) { }
        @Override public void engineLoad(InputStream i, char[] p) { }
    }
}
