package com.cleanguard.app;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Offline heuristic check of a link. It cannot know if a site is truly malicious, only if it looks like phishing. */
final class LinkCheck {
    private LinkCheck() {}

    static final Set<String> SHORT = new HashSet<>(Arrays.asList("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "rb.gy", "shorturl.at", "ow.ly", "tiny.cc"));
    static final Set<String> TLD = new HashSet<>(Arrays.asList("zip", "mov", "xyz", "top", "click", "country", "gq", "tk", "ml", "cf", "ga", "work", "support", "loan", "icu", "cam", "rest"));
    static final String[] WORDS = {"login", "verify", "update", "secure", "account", "bank", "wallet", "free", "bonus", "prize", "gift", "otp", "kyc", "reward", "claim"};
    static final String[] BRANDS = {"paypal", "google", "facebook", "instagram", "whatsapp", "amazon", "flipkart", "paytm", "phonepe", "sbi", "hdfc", "icici", "netflix", "apple", "microsoft"};

    /** Returns reasons (empty = nothing suspicious found) and sets level in out[0]. */
    static List<String> check(String raw, int[] out) {
        List<String> why = new ArrayList<>();
        int score = 0;
        String u = raw.trim();
        if (!u.contains("://")) u = "http://" + u;
        String host = "";
        try { host = new URI(u).getHost(); } catch (Exception e) { why.add("Not a valid link"); score += 2; }
        if (host == null) host = "";
        host = host.toLowerCase(java.util.Locale.ROOT);
        if (u.startsWith("http://")) { why.add("Not encrypted (http, not https)"); score += 1; }
        if (host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) { why.add("Uses a raw IP address instead of a name"); score += 3; }
        if (host.startsWith("xn--") || host.contains(".xn--")) { why.add("Look-alike (punycode) characters in the name"); score += 3; }
        if (u.contains("@") && u.indexOf('@') < u.indexOf('/', Math.min(8, u.length()))) { why.add("Contains @ which can hide the real site"); score += 2; }
        if (SHORT.contains(host)) { why.add("URL shortener, real destination is hidden"); score += 2; }
        String tld = host.contains(".") ? host.substring(host.lastIndexOf('.') + 1) : "";
        if (TLD.contains(tld)) { why.add("Uncommon ending ." + tld + " often used by scam sites"); score += 2; }
        int dots = host.split("\\.").length - 1;
        if (dots >= 4) { why.add("Many sub-domains"); score += 1; }
        String lower = u.toLowerCase(java.util.Locale.ROOT);
        for (String w : WORDS) if (lower.contains(w)) { why.add("Contains the word \"" + w + "\""); score += 1; break; }
        for (String b : BRANDS) {
            if (host.contains(b) && !(host.equals(b + ".com") || host.endsWith("." + b + ".com") || host.endsWith("." + b + ".in") || host.equals(b + ".in"))) {
                why.add("Mentions \"" + b + "\" but is not the official site"); score += 3; break;
            }
        }
        if (!host.contains("xn--") && host.contains("-") && host.split("-").length > 3) { why.add("Many hyphens in the name"); score += 1; }
        if (u.length() > 120) { why.add("Very long link"); score += 1; }
        out[0] = score >= 5 ? Finding.HIGH : score >= 3 ? Finding.MED : score >= 1 ? Finding.LOW : Finding.OK;
        return why;
    }
}
