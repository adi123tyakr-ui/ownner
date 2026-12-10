package com.shieldlock.app.core;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.crypto.SecretKey;

import static org.junit.Assert.*;

/** Pure-JVM tests of the cryptographic core (no Android classes involved). */
public class CryptoCoreTest {

    @Test public void hashIsSaltedAndVerifies() {
        String h1 = CryptoCore.hashSecret("482915".toCharArray());
        String h2 = CryptoCore.hashSecret("482915".toCharArray());
        assertNotEquals("same secret must produce different salted hashes", h1, h2);
        assertTrue(h1.startsWith("v1$" + CryptoCore.PBKDF2_ITERATIONS + "$"));
        assertFalse("hash must not contain the secret", h1.contains("482915"));
        assertTrue(CryptoCore.verifySecret("482915".toCharArray(), h1));
        assertFalse(CryptoCore.verifySecret("482916".toCharArray(), h1));
        assertFalse(CryptoCore.verifySecret("".toCharArray(), h1));
        assertFalse(CryptoCore.verifySecret("482915".toCharArray(), null));
        assertFalse(CryptoCore.verifySecret("482915".toCharArray(), "garbage"));
    }

    @Test public void aesGcmRoundTripAndTamperDetection() throws Exception {
        SecretKey k = CryptoCore.newAesKey();
        byte[] plain = "top secret".getBytes("UTF-8");
        byte[] ct = CryptoCore.encrypt(k, plain, "aad".getBytes());
        byte[] ct2 = CryptoCore.encrypt(k, plain, "aad".getBytes());
        assertFalse("random IV: ciphertexts differ", Arrays.equals(ct, ct2));
        assertArrayEquals(plain, CryptoCore.decrypt(k, ct, "aad".getBytes()));
        try { CryptoCore.decrypt(k, ct, "other".getBytes()); fail("wrong AAD accepted"); } catch (GeneralSecurityException expected) { }
        ct[ct.length - 1] ^= 1;
        try { CryptoCore.decrypt(k, ct, "aad".getBytes()); fail("tampered ciphertext accepted"); } catch (GeneralSecurityException expected) { }
        try { CryptoCore.decrypt(CryptoCore.newAesKey(), ct2, "aad".getBytes()); fail("wrong key accepted"); } catch (GeneralSecurityException expected) { }
    }

    private static byte[] enc(byte[] plain, CryptoCore.KeyWrapper w) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CryptoCore.encryptStream(new ByteArrayInputStream(plain), out, w);
        return out.toByteArray();
    }

    private static byte[] dec(byte[] blob, CryptoCore.KeyWrapper w) throws Exception {
        try (InputStream in = CryptoCore.decryptStream(new ByteArrayInputStream(blob), w)) { return CryptoCore.readAll(in); }
    }

    @Test public void streamRoundTripAllSizes() throws Exception {
        CryptoCore.KeyWrapper w = CryptoCore.aesWrapper(CryptoCore.newAesKey());
        int[] sizes = {0, 1, 100, CryptoCore.CHUNK - 1, CryptoCore.CHUNK, CryptoCore.CHUNK + 1, 3 * CryptoCore.CHUNK + 17};
        for (int n : sizes) {
            byte[] p = CryptoCore.random(n);
            assertArrayEquals("size " + n, p, dec(enc(p, w), w));
        }
    }

    @Test public void streamDetectsTruncationReorderAndWrongKey() throws Exception {
        CryptoCore.KeyWrapper w = CryptoCore.aesWrapper(CryptoCore.newAesKey());
        byte[] p = CryptoCore.random(3 * CryptoCore.CHUNK + 5);
        byte[] blob = enc(p, w);
        // drop the final chunk: a truncated file must not decrypt silently
        byte[] cut = Arrays.copyOf(blob, blob.length - 40);
        assertRejected(cut, w);
        byte[] flipped = blob.clone();
        flipped[blob.length / 2] ^= 0x10;
        assertRejected(flipped, w);
        byte[] extra = Arrays.copyOf(blob, blob.length + 10);
        assertRejected(extra, w);
        assertRejected(blob, CryptoCore.aesWrapper(CryptoCore.newAesKey()));
    }

    private static void assertRejected(byte[] blob, CryptoCore.KeyWrapper w) {
        try { dec(blob, w); fail("corrupted stream accepted"); } catch (IOException | GeneralSecurityException expected) {
        } catch (Exception other) { /* any failure is acceptable, silent success is not */ }
    }

    @Test public void passwordKeyIsDeterministicPerSalt() throws Exception {
        byte[] salt = CryptoCore.random(16);
        SecretKey a = CryptoCore.passwordKey("correct horse".toCharArray(), salt, 1000);
        SecretKey b = CryptoCore.passwordKey("correct horse".toCharArray(), salt, 1000);
        SecretKey c = CryptoCore.passwordKey("correct horsf".toCharArray(), salt, 1000);
        assertArrayEquals(a.getEncoded(), b.getEncoded());
        assertFalse(Arrays.equals(a.getEncoded(), c.getEncoded()));
        assertEquals(32, a.getEncoded().length);
    }

    @Test public void generatorHonoursClassesAndLength() {
        for (int i = 0; i < 200; i++) {
            String p = CryptoCore.generatePassword(16, true, true, true);
            assertEquals(16, p.length());
            assertTrue(p.matches(".*[a-z].*") && p.matches(".*[A-Z].*") && p.matches(".*[0-9].*") && p.matches(".*[^A-Za-z0-9].*"));
        }
        assertTrue(CryptoCore.generatePassword(12, false, false, false).matches("[a-z]{12}"));
        assertEquals(8, CryptoCore.generatePassword(3, true, true, true).length());
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 500; i++) assertTrue("duplicate generated", seen.add(CryptoCore.generatePassword(20, true, true, true)));
    }

    @Test public void recoveryCodeFormat() {
        for (int i = 0; i < 100; i++) assertTrue(CryptoCore.recoveryCode().matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}"));
    }

    @Test public void strength() {
        assertEquals(0, CryptoCore.strength("abc"));
        assertTrue(CryptoCore.strength("password") <= 1);
        assertEquals(4, CryptoCore.strength("Tr0ub4dor&3-horse"));
    }

    @Test public void sha256KnownVector() throws Exception {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", CryptoCore.sha256Hex("abc".getBytes("US-ASCII")));
        assertEquals(CryptoCore.sha256Hex("abc".getBytes("US-ASCII")), CryptoCore.sha256Hex(new ByteArrayInputStream("abc".getBytes("US-ASCII"))));
    }
}
