package com.cleanguard.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Threat definitions: SHA-256 hash lists downloaded from GitHub and other public sources, cached on
 * the phone and refreshed automatically, so the app itself never needs to be reinstalled for new data.
 */
final class Defs {
    private Defs() {}

    static final String[][] BUILT_IN = {
            {"CleanGuard list (GitHub)", "https://raw.githubusercontent.com/adi123tyakr-ui/ownner/claude/gifted-curie-m70ffe/CleanGuard/feeds/hashes.txt"},
            {"abuse.ch MalwareBazaar (recent SHA-256)", "https://bazaar.abuse.ch/export/txt/sha256/recent/"},
    };
    static final String LATEST_JSON = "https://raw.githubusercontent.com/adi123tyakr-ui/ownner/claude/gifted-curie-m70ffe/CleanGuard/latest.json";
    static final long STALE_MS = 24L * 3600 * 1000;
    private static final Pattern HASH = Pattern.compile("(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])");

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("cg", Context.MODE_PRIVATE); }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "feeds");
        d.mkdirs();
        return d;
    }

    /** Built-in sources plus the user's custom https URLs (one per line in prefs "custom_feeds"). */
    static List<String[]> sources(Context c) {
        List<String[]> l = new ArrayList<>();
        for (String[] s : BUILT_IN) l.add(s);
        String custom = prefs(c).getString("custom_feeds", "");
        for (String line : custom.split("\\n")) {
            line = line.trim();
            if (line.startsWith("https://") && publicHost(line)) l.add(new String[]{"Custom: " + line, line});
        }
        return l;
    }

    /** Blocks custom feeds that point at this phone or the local network. */
    static boolean publicHost(String url) {
        try {
            String h = new java.net.URI(url).getHost();
            if (h == null) return false;
            h = h.toLowerCase(java.util.Locale.ROOT);
            if (h.equals("localhost") || h.endsWith(".local") || h.endsWith(".internal")) return false;
            return !h.matches("(127|10|0)\\..*|192\\.168\\..*|169\\.254\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|\\[.*");
        } catch (Exception e) { return false; }
    }

    static Set<String> parse(String text) {
        Set<String> s = new HashSet<>();
        Matcher m = HASH.matcher(text);
        while (m.find()) s.add(m.group().toLowerCase(java.util.Locale.ROOT));
        return s;
    }

    static String key(String url) { return Util.sha256(url.getBytes()).substring(0, 16); }

    /** Downloads every source. Returns a human-readable report. Safe to call on a worker thread. */
    static String update(Context c) {
        StringBuilder sb = new StringBuilder();
        int ok = 0;
        for (String[] src : sources(c)) {
            try {
                String t = Net.text(src[1], 30 << 20);
                if (t == null) throw new Exception("not found (404)");
                Set<String> h = parse(t);
                if (h.isEmpty() && t.length() > 0 && t.charAt(0) == 'P') throw new Exception("zip file, not supported");
                try (FileOutputStream o = new FileOutputStream(new File(dir(c), key(src[1]) + ".txt"))) {
                    StringBuilder out = new StringBuilder();
                    for (String x : h) out.append(x).append('\n');
                    o.write(out.toString().getBytes("UTF-8"));
                }
                sb.append("✓ ").append(src[0]).append(": ").append(h.size()).append(" hashes\n");
                ok++;
            } catch (Exception e) {
                sb.append("✗ ").append(src[0]).append(": ").append(e.getMessage()).append('\n');
            }
        }
        if (ok > 0) prefs(c).edit().putLong("defs_time", System.currentTimeMillis()).apply();
        return sb.toString();
    }

    /** All cached hashes from every source. */
    static Set<String> load(Context c) {
        Set<String> s = new HashSet<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return s;
        for (File f : fs) {
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                int n = in.read(b);
                if (n > 0) s.addAll(parse(new String(b, 0, n, "UTF-8")));
            } catch (Exception ignored) { }
        }
        return s;
    }

    static long lastUpdate(Context c) { return prefs(c).getLong("defs_time", 0); }

    static boolean stale(Context c) { return System.currentTimeMillis() - lastUpdate(c) > STALE_MS; }
}
