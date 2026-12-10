package com.shieldlock.app.service;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import com.shieldlock.app.core.CryptoCore;
import com.shieldlock.app.core.Vault;

import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Secure file sharing: streams a decrypted vault item through a pipe to the app the user chose,
 * so no plaintext copy is written to storage. Each share uses a random, single-use token that
 * expires after 5 minutes. The provider is not exported; access is granted per-URI only.
 */
public class VaultShareProvider extends ContentProvider {
    public static final String AUTHORITY = "com.shieldlock.app.share";
    private static final long TTL = 5 * 60_000L;

    private static final class Grant {
        final String id, name, mime, space; final long size, expires;
        Grant(Vault.Item i, String space) {
            id = i.id; name = i.name; mime = i.mime; size = i.size; this.space = space;
            expires = System.currentTimeMillis() + TTL;
        }
    }

    private static final Map<String, Grant> GRANTS = new HashMap<>();

    public static synchronized Uri share(Vault.Item item) {
        String token = UUID.randomUUID().toString();
        GRANTS.put(token, new Grant(item, Vault.space()));
        return Uri.parse("content://" + AUTHORITY + "/" + token + "/" + Uri.encode(item.name));
    }

    private static synchronized Grant grant(Uri uri, boolean consume) {
        if (uri.getPathSegments().isEmpty()) return null;
        String token = uri.getPathSegments().get(0);
        Grant g = GRANTS.get(token);
        if (g == null) return null;
        if (System.currentTimeMillis() > g.expires) { GRANTS.remove(token); return null; }
        if (consume) GRANTS.remove(token);
        return g;
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        Grant g = grant(uri, false);
        return g == null ? null : g.mime;
    }

    @Override public Cursor query(Uri uri, String[] projection, String sel, String[] args, String sort) {
        Grant g = grant(uri, false);
        if (g == null) return null;
        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = g.name;
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = g.size;
        }
        c.addRow(row);
        return c;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new SecurityException("read-only");
        final Grant g = grant(uri, true);
        if (g == null) throw new FileNotFoundException("Share link expired");
        final Context ctx = getContext();
        try {
            final ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            new Thread(new Runnable() {
                @Override public void run() {
                    try (InputStream in = Vault.open(ctx, g.space, g.id);
                         OutputStream os = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                        byte[] b = new byte[65536];
                        int r;
                        while ((r = in.read(b)) > 0) os.write(b, 0, r);
                        CryptoCore.wipe(b);
                    } catch (Exception ignored) {
                    }
                }
            }, "vault-share").start();
            return pipe[0];
        } catch (java.io.IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
