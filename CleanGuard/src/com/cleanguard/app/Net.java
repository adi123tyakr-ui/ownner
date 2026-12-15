package com.cleanguard.app;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Tiny HTTP helper. Only https URLs are used; downloads are size-capped. */
final class Net {
    private Net() {}

    static byte[] get(String url, String headerName, String headerValue, int maxBytes) throws Exception {
        if (!url.startsWith("https://")) throw new IllegalArgumentException("only https:// links are allowed");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "CleanGuard/1.1");
        if (headerName != null) c.setRequestProperty(headerName, headerValue);
        try {
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) {
                    out.write(b, 0, n);
                    if (out.size() > maxBytes) throw new Exception("response too large");
                }
                return out.toByteArray();
            }
        } finally { c.disconnect(); }
    }

    static String text(String url, int maxBytes) throws Exception {
        byte[] b = get(url, null, null, maxBytes);
        return b == null ? null : new String(b, "UTF-8");
    }

    /** VirusTotal v3 hash lookup with the user's own API key. Returns a one-line verdict. */
    static String virusTotal(String sha256, String apiKey) throws Exception {
        byte[] b = get("https://www.virustotal.com/api/v3/files/" + sha256, "x-apikey", apiKey, 1 << 20);
        if (b == null) return "Unknown to VirusTotal (never uploaded). That is not proof it is safe.";
        return parseVt(new String(b, "UTF-8"));
    }

    static String parseVt(String json) throws Exception {
        JSONObject st = new JSONObject(json).getJSONObject("data").getJSONObject("attributes").getJSONObject("last_analysis_stats");
        int mal = st.optInt("malicious"), sus = st.optInt("suspicious"), ok = st.optInt("harmless") + st.optInt("undetected");
        return "VirusTotal: " + mal + " malicious, " + sus + " suspicious, " + ok + " clean engines";
    }
}
