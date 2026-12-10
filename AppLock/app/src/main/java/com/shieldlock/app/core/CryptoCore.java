package com.shieldlock.app.core;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Platform-independent cryptography used by ShieldLock. No Android imports so it can be
 * unit-tested on a plain JVM.
 *
 * - Secrets (PIN / pattern / password) are stored only as salted PBKDF2-HMAC-SHA256 hashes.
 * - Data is encrypted with AES-256-GCM (128-bit tag, 96-bit random IV).
 * - Large files use envelope encryption: a random per-file AES-256 data key encrypts the file in
 *   authenticated chunks; the data key itself is wrapped by a {@link KeyWrapper} (Android
 *   Keystore on-device, or a password-derived key for backups).
 */
public final class CryptoCore {
    private CryptoCore() {}

    public static final int PBKDF2_ITERATIONS = 120_000;
    public static final int BACKUP_ITERATIONS = 310_000;
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_LEN = 12;
    public static final int CHUNK = 64 * 1024;
    private static final byte[] STREAM_MAGIC = {'S', 'L', 'V', '2'};
    private static final SecureRandom RNG = new SecureRandom();

    /** Wraps/unwraps small secrets such as per-file data keys. */
    public interface KeyWrapper {
        byte[] wrap(byte[] plain) throws GeneralSecurityException;
        byte[] unwrap(byte[] wrapped) throws GeneralSecurityException;
    }

    public static byte[] random(int n) {
        byte[] b = new byte[n];
        RNG.nextBytes(b);
        return b;
    }

    public static SecretKey newAesKey() {
        return new SecretKeySpec(random(32), "AES");
    }

    // ---------------------------------------------------------------- hashing of secrets

    public static byte[] pbkdf2(char[] secret, byte[] salt, int iterations, int bits) {
        PBEKeySpec spec = new PBEKeySpec(secret, salt, iterations, bits);
        try {
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return f.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }

    /** Returns "v1$iterations$salt$hash" (Base64). Never store the secret itself. */
    public static String hashSecret(char[] secret) {
        return hashSecret(secret, PBKDF2_ITERATIONS);
    }

    public static String hashSecret(char[] secret, int iterations) {
        byte[] salt = random(16);
        byte[] h = pbkdf2(secret, salt, iterations, 256);
        Base64.Encoder enc = Base64.getEncoder();
        return "v1$" + iterations + "$" + enc.encodeToString(salt) + "$" + enc.encodeToString(h);
    }

    public static boolean verifySecret(char[] secret, String stored) {
        if (stored == null || secret == null) return false;
        String[] p = stored.split("\\$");
        if (p.length != 4 || !"v1".equals(p[0])) return false;
        int it;
        try { it = Integer.parseInt(p[1]); } catch (NumberFormatException e) { return false; }
        byte[] salt = Base64.getDecoder().decode(p[2]);
        byte[] expect = Base64.getDecoder().decode(p[3]);
        byte[] got = pbkdf2(secret, salt, it, expect.length * 8);
        boolean ok = MessageDigest.isEqual(expect, got);
        Arrays.fill(got, (byte) 0);
        return ok;
    }

    public static void wipe(char[] c) { if (c != null) Arrays.fill(c, '\0'); }
    public static void wipe(byte[] b) { if (b != null) Arrays.fill(b, (byte) 0); }

    // ---------------------------------------------------------------- AES-GCM (small data)

    /** Output: iv(12) || ciphertext+tag. The provider chooses the IV (required by Keystore). */
    public static byte[] encrypt(SecretKey key, byte[] plain, byte[] aad) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key);
        if (aad != null) c.updateAAD(aad);
        byte[] ct = c.doFinal(plain);
        byte[] iv = c.getIV();
        if (iv == null || iv.length != IV_LEN) throw new GeneralSecurityException("unexpected IV");
        byte[] out = new byte[IV_LEN + ct.length];
        System.arraycopy(iv, 0, out, 0, IV_LEN);
        System.arraycopy(ct, 0, out, IV_LEN, ct.length);
        return out;
    }

    public static byte[] decrypt(SecretKey key, byte[] blob, byte[] aad) throws GeneralSecurityException {
        if (blob == null || blob.length < IV_LEN + 16) throw new GeneralSecurityException("ciphertext too short");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, blob, 0, IV_LEN));
        if (aad != null) c.updateAAD(aad);
        return c.doFinal(blob, IV_LEN, blob.length - IV_LEN);
    }

    /** Key wrapper backed by an ordinary AES key (used for backups and tests). */
    public static KeyWrapper aesWrapper(final SecretKey kek) {
        return new KeyWrapper() {
            @Override public byte[] wrap(byte[] plain) throws GeneralSecurityException {
                return encrypt(kek, plain, STREAM_MAGIC);
            }
            @Override public byte[] unwrap(byte[] wrapped) throws GeneralSecurityException {
                return decrypt(kek, wrapped, STREAM_MAGIC);
            }
        };
    }

    public static SecretKey passwordKey(char[] password, byte[] salt, int iterations) {
        byte[] k = pbkdf2(password, salt, iterations, 256);
        SecretKey key = new SecretKeySpec(k, "AES");
        wipe(k);
        return key;
    }

    // ---------------------------------------------------------------- chunked streams (files)

    private static byte[] chunkAad(long index, boolean last) {
        byte[] a = new byte[9];
        for (int i = 0; i < 8; i++) a[i] = (byte) (index >>> (56 - 8 * i));
        a[8] = (byte) (last ? 1 : 0);
        return a;
    }

    /**
     * Encrypts {@code in} to {@code out}. Each chunk is authenticated together with its index and
     * a "last chunk" flag, so reordering, truncation and appending are all detected.
     * Returns the number of plaintext bytes processed.
     */
    public static long encryptStream(InputStream in, OutputStream out, KeyWrapper wrapper)
            throws IOException, GeneralSecurityException {
        SecretKey dataKey = newAesKey();
        byte[] raw = dataKey.getEncoded();
        byte[] wrapped = wrapper.wrap(raw);
        wipe(raw);
        DataOutputStream d = new DataOutputStream(out);
        d.write(STREAM_MAGIC);
        d.writeInt(wrapped.length);
        d.write(wrapped);
        byte[] cur = new byte[CHUNK];
        byte[] next = new byte[CHUNK];
        int curLen = readFully(in, cur);
        long index = 0, total = 0;
        while (true) {
            int nextLen = curLen == CHUNK ? readFully(in, next) : 0;
            boolean last = nextLen <= 0;
            byte[] blob = encrypt(dataKey, Arrays.copyOf(cur, Math.max(curLen, 0)), chunkAad(index, last));
            d.writeInt(blob.length);
            d.write(blob);
            total += Math.max(curLen, 0);
            if (last) break;
            byte[] t = cur; cur = next; next = t; curLen = nextLen; index++;
        }
        d.flush();
        wipe(cur); wipe(next);
        return total;
    }

    private static int readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int r = in.read(buf, off, buf.length - off);
            if (r < 0) break;
            off += r;
        }
        return off;
    }

    /** Streaming decryption; throws IOException (wrapping the cause) if authentication fails. */
    public static InputStream decryptStream(InputStream in, KeyWrapper wrapper)
            throws IOException, GeneralSecurityException {
        return new DecryptingInputStream(in, wrapper);
    }

    public static byte[] encryptBytesToStream(byte[] plain, KeyWrapper w) throws IOException, GeneralSecurityException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        encryptStream(new java.io.ByteArrayInputStream(plain), bo, w);
        return bo.toByteArray();
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int r;
        while ((r = in.read(b)) > 0) bo.write(b, 0, r);
        return bo.toByteArray();
    }

    static final class DecryptingInputStream extends InputStream {
        private final DataInputStream in;
        private final SecretKey key;
        private byte[] buf = new byte[0];
        private int pos = 0;
        private long index = 0;
        private boolean done = false;

        DecryptingInputStream(InputStream raw, KeyWrapper w) throws IOException, GeneralSecurityException {
            in = new DataInputStream(raw);
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!Arrays.equals(magic, STREAM_MAGIC)) throw new IOException("Not a ShieldLock encrypted stream");
            int wl = in.readInt();
            if (wl <= 0 || wl > 4096) throw new IOException("Corrupt header");
            byte[] wrapped = new byte[wl];
            in.readFully(wrapped);
            byte[] raw2 = w.unwrap(wrapped);
            key = new SecretKeySpec(raw2, "AES");
            wipe(raw2);
        }

        private boolean fill() throws IOException {
            if (done) return false;
            int len;
            try { len = in.readInt(); } catch (EOFException e) { throw new IOException("Truncated encrypted stream"); }
            if (len < 28 || len > CHUNK + 64) throw new IOException("Corrupt chunk");
            byte[] blob = new byte[len];
            in.readFully(blob);
            byte[] plain = null;
            // A chunk is the last one iff it authenticates with last=1.
            try {
                plain = decrypt(key, blob, chunkAad(index, false));
            } catch (GeneralSecurityException notMiddle) {
                try {
                    plain = decrypt(key, blob, chunkAad(index, true));
                    done = true;
                } catch (GeneralSecurityException e) {
                    throw new IOException("Integrity check failed (tampered or wrong key)", e);
                }
            }
            if (done && in.read() != -1) throw new IOException("Unexpected data after final chunk");
            index++;
            wipe(buf);
            buf = plain;
            pos = 0;
            return true;
        }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            int r = read(one, 0, 1);
            return r <= 0 ? -1 : (one[0] & 0xff);
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            while (pos >= buf.length) {
                if (!fill()) return -1;
            }
            int n = Math.min(len, buf.length - pos);
            System.arraycopy(buf, pos, b, off, n);
            pos += n;
            return n;
        }

        @Override public void close() throws IOException {
            wipe(buf);
            in.close();
        }
    }

    // ---------------------------------------------------------------- helpers

    public static String sha256Hex(byte[] data) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256Hex(InputStream in) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0) md.update(b, 0, r);
            return hex(md.digest());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "!@#$%^&*-_=+?";

    /** Generates a password containing every selected character class. */
    public static String generatePassword(int length, boolean upper, boolean digits, boolean symbols) {
        if (length < 8) length = 8;
        String pool = LOWER + (upper ? UPPER : "") + (digits ? DIGITS : "") + (symbols ? SYMBOLS : "");
        char[] out = new char[length];
        int i = 0;
        out[i++] = LOWER.charAt(RNG.nextInt(LOWER.length()));
        if (upper) out[i++] = UPPER.charAt(RNG.nextInt(UPPER.length()));
        if (digits) out[i++] = DIGITS.charAt(RNG.nextInt(DIGITS.length()));
        if (symbols) out[i++] = SYMBOLS.charAt(RNG.nextInt(SYMBOLS.length()));
        for (; i < length; i++) out[i] = pool.charAt(RNG.nextInt(pool.length()));
        for (int j = length - 1; j > 0; j--) { // Fisher-Yates
            int k = RNG.nextInt(j + 1);
            char t = out[j]; out[j] = out[k]; out[k] = t;
        }
        return new String(out);
    }

    /** Human-friendly one-time recovery code, e.g. "K7QM-2HXR-9PDA-T4WE" (~80 bits). */
    public static String recoveryCode() {
        String alphabet = UPPER + DIGITS;
        StringBuilder sb = new StringBuilder();
        for (int g = 0; g < 4; g++) {
            if (g > 0) sb.append('-');
            for (int i = 0; i < 4; i++) sb.append(alphabet.charAt(RNG.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    /** Rough password strength 0..4 (length + character variety), for UI hints only. */
    public static int strength(String pw) {
        if (pw == null || pw.length() < 6) return 0;
        int classes = 0;
        if (pw.matches(".*[a-z].*")) classes++;
        if (pw.matches(".*[A-Z].*")) classes++;
        if (pw.matches(".*[0-9].*")) classes++;
        if (pw.matches(".*[^A-Za-z0-9].*")) classes++;
        int s = (pw.length() >= 12 ? 2 : pw.length() >= 8 ? 1 : 0) + (classes >= 3 ? 2 : classes >= 2 ? 1 : 0);
        return Math.min(4, s);
    }
}
