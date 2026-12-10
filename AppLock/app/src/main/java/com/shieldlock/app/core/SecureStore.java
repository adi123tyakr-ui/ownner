package com.shieldlock.app.core;

import android.content.Context;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Encrypted key/value store. The whole document is a JSON object encrypted with AES-256-GCM
 * under a non-exportable Android Keystore key and written atomically to app-private storage.
 * Nothing here is ever written in plaintext and the file is excluded from cloud/device backups.
 */
public final class SecureStore {
    private static final Map<String, SecureStore> CACHE = new HashMap<>();

    private final AtomicFile file;
    private final byte[] aad;
    private JSONObject data;
    /** Non-null if a previous encrypted file could not be decrypted (e.g. keystore was reset). */
    public String recoveredFrom;

    public static synchronized SecureStore get(Context ctx, String name) {
        SecureStore s = CACHE.get(name);
        if (s == null) {
            s = new SecureStore(ctx.getApplicationContext(), name);
            CACHE.put(name, s);
        }
        return s;
    }

    /** Drops cached instances (used after a restore or full reset). */
    public static synchronized void clearCache() { CACHE.clear(); }

    private SecureStore(Context ctx, String name) {
        File dir = new File(ctx.getFilesDir(), "secure");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        file = new AtomicFile(new File(dir, name + ".bin"));
        aad = ("store:" + name).getBytes(StandardCharsets.UTF_8);
        load();
    }

    private void load() {
        if (!file.getBaseFile().exists()) {
            data = new JSONObject();
            return;
        }
        try (FileInputStream in = file.openRead()) {
            byte[] blob = CryptoCore.readAll(in);
            byte[] plain = CryptoCore.decrypt(Keystore.key(Keystore.STORE_KEY), blob, aad);
            data = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            CryptoCore.wipe(plain);
        } catch (Exception e) {
            // Corrupt, tampered or key lost: keep the unreadable file aside and start clean.
            File bad = new File(file.getBaseFile().getPath() + ".unreadable");
            //noinspection ResultOfMethodCallIgnored
            file.getBaseFile().renameTo(bad);
            recoveredFrom = e.getClass().getSimpleName();
            data = new JSONObject();
        }
    }

    private void save() {
        FileOutputStream out = null;
        try {
            byte[] plain = data.toString().getBytes(StandardCharsets.UTF_8);
            byte[] blob = CryptoCore.encrypt(Keystore.key(Keystore.STORE_KEY), plain, aad);
            CryptoCore.wipe(plain);
            out = file.startWrite();
            out.write(blob);
            file.finishWrite(out);
        } catch (Exception e) {
            if (out != null) file.failWrite(out);
            throw new IllegalStateException("Could not save secure data", e);
        }
    }

    public synchronized String getString(String k, String def) { return data.optString(k, def); }
    public synchronized boolean has(String k) { return data.has(k); }
    public synchronized int getInt(String k, int def) { return data.optInt(k, def); }
    public synchronized long getLong(String k, long def) { return data.optLong(k, def); }
    public synchronized boolean getBool(String k, boolean def) { return data.optBoolean(k, def); }

    public synchronized void put(String k, Object v) {
        try {
            if (v == null) data.remove(k); else data.put(k, v);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        save();
    }

    public synchronized void remove(String k) { data.remove(k); save(); }

    public synchronized JSONArray getArray(String k) {
        JSONArray a = data.optJSONArray(k);
        try {
            return a == null ? new JSONArray() : new JSONArray(a.toString()); // defensive copy
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    public synchronized JSONObject getObject(String k) {
        JSONObject o = data.optJSONObject(k);
        try {
            return o == null ? new JSONObject() : new JSONObject(o.toString());
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public synchronized Set<String> getSet(String k) {
        Set<String> s = new LinkedHashSet<>();
        JSONArray a = data.optJSONArray(k);
        if (a != null) for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
        return s;
    }

    public synchronized void putSet(String k, Set<String> v) {
        JSONArray a = new JSONArray();
        for (String s : v) a.put(s);
        put(k, a);
    }

    /** Full snapshot, used for encrypted backups. */
    public synchronized JSONObject snapshot() {
        try {
            return new JSONObject(data.toString());
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public synchronized void replaceAll(JSONObject o) {
        data = o;
        save();
    }

    public synchronized void wipe() {
        data = new JSONObject();
        file.delete();
    }
}
