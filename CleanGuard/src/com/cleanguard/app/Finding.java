package com.cleanguard.app;

/** One result row: a risky app, a risky APK file, a junk file, a duplicate... */
public final class Finding {
    public static final int OK = 0, LOW = 1, MED = 2, HIGH = 3;
    public String title = "", detail = "", pkg, path;
    public long size;
    public int level;
    public boolean checked;

    public Finding(String title, String detail, int level) {
        this.title = title;
        this.detail = detail;
        this.level = level;
    }
}
