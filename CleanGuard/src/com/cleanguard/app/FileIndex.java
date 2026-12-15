package com.cleanguard.app;

import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One pass over shared storage that collects everything the cleaner screens need. */
final class FileIndex {
    final List<File> apks = new ArrayList<>(), junk = new ArrayList<>(), emptyFiles = new ArrayList<>(),
            emptyDirs = new ArrayList<>(), big = new ArrayList<>(), tiny = new ArrayList<>(), oldDl = new ArrayList<>();
    final Map<Long, List<File>> bySize = new HashMap<>();
    long files, junkBytes, totalBytes;
    final long[] catBytes = new long[6];
    final int[] catCount = new int[6];
    static final String[] CATS = {"Images", "Videos", "Audio", "Documents", "Apps (APK)", "Other"};

    static int cat(String name) {
        String e = Util.ext(name);
        if (e.matches("\\.(jpe?g|png|gif|webp|heic|bmp)")) return 0;
        if (e.matches("\\.(mp4|mkv|3gp|avi|mov|webm)")) return 1;
        if (e.matches("\\.(mp3|m4a|wav|aac|ogg|flac|opus)")) return 2;
        if (e.matches("\\.(pdf|docx?|xlsx?|pptx?|txt|csv)")) return 3;
        if (e.equals(".apk")) return 4;
        return 5;
    }
    volatile boolean cancelled;
    private static final long BIG = 50L * 1024 * 1024, DUP_MIN = 50L * 1024;
    private static final int MAX_FILES = 400_000;
    private static final long OLD_MS = 90L * 86400000L;
    private final long now = System.currentTimeMillis();

    static boolean isJunkName(String path, String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT), p = path.toLowerCase(java.util.Locale.ROOT);
        String e = Util.ext(n);
        if (e.equals(".tmp") || e.equals(".temp") || e.equals(".log") || e.equals(".bak") || e.equals(".old")
                || e.equals(".chk") || e.equals(".dmp") || e.equals(".part") || e.equals(".crdownload")) return true;
        if (n.startsWith("thumbdata")) return true;
        return p.contains("/.thumbnails/") || p.contains("/.cache/") || p.contains("/lost.dir/");
    }

    static FileIndex build() {
        FileIndex ix = new FileIndex();
        File root = Environment.getExternalStorageDirectory();
        ix.walk(root, 0);
        return ix;
    }

    private boolean walk(File dir, int depth) {
        if (cancelled || files > MAX_FILES || depth > 25) return true;
        File[] list = dir.listFiles();
        if (list == null) return true;
        if (list.length == 0 && depth > 0) { emptyDirs.add(dir); return false; }
        int kept = 0;
        for (File f : list) {
            if (cancelled) return true;
            if (f.isDirectory()) {
                String name = f.getName();
                if (depth == 0 && name.equals("Android")) { kept++; continue; } // app-private dirs: not ours
                if (!walk(f, depth + 1)) kept++;
            } else {
                kept++;
                files++;
                long len = f.length();
                totalBytes += len;
                String name = f.getName();
                if (len == 0) { emptyFiles.add(f); continue; }
                int ci = cat(name);
                catBytes[ci] += len;
                catCount[ci]++;
                if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) apks.add(f);
                if (isJunkName(f.getAbsolutePath(), name)) { junk.add(f); junkBytes += len; }
                if (len >= BIG) big.add(f);
                if (now - f.lastModified() > OLD_MS) {
                    String lp = f.getAbsolutePath();
                    if (lp.contains("/Download/") || lp.contains("/Downloads/")) oldDl.add(f);
                }
                if (len >= 60 && len <= 128) tiny.add(f);
                if (len >= DUP_MIN) {
                    List<File> l = bySize.get(len);
                    if (l == null) { l = new ArrayList<>(2); bySize.put(len, l); }
                    l.add(f);
                }
            }
        }
        return kept == 0 && depth > 0;
    }

    /** Groups of identical files (by SHA-256). Each inner list has the original first. */
    List<List<File>> duplicates() {
        List<List<File>> out = new ArrayList<>();
        for (Map.Entry<Long, List<File>> e : bySize.entrySet()) {
            if (cancelled) break;
            if (e.getValue().size() < 2) continue;
            Map<String, List<File>> h = new HashMap<>();
            for (File f : e.getValue()) {
                String s = Util.sha256(f);
                if (s.isEmpty()) continue;
                List<File> l = h.get(s);
                if (l == null) { l = new ArrayList<>(); h.put(s, l); }
                l.add(f);
            }
            for (List<File> g : h.values()) if (g.size() > 1) {
                Collections.sort(g, new java.util.Comparator<File>() {
                    public int compare(File a, File b) { return Long.compare(a.lastModified(), b.lastModified()); }
                });
                out.add(g);
            }
        }
        return out;
    }

    static long delete(List<File> files) {
        long freed = 0;
        String root;
        try { root = Environment.getExternalStorageDirectory().getCanonicalPath() + "/"; } catch (Exception e) { return 0; }
        for (File f : files) {
            try {
                // Safety: only ever delete real files inside shared storage (blocks symlink / path tricks).
                if (!f.getCanonicalPath().startsWith(root) || !f.isFile()) continue;
            } catch (Exception e) { continue; }
            long l = f.length();
            if (f.delete()) freed += l;
        }
        return freed;
    }
}
