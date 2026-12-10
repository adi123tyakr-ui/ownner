package com.shieldlock.app.core;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Private vault: photos, videos, files, documents, notes and passwords.
 * Files are encrypted with a random per-file AES-256-GCM key, wrapped by a dedicated Android
 * Keystore key; notes and passwords live in an encrypted store. The decoy space is a completely
 * separate, independent vault shown when the decoy PIN is used.
 */
public final class Vault {
    private Vault() {}

    public static final String MAIN = "main", DECOY = "decoy";
    public static final String PHOTO = "photo", VIDEO = "video", DOC = "doc", FILE = "file";

    private static String space = MAIN;
    private static long lastActivity = 0;

    // ------------------------------------------------------------------ session / auto-lock

    public static void unlock(String s) { space = s; lastActivity = System.currentTimeMillis(); }
    public static void touch() { if (lastActivity > 0) lastActivity = System.currentTimeMillis(); }
    public static void lockNow() { lastActivity = 0; }
    public static String space() { return space; }

    public static boolean isUnlocked(Context c) {
        if (lastActivity <= 0) return false;
        long limit = Settings.vaultAutoLock(c);
        if (System.currentTimeMillis() - lastActivity > limit) { lastActivity = 0; return false; }
        return true;
    }

    // ------------------------------------------------------------------ items

    public static final class Item {
        public final String id, name, mime, kind;
        public final long size, added;
        /** True if the user asked to delete the original but the source app did not allow it. */
        public final boolean originalKept;

        Item(JSONObject o) {
            originalKept = o.optBoolean("orig_kept");
            id = o.optString("id");
            name = o.optString("name");
            mime = o.optString("mime", "application/octet-stream");
            kind = o.optString("kind", FILE);
            size = o.optLong("size");
            added = o.optLong("added");
        }
    }

    private static SecureStore index(Context c) { return SecureStore.get(c, "vault_" + space); }

    private static File dir(Context c) { return dir(c, space); }

    private static File dir(Context c, String sp) {
        if (!MAIN.equals(sp) && !DECOY.equals(sp)) throw new IllegalArgumentException("bad space");
        File d = new File(c.getFilesDir(), "vault/" + sp);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    public static File fileFor(Context c, String id) { return fileFor(c, space, id); }

    /** File for an item in an explicit space; does not change the vault session. */
    public static File fileFor(Context c, String sp, String id) {
        if (!id.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException("bad id");
        return new File(dir(c, sp), id + ".enc");
    }

    public static List<Item> items(Context c, String kind) {
        JSONArray a = index(c).getArray("items");
        List<Item> out = new ArrayList<>();
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Item it = new Item(o);
            if (kind == null || kind.equals(it.kind)) out.add(it);
        }
        return out;
    }

    public static Item find(Context c, String id) {
        for (Item i : items(c, null)) if (i.id.equals(id)) return i;
        return null;
    }

    public static long totalBytes(Context c) {
        long t = 0;
        for (Item i : items(c, null)) t += i.size;
        return t;
    }

    public static String kindFor(String mime, String name) {
        String m = mime == null ? "" : mime;
        String n = name == null ? "" : name.toLowerCase();
        if (m.startsWith("image/")) return PHOTO;
        if (m.startsWith("video/")) return VIDEO;
        if (m.equals("application/pdf") || m.startsWith("text/") || m.contains("document") || m.contains("msword")
                || m.contains("sheet") || m.contains("presentation") || n.endsWith(".pdf") || n.endsWith(".docx")
                || n.endsWith(".txt")) return DOC;
        return FILE;
    }

    /** Encrypts the document at {@code uri} into the vault. Returns the stored item. */
    public static Item importUri(Context c, Uri uri, boolean deleteOriginal) throws Exception {
        ContentResolver cr = c.getContentResolver();
        String name = "file", mime = cr.getType(uri);
        try (Cursor cur = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) name = cur.getString(0);
        }
        String id = UUID.randomUUID().toString();
        File out = fileFor(c, id);
        long size;
        try (InputStream in = new BufferedInputStream(cr.openInputStream(uri));
             OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
            size = CryptoCore.encryptStream(in, os, Keystore.wrapper(Keystore.VAULT_KEY));
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            throw e;
        }
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("mime", mime == null ? "application/octet-stream" : mime);
        o.put("kind", kindFor(mime, name));
        o.put("size", size);
        o.put("added", System.currentTimeMillis());
        JSONArray a = index(c).getArray("items");
        a.put(o);
        index(c).put("items", a);
        if (deleteOriginal) {
            try {
                DocumentsContract.deleteDocument(cr, uri);
            } catch (Exception ignored) {
                // provider does not allow deletion; the UI tells the user to delete it manually
                o.put("orig_kept", true);
            }
        }
        touch();
        return new Item(o);
    }

    public static InputStream open(Context c, String id) throws Exception { return open(c, space, id); }

    public static InputStream open(Context c, String sp, String id) throws Exception {
        return CryptoCore.decryptStream(new BufferedInputStream(new FileInputStream(fileFor(c, sp, id))),
                Keystore.wrapper(Keystore.VAULT_KEY));
    }

    public static void delete(Context c, String id) {
        JSONArray a = index(c).getArray("items");
        JSONArray b = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) b.put(o);
        }
        index(c).put("items", b);
        //noinspection ResultOfMethodCallIgnored
        fileFor(c, id).delete();
    }

    /** Writes the decrypted file to a location the user picked (explicit export). */
    public static void export(Context c, String id, Uri dest) throws Exception {
        try (InputStream in = open(c, id); OutputStream os = c.getContentResolver().openOutputStream(dest)) {
            if (os == null) throw new IOException("Cannot write to destination");
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0) os.write(b, 0, r);
        }
    }

    public static Bitmap thumbnail(Context c, String id, int target) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = open(c, id)) { BitmapFactory.decodeStream(in, null, o); }
            int s = 1;
            while (o.outWidth / (s * 2) >= target && o.outHeight / (s * 2) >= target) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            try (InputStream in = open(c, id)) { return BitmapFactory.decodeStream(in, null, o2); }
        } catch (Exception e) {
            return null;
        }
    }

    /** Video playback needs a seekable file: decrypt to private cache, delete when done. */
    public static File decryptToTemp(Context c, String id) throws Exception {
        File d = new File(c.getCacheDir(), "vtmp");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        File f = new File(d, UUID.randomUUID() + ".tmp");
        try (InputStream in = open(c, id); OutputStream os = new FileOutputStream(f)) {
            byte[] b = new byte[65536];
            int r;
            while ((r = in.read(b)) > 0) os.write(b, 0, r);
        }
        return f;
    }

    public static void cleanupTemp(Context c) {
        File d = new File(c.getCacheDir(), "vtmp");
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    // ------------------------------------------------------------------ notes & passwords

    private static SecureStore secrets(Context c) { return SecureStore.get(c, "secrets_" + space); }

    public static JSONArray list(Context c, String kind) { return secrets(c).getArray(kind); }

    /** Insert or update (matching "id") a note / password record. */
    public static void save(Context c, String kind, JSONObject rec) throws Exception {
        if (!rec.has("id")) rec.put("id", UUID.randomUUID().toString());
        rec.put("updated", System.currentTimeMillis());
        JSONArray a = list(c, kind), b = new JSONArray();
        boolean replaced = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.optString("id").equals(rec.optString("id"))) { b.put(rec); replaced = true; } else b.put(o);
        }
        if (!replaced) b.put(rec);
        secrets(c).put(kind, b);
        touch();
    }

    public static void remove(Context c, String kind, String id) {
        JSONArray a = list(c, kind), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) b.put(o);
        }
        secrets(c).put(kind, b);
    }

    public static int count(Context c, String kind) { return list(c, kind).length(); }
}
