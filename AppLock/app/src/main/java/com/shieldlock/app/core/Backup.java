package com.shieldlock.app.core;

import android.content.Context;
import android.net.Uri;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Encrypted backup file (.slbk): "SLBK1" | salt(16) | iterations | encrypted stream of a ZIP that
 * contains the encrypted-store snapshots (as JSON) and every vault file. The key is derived from a
 * backup password with PBKDF2-HMAC-SHA256 (310k iterations) and is never stored.
 */
public final class Backup {
    private Backup() {}

    private static final byte[] MAGIC = {'S', 'L', 'B', 'K', '1'};
    private static final String[] STORES = {"main", "events", "vault_main", "secrets_main", "vault_decoy", "secrets_decoy"};
    private static final String[] VOLATILE = {"fail_count", "lock_until", "lock_set_at", "tofu_cert", "emergency_active",
            "emergency_at", "theft_mode"};

    public static final class Summary { public int stores, files; public long bytes; }

    public static Summary export(final Context c, Uri dest, char[] password) throws Exception {
        final Summary sum = new Summary();
        byte[] salt = CryptoCore.random(16);
        CryptoCore.KeyWrapper w = CryptoCore.aesWrapper(CryptoCore.passwordKey(password, salt, CryptoCore.BACKUP_ITERATIONS));
        CryptoCore.wipe(password);
        final PipedInputStream pin = new PipedInputStream(256 * 1024);
        final PipedOutputStream pout = new PipedOutputStream(pin);
        final Exception[] err = new Exception[1];
        Thread zipper = new Thread(new Runnable() {
            @Override public void run() {
                try (ZipOutputStream zo = new ZipOutputStream(pout)) {
                    for (String name : STORES) {
                        JSONObject snap = SecureStore.get(c, name).snapshot();
                        if (name.equals("main")) for (String v : VOLATILE) snap.remove(v);
                        zo.putNextEntry(new ZipEntry("stores/" + name + ".json"));
                        zo.write(snap.toString().getBytes(StandardCharsets.UTF_8));
                        zo.closeEntry();
                        sum.stores++;
                    }
                    for (String space : new String[]{Vault.MAIN, Vault.DECOY}) {
                        File dir = new File(c.getFilesDir(), "vault/" + space);
                        File[] files = dir.listFiles();
                        if (files == null) continue;
                        for (File f : files) {
                            if (!f.getName().endsWith(".enc")) continue;
                            String id = f.getName().substring(0, f.getName().length() - 4);
                            zo.putNextEntry(new ZipEntry("vault/" + space + "/" + id));
                            try (InputStream in = Vault.open(c, space, id)) {
                                byte[] b = new byte[65536];
                                int r;
                                while ((r = in.read(b)) > 0) { zo.write(b, 0, r); sum.bytes += r; }
                            }
                            zo.closeEntry();
                            sum.files++;
                        }
                    }
                } catch (Exception e) {
                    err[0] = e;
                }
            }
        }, "backup-zip");
        zipper.start();
        try (OutputStream os = c.getContentResolver().openOutputStream(dest)) {
            if (os == null) throw new IOException("Cannot open destination");
            DataOutputStream d = new DataOutputStream(new BufferedOutputStream(os));
            d.write(MAGIC);
            d.write(salt);
            d.writeInt(CryptoCore.BACKUP_ITERATIONS);
            CryptoCore.encryptStream(pin, d, w);
            d.flush();
        } finally {
            zipper.join();
        }
        if (err[0] != null) throw err[0];
        Settings.set(c, "last_backup", System.currentTimeMillis());
        EventLog.add(c, EventLog.BACKUP, "Encrypted backup created (" + sum.files + " vault files)");
        return sum;
    }

    /** Restores a backup. Existing data is replaced. Throws if the password is wrong or file is altered. */
    public static Summary restore(Context c, Uri src, char[] password) throws Exception {
        Summary sum = new Summary();
        try (InputStream raw = c.getContentResolver().openInputStream(src)) {
            if (raw == null) throw new IOException("Cannot open backup");
            DataInputStream d = new DataInputStream(new BufferedInputStream(raw));
            byte[] m = new byte[5];
            d.readFully(m);
            if (!java.util.Arrays.equals(m, MAGIC)) throw new IOException("Not a ShieldLock backup file");
            byte[] salt = new byte[16];
            d.readFully(salt);
            int it = d.readInt();
            if (it < 100_000 || it > 10_000_000) throw new IOException("Corrupt backup header");
            CryptoCore.KeyWrapper w = CryptoCore.aesWrapper(CryptoCore.passwordKey(password, salt, it));
            CryptoCore.wipe(password);
            InputStream plain;
            try {
                plain = CryptoCore.decryptStream(d, w);
            } catch (java.security.GeneralSecurityException e) {
                throw new SecurityException("Wrong backup password");
            }
            try (ZipInputStream zi = new ZipInputStream(plain)) {
                ZipEntry e;
                while ((e = zi.getNextEntry()) != null) {
                    String n = e.getName();
                    // Strict allow-list of entry names prevents path traversal ("zip slip").
                    if (n.matches("stores/(main|events|vault_main|secrets_main|vault_decoy|secrets_decoy)\\.json")) {
                        String store = n.substring(7, n.length() - 5);
                        JSONObject o = new JSONObject(new String(CryptoCore.readAll(zi), StandardCharsets.UTF_8));
                        if (store.equals("main")) {
                            for (String v : VOLATILE) o.remove(v);
                            o.put("last_backup", System.currentTimeMillis());
                        }
                        SecureStore.get(c, store).replaceAll(o);
                        sum.stores++;
                    } else if (n.matches("vault/(main|decoy)/[a-f0-9-]{36}")) {
                        String space = n.substring(6, n.lastIndexOf('/'));
                        String id = n.substring(n.lastIndexOf('/') + 1);
                        File out = Vault.fileFor(c, space, id);
                        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
                            sum.bytes += CryptoCore.encryptStream(new NonClosing(zi), os, Keystore.wrapper(Keystore.VAULT_KEY));
                        }
                        sum.files++;
                    }
                }
            } catch (IOException e) {
                if (e.getCause() instanceof java.security.GeneralSecurityException) throw new SecurityException("Wrong backup password or damaged file");
                throw e;
            } finally {
                Vault.lockNow();
            }
        }
        EventLog.add(c, EventLog.RESTORE, "Backup restored (" + sum.files + " vault files)");
        return sum;
    }

    private static final class NonClosing extends java.io.FilterInputStream {
        NonClosing(InputStream in) { super(in); }
        @Override public void close() { }
    }
}
