package com.airdrive.app;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Small, dependency-free HTTP file server. Pure java.io so it also runs in plain JVM tests.
 * Security model: password login -> random session cookie (HttpOnly, SameSite=Strict), CSRF header on every
 * change, Host header must be an IP (DNS-rebinding guard), only private/loopback clients, brute-force lockout,
 * canonical-path jail, writes off by default, deletes go to a trash folder, strict response headers + CSP nonce.
 */
public class FileServer {
    public interface Log { void line(String s); }

    public static final String TRASH = ".airdrive-trash";
    static final int MAX_HEADER = 16 * 1024;
    static final long SESSION_MS = 60L * 60 * 1000;
    static final int MAX_FAILS = 5;
    static final long LOCK_MS = 5L * 60 * 1000;
    static final Pattern HOST_IP = Pattern.compile("^(\\d{1,3}(\\.\\d{1,3}){3}|\\[[0-9a-fA-F:.]+\\]|localhost)(:\\d{1,5})?$");

    private final File root;
    private final String rootPath;
    private final String loginHtml, indexHtml;
    private final Log log;
    private final SecureRandom rnd = new SecureRandom();
    private volatile String password;
    private volatile boolean writeEnabled;
    private volatile long maxUpload = 8L * 1024 * 1024 * 1024;
    private volatile boolean lanOnly = true;
    private ServerSocket ss;
    private ExecutorService pool;
    private final Semaphore conns = new Semaphore(40);
    private volatile boolean running;
    private volatile long stopAt;

    private static class Session { String csrf; long exp; String ip; }
    private static class Share { File f; long exp; }
    private static class Fail { int n; long until; }
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Share> shares = new ConcurrentHashMap<>();
    private final Map<String, Fail> fails = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong bytesOut = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong bytesIn = new java.util.concurrent.atomic.AtomicLong();

    public FileServer(File root, String password, String loginHtml, String indexHtml, Log log) throws IOException {
        this.root = root.getCanonicalFile();
        this.rootPath = this.root.getPath();
        this.password = password;
        this.loginHtml = loginHtml;
        this.indexHtml = indexHtml;
        this.log = log;
    }

    public void setPassword(String p) { password = p; sessions.clear(); }
    public void setWrite(boolean w) { writeEnabled = w; }
    public boolean isWrite() { return writeEnabled; }
    public void setLanOnly(boolean b) { lanOnly = b; }
    public void setMaxUpload(long b) { maxUpload = b; }
    public void setAutoStopAt(long t) { stopAt = t; }
    public long bytesOut() { return bytesOut.get(); }
    public long bytesIn() { return bytesIn.get(); }
    public int sessionCount() { return sessions.size(); }
    public boolean isRunning() { return running; }
    public int port() { return ss == null ? -1 : ss.getLocalPort(); }
    public void kickAll() { sessions.clear(); shares.clear(); }

    public void start(int port, boolean bindAll) throws IOException {
        ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(bindAll ? new InetSocketAddress(port) : new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 50);
        pool = Executors.newFixedThreadPool(24);
        running = true;
        Thread t = new Thread(new Runnable() { public void run() { acceptLoop(); } }, "airdrive-accept");
        t.setDaemon(true);
        t.start();
        log("Server started on port " + ss.getLocalPort());
    }

    public void stop() {
        running = false;
        try { if (ss != null) ss.close(); } catch (IOException ignored) { }
        if (pool != null) pool.shutdownNow();
        sessions.clear(); shares.clear();
        log("Server stopped");
    }

    private void log(String s) { if (log != null) log.line(s); }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = ss.accept();
                if (stopAt > 0 && System.currentTimeMillis() > stopAt) { s.close(); stop(); return; }
                if (!conns.tryAcquire()) { s.close(); continue; }
                pool.execute(new Runnable() {
                    public void run() {
                        try { handle(s); } catch (Throwable t) { /* connection dropped */ }
                        finally { try { s.close(); } catch (IOException ignored) { } conns.release(); }
                    }
                });
            } catch (IOException e) { if (!running) return; }
            catch (RuntimeException e) { if (!running) return; }
        }
    }

    // ------------------------------------------------------------------ request model
    private static class Req {
        String method, path, query, ip, host;
        Map<String, String> h = new HashMap<>();
        Map<String, String> q = new HashMap<>();
        InputStream in;
        long contentLength = -1;
        String cookie(String name) {
            String c = h.get("cookie");
            if (c == null) return null;
            for (String part : c.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(name)) return kv[1];
            }
            return null;
        }
    }

    private static boolean privateAddr(InetAddress a) {
        return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()
                || (a.getAddress().length == 16 && (a.getAddress()[0] & 0xfe) == 0xfc);
    }

    private void handle(Socket s) throws IOException {
        s.setSoTimeout(20000);
        s.setTcpNoDelay(true);
        InetAddress ia = s.getInetAddress();
        String ip = ia.getHostAddress();
        OutputStream out = new BufferedOutputStream(s.getOutputStream(), 32768);
        try {
            if (lanOnly && !privateAddr(ia)) { log("BLOCKED non-local client " + ip); text(out, 403, "Local network only"); return; }
            InputStream in = new BufferedInputStream(s.getInputStream(), 32768);
            Req r = parse(in, ip);
            if (r == null) { text(out, 400, "Bad request"); return; }
            r.in = in;
            route(r, out);
        } finally {
            out.flush();
            try { s.shutdownOutput(); } catch (IOException ignored) { }
        }
    }

    private Req parse(InputStream in, String ip) throws IOException {
        ByteArrayOutputStream hb = new ByteArrayOutputStream();
        int state = 0, b;
        while (state < 4 && (b = in.read()) != -1) {
            hb.write(b);
            if (hb.size() > MAX_HEADER) return null;
            if ((b == '\r' && (state == 0 || state == 2)) || (b == '\n' && (state == 1 || state == 3))) state++;
            else state = (b == '\r') ? 1 : 0;
        }
        if (state < 4) return null;
        String[] lines = new String(hb.toByteArray(), "ISO-8859-1").split("\r\n");
        String[] rl = lines[0].split(" ");
        if (rl.length != 3 || !rl[2].startsWith("HTTP/1.")) return null;
        Req r = new Req();
        r.ip = ip;
        r.method = rl[0];
        String target = rl[1];
        int qi = target.indexOf('?');
        r.path = qi < 0 ? target : target.substring(0, qi);
        r.query = qi < 0 ? "" : target.substring(qi + 1);
        for (int i = 1; i < lines.length; i++) {
            int c = lines[i].indexOf(':');
            if (c > 0) r.h.put(lines[i].substring(0, c).trim().toLowerCase(Locale.US), lines[i].substring(c + 1).trim());
        }
        for (String kv : r.query.split("&")) {
            if (kv.isEmpty()) continue;
            int e = kv.indexOf('=');
            try {
                String k = URLDecoder.decode(e < 0 ? kv : kv.substring(0, e), "UTF-8");
                String v = e < 0 ? "" : URLDecoder.decode(kv.substring(e + 1), "UTF-8");
                r.q.put(k, v);
            } catch (IllegalArgumentException bad) { return null; }
        }
        String cl = r.h.get("content-length");
        if (cl != null) { try { r.contentLength = Long.parseLong(cl); } catch (NumberFormatException e) { return null; } }
        if (r.h.containsKey("transfer-encoding")) return null;
        r.host = r.h.get("host");
        return r;
    }

    // ------------------------------------------------------------------ responses
    private static String reason(int c) {
        switch (c) {
            case 200: return "OK"; case 206: return "Partial Content"; case 302: return "Found"; case 400: return "Bad Request";
            case 401: return "Unauthorized"; case 403: return "Forbidden"; case 404: return "Not Found"; case 405: return "Method Not Allowed";
            case 409: return "Conflict"; case 413: return "Payload Too Large"; case 416: return "Range Not Satisfiable"; case 429: return "Too Many Requests";
            default: return "Error";
        }
    }

    private void head(OutputStream out, int code, String type, long len, Map<String, String> extra) throws IOException {
        StringBuilder sb = new StringBuilder("HTTP/1.1 ").append(code).append(' ').append(reason(code)).append("\r\n");
        sb.append("Content-Type: ").append(type).append("\r\n");
        if (len >= 0) sb.append("Content-Length: ").append(len).append("\r\n");
        sb.append("Connection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\n");
        sb.append("Cross-Origin-Resource-Policy: same-origin\r\nPermissions-Policy: camera=(), microphone=(), geolocation=()\r\n");
        if (extra != null) for (Map.Entry<String, String> e : extra.entrySet()) sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        sb.append("\r\n");
        out.write(sb.toString().getBytes("ISO-8859-1"));
    }

    private void send(OutputStream out, int code, String type, byte[] body, Map<String, String> extra) throws IOException {
        head(out, code, type, body.length, extra);
        out.write(body);
        bytesOut.addAndGet(body.length);
    }

    private void text(OutputStream out, int code, String msg) throws IOException { send(out, code, "text/plain; charset=utf-8", msg.getBytes("UTF-8"), null); }

    private String newToken() {
        byte[] b = new byte[24];
        rnd.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static boolean safeEq(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(), b.getBytes());
    }

    // ------------------------------------------------------------------ routing
    private void route(Req r, OutputStream out) throws IOException {
        if (r.host == null || !HOST_IP.matcher(r.host).matches()) { text(out, 400, "Open this server by its IP address"); return; }
        if (!r.method.equals("GET") && !r.method.equals("POST")) { text(out, 405, "Method not allowed"); return; }
        if (r.method.equals("POST")) {
            String origin = r.h.get("origin");
            if (origin != null && !origin.equals("http://" + r.host)) { text(out, 403, "Bad origin"); return; }
        }
        pruneSessions();

        if (r.path.startsWith("/s/") && r.method.equals("GET")) { serveShare(r, out); return; }
        if (r.path.equals("/login") && r.method.equals("POST")) { login(r, out); return; }

        Session se = session(r);
        if (se == null) {
            if (r.path.equals("/") && r.method.equals("GET")) { page(out, loginHtml, "", 401); return; }
            text(out, 401, "Login required");
            return;
        }
        if (r.method.equals("POST") && !safeEq(se.csrf, r.h.get("x-csrf"))) { text(out, 403, "CSRF check failed"); return; }

        switch (r.path) {
            case "/": page(out, indexHtml, se.csrf, 200); return;
            case "/logout": sessions.remove(r.cookie("sid")); Map<String, String> x = new HashMap<>(); x.put("Set-Cookie", "sid=; Max-Age=0; Path=/; HttpOnly; SameSite=Strict"); send(out, 200, "text/plain", "bye".getBytes(), x); return;
            case "/api/list": apiList(r, out); return;
            case "/api/search": apiSearch(r, out); return;
            case "/file": serveFile(r, out, true); return;
            case "/zip": serveZip(r, out); return;
            case "/api/upload": apiUpload(r, out); return;
            case "/api/mkdir": apiMkdir(r, out); return;
            case "/api/rename": apiRename(r, out); return;
            case "/api/delete": apiDelete(r, out); return;
            case "/api/share": apiShare(r, out); return;
            default: text(out, 404, "Not found");
        }
    }

    private void page(OutputStream out, String html, String csrf, int code) throws IOException {
        String nonce = newToken();
        String body = html.replace("{{NONCE}}", nonce).replace("{{CSRF}}", csrf);
        Map<String, String> x = new HashMap<>();
        x.put("Content-Security-Policy", "default-src 'none'; script-src 'nonce-" + nonce + "'; style-src 'nonce-" + nonce
                + "'; img-src 'self' data:; media-src 'self'; connect-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
        send(out, code == 401 ? 200 : code, "text/html; charset=utf-8", body.getBytes("UTF-8"), x);
    }

    private void pruneSessions() {
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<String, Session>> i = sessions.entrySet().iterator(); i.hasNext(); ) if (i.next().getValue().exp < now) i.remove();
        for (Iterator<Map.Entry<String, Share>> i = shares.entrySet().iterator(); i.hasNext(); ) if (i.next().getValue().exp < now) i.remove();
    }

    private Session session(Req r) {
        String sid = r.cookie("sid");
        if (sid == null) return null;
        Session s = sessions.get(sid);
        if (s == null || s.exp < System.currentTimeMillis() || !s.ip.equals(r.ip)) return null;
        s.exp = System.currentTimeMillis() + SESSION_MS;
        return s;
    }

    private void login(Req r, OutputStream out) throws IOException {
        Fail f = fails.get(r.ip);
        long now = System.currentTimeMillis();
        if (f != null && f.until > now) { log("LOCKED " + r.ip); text(out, 429, "Too many tries. Wait " + ((f.until - now) / 1000 + 1) + " s"); return; }
        byte[] buf = new byte[256];
        int n = 0;
        if (r.contentLength < 0 || r.contentLength > 256) { text(out, 400, "Bad request"); return; }
        while (n < r.contentLength) { int k = r.in.read(buf, n, (int) r.contentLength - n); if (k < 0) break; n += k; }
        String given = new String(buf, 0, n, "UTF-8");
        if (safeEq(given, password)) {
            fails.remove(r.ip);
            Session s = new Session();
            s.csrf = newToken(); s.exp = now + SESSION_MS; s.ip = r.ip;
            String sid = newToken();
            sessions.put(sid, s);
            Map<String, String> x = new HashMap<>();
            x.put("Set-Cookie", "sid=" + sid + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=3600");
            log("LOGIN ok " + r.ip);
            send(out, 200, "text/plain", "ok".getBytes(), x);
        } else {
            if (f == null) { f = new Fail(); fails.put(r.ip, f); }
            f.n++;
            if (f.n >= MAX_FAILS) { f.until = now + LOCK_MS; f.n = 0; log("LOCKOUT " + r.ip + " (5 wrong passwords)"); }
            else log("LOGIN failed " + r.ip);
            try { Thread.sleep(400); } catch (InterruptedException ignored) { }
            text(out, 401, "Wrong password");
        }
    }

    // ------------------------------------------------------------------ path jail
    /** Resolves a client path inside the root, or returns null when it escapes. */
    File resolve(String rel) {
        if (rel == null) rel = "";
        if (rel.indexOf('\0') >= 0) return null;
        try {
            File f = new File(root, rel).getCanonicalFile();
            String p = f.getPath();
            if (p.equals(rootPath) || p.startsWith(rootPath + File.separator)) return f;
        } catch (IOException ignored) { }
        return null;
    }

    private String relOf(File f) {
        String p = f.getPath();
        return p.length() <= rootPath.length() ? "" : p.substring(rootPath.length() + 1).replace(File.separatorChar, '/');
    }

    private static String badName(String n) {
        if (n == null || n.isEmpty() || n.length() > 200) return "Invalid name";
        if (n.equals(".") || n.equals("..") || n.indexOf('/') >= 0 || n.indexOf('\\') >= 0 || n.indexOf('\0') >= 0) return "Invalid name";
        return null;
    }

    private boolean needWrite(OutputStream out) throws IOException {
        if (writeEnabled) return false;
        text(out, 403, "The phone owner has not allowed changes (read-only mode).");
        return true;
    }

    // ------------------------------------------------------------------ JSON
    static String js(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    private static String item(File f, String path) {
        return "{\"name\":" + js(f.getName()) + ",\"path\":" + js(path) + ",\"dir\":" + f.isDirectory() + ",\"size\":" + (f.isDirectory() ? 0 : f.length()) + ",\"mtime\":" + f.lastModified() + "}";
    }

    private void json(OutputStream out, String body) throws IOException { send(out, 200, "application/json; charset=utf-8", body.getBytes("UTF-8"), null); }

    private void apiList(Req r, OutputStream out) throws IOException {
        File d = resolve(r.q.get("p"));
        if (d == null || !d.isDirectory()) { text(out, 404, "No such folder"); return; }
        File[] fs = d.listFiles();
        if (fs == null) fs = new File[0];
        Arrays.sort(fs, new Comparator<File>() {
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        boolean atRoot = d.getPath().equals(rootPath);
        StringBuilder sb = new StringBuilder("{\"write\":" + writeEnabled + ",\"free\":" + root.getUsableSpace() + ",\"total\":" + root.getTotalSpace() + ",\"items\":[");
        boolean first = true;
        for (File f : fs) {
            if (atRoot && f.getName().equals(TRASH)) continue;
            if (!first) sb.append(',');
            first = false;
            sb.append(item(f, relOf(f)));
        }
        json(out, sb.append("]}").toString());
    }

    private void apiSearch(Req r, OutputStream out) throws IOException {
        String q = r.q.get("q");
        if (q == null || q.trim().isEmpty() || q.length() > 100) { text(out, 400, "Bad query"); return; }
        q = q.toLowerCase(Locale.getDefault());
        List<String> res = new ArrayList<>();
        long deadline = System.currentTimeMillis() + 6000;
        Deque<File> stack = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty() && res.size() < 300 && System.currentTimeMillis() < deadline) {
            File[] fs = stack.pop().listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                if (f.getName().equals(TRASH)) continue;
                if (f.getName().toLowerCase(Locale.getDefault()).contains(q)) { res.add(item(f, relOf(f))); if (res.size() >= 300) break; }
                try { if (f.isDirectory() && f.getCanonicalPath().startsWith(rootPath)) stack.push(f); } catch (IOException ignored) { }
            }
        }
        StringBuilder sb = new StringBuilder("{\"items\":[");
        for (int i = 0; i < res.size(); i++) { if (i > 0) sb.append(','); sb.append(res.get(i)); }
        json(out, sb.append("]}").toString());
    }

    // ------------------------------------------------------------------ downloads
    private static final String[][] TYPES = {
            {"jpg", "image/jpeg"}, {"jpeg", "image/jpeg"}, {"png", "image/png"}, {"gif", "image/gif"}, {"webp", "image/webp"}, {"bmp", "image/bmp"},
            {"mp4", "video/mp4"}, {"webm", "video/webm"}, {"mov", "video/quicktime"}, {"3gp", "video/3gpp"}, {"mkv", "video/x-matroska"},
            {"mp3", "audio/mpeg"}, {"m4a", "audio/mp4"}, {"wav", "audio/wav"}, {"ogg", "audio/ogg"}, {"flac", "audio/flac"}, {"aac", "audio/aac"}, {"opus", "audio/ogg"},
            {"pdf", "application/pdf"}, {"txt", "text/plain; charset=utf-8"}, {"log", "text/plain; charset=utf-8"}, {"json", "application/json"}, {"zip", "application/zip"}, {"apk", "application/vnd.android.package-archive"}};

    static String typeOf(String name) {
        int d = name.lastIndexOf('.');
        String e = d < 0 ? "" : name.substring(d + 1).toLowerCase(Locale.US);
        for (String[] t : TYPES) if (t[0].equals(e)) return t[1];
        return "application/octet-stream"; // html, svg, js ... are never served as active content
    }

    private static String quoteName(String n) {
        StringBuilder sb = new StringBuilder();
        for (char c : n.toCharArray()) sb.append(c < 0x20 || c > 0x7e || c == '"' || c == '\\' || c == ';' ? '_' : c);
        String enc;
        try { enc = URLEncoder.encode(n, "UTF-8").replace("+", "%20"); } catch (UnsupportedEncodingException e) { enc = "file"; }
        return "filename=\"" + sb + "\"; filename*=UTF-8''" + enc;
    }

    private void serveFile(Req r, OutputStream out, boolean logIt) throws IOException {
        File f = resolve(r.q.get("p"));
        if (f == null || !f.isFile() || !f.canRead()) { text(out, 404, "No such file"); return; }
        sendFile(r, out, f, "1".equals(r.q.get("dl")), logIt);
    }

    private void sendFile(Req r, OutputStream out, File f, boolean attach, boolean logIt) throws IOException {
        long len = f.length(), start = 0, end = len - 1;
        int code = 200;
        String range = r.h.get("range");
        if (range != null && range.startsWith("bytes=") && !range.contains(",")) {
            String[] p = range.substring(6).split("-", -1);
            try {
                if (p.length == 2) {
                    if (p[0].isEmpty()) { long n = Long.parseLong(p[1]); start = Math.max(0, len - n); }
                    else { start = Long.parseLong(p[0]); if (!p[1].isEmpty()) end = Math.min(end, Long.parseLong(p[1])); }
                    code = 206;
                }
            } catch (NumberFormatException e) { code = 200; start = 0; end = len - 1; }
            if (code == 206 && (start > end || start >= len)) {
                Map<String, String> x = new HashMap<>(); x.put("Content-Range", "bytes */" + len);
                send(out, 416, "text/plain", "Bad range".getBytes(), x); return;
            }
        }
        Map<String, String> x = new LinkedHashMap<>();
        x.put("Accept-Ranges", "bytes");
        x.put("Content-Disposition", (attach ? "attachment; " : "inline; ") + quoteName(f.getName()));
        x.put("Content-Security-Policy", "sandbox; default-src 'none'");
        if (code == 206) x.put("Content-Range", "bytes " + start + "-" + end + "/" + len);
        head(out, code, typeOf(f.getName()), end - start + 1, x);
        if (logIt && start == 0) log((attach ? "DOWNLOAD " : "VIEW ") + relOf(f) + "  <- " + r.ip);
        try (InputStream in = new FileInputStream(f)) {
            long skip = start;
            while (skip > 0) { long k = in.skip(skip); if (k <= 0) break; skip -= k; }
            byte[] buf = new byte[65536];
            long left = end - start + 1;
            while (left > 0) {
                int k = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (k < 0) break;
                out.write(buf, 0, k);
                left -= k;
                bytesOut.addAndGet(k);
            }
        }
    }

    private void serveZip(Req r, OutputStream out) throws IOException {
        File d = resolve(r.q.get("p"));
        if (d == null || !d.isDirectory()) { text(out, 404, "No such folder"); return; }
        String name = (d.getPath().equals(rootPath) ? "phone" : d.getName()) + ".zip";
        Map<String, String> x = new HashMap<>();
        x.put("Content-Disposition", "attachment; " + quoteName(name));
        head(out, 200, "application/zip", -1, x);
        log("ZIP " + (relOf(d).isEmpty() ? "/" : relOf(d)) + "  <- " + r.ip);
        final OutputStream raw = out;
        ZipOutputStream zo = new ZipOutputStream(new FilterOutputStream(out) {
            public void write(byte[] b, int o, int l) throws IOException { raw.write(b, o, l); bytesOut.addAndGet(l); }
            public void write(int b) throws IOException { raw.write(b); bytesOut.incrementAndGet(); }
            public void close() throws IOException { raw.flush(); }
        });
        zo.setLevel(1);
        zipDir(zo, d, "", 0);
        zo.finish();
        zo.flush();
    }

    private void zipDir(ZipOutputStream zo, File dir, String prefix, int depth) throws IOException {
        File[] fs = dir.listFiles();
        if (fs == null || depth > 30) return;
        byte[] buf = new byte[65536];
        for (File f : fs) {
            if (f.getName().equals(TRASH)) continue;
            File c = f.getCanonicalFile();
            if (!c.getPath().startsWith(rootPath)) continue;
            if (f.isDirectory()) zipDir(zo, f, prefix + f.getName() + "/", depth + 1);
            else if (f.canRead()) {
                zo.putNextEntry(new ZipEntry(prefix + f.getName()));
                try (InputStream in = new FileInputStream(f)) { int k; while ((k = in.read(buf)) > 0) zo.write(buf, 0, k); } catch (IOException skip) { }
                zo.closeEntry();
            }
        }
    }

    // ------------------------------------------------------------------ share links
    private void apiShare(Req r, OutputStream out) throws IOException {
        File f = resolve(r.q.get("p"));
        if (f == null || !f.isFile()) { text(out, 404, "No such file"); return; }
        Share s = new Share();
        s.f = f; s.exp = System.currentTimeMillis() + 10 * 60 * 1000;
        String t = newToken();
        shares.put(t, s);
        log("SHARE link for " + relOf(f));
        json(out, "{\"url\":" + js("/s/" + t) + "}");
    }

    private void serveShare(Req r, OutputStream out) throws IOException {
        Share s = shares.remove(r.path.substring(3));
        if (s == null || s.exp < System.currentTimeMillis() || !s.f.isFile()) { text(out, 404, "Link expired or already used"); return; }
        log("SHARED download " + relOf(s.f) + "  <- " + r.ip);
        sendFile(r, out, s.f, true, false);
    }

    // ------------------------------------------------------------------ changes
    private void apiMkdir(Req r, OutputStream out) throws IOException {
        if (needWrite(out)) return;
        File d = resolve(r.q.get("p"));
        String bad = badName(r.q.get("name"));
        if (d == null || !d.isDirectory() || bad != null) { text(out, 400, bad == null ? "Bad folder" : bad); return; }
        File n = new File(d, r.q.get("name"));
        if (n.exists()) { text(out, 409, "Already exists"); return; }
        if (!n.mkdir()) { text(out, 500, "Could not create"); return; }
        log("MKDIR " + relOf(n));
        json(out, "{}");
    }

    private void apiRename(Req r, OutputStream out) throws IOException {
        if (needWrite(out)) return;
        File f = resolve(r.q.get("p"));
        String bad = badName(r.q.get("to"));
        if (f == null || f.getPath().equals(rootPath) || !f.exists() || bad != null) { text(out, 400, bad == null ? "Bad path" : bad); return; }
        File n = new File(f.getParentFile(), r.q.get("to"));
        if (n.exists()) { text(out, 409, "Already exists"); return; }
        if (!f.renameTo(n)) { text(out, 500, "Rename failed"); return; }
        log("RENAME " + relOf(f) + " -> " + n.getName());
        json(out, "{}");
    }

    private void apiDelete(Req r, OutputStream out) throws IOException {
        if (needWrite(out)) return;
        File f = resolve(r.q.get("p"));
        if (f == null || f.getPath().equals(rootPath) || !f.exists()) { text(out, 400, "Bad path"); return; }
        File trash = new File(root, TRASH);
        if (f.getPath().equals(trash.getPath())) { text(out, 400, "Bad path"); return; }
        if (f.getPath().startsWith(trash.getPath() + File.separator)) {
            deleteTree(f);
            log("PURGED " + relOf(f));
        } else {
            trash.mkdirs();
            File dst = new File(trash, f.getName());
            int i = 1;
            while (dst.exists()) dst = new File(trash, f.getName() + "." + (i++));
            if (!f.renameTo(dst)) { text(out, 500, "Could not move to trash"); return; }
            log("TRASHED " + relOf(f));
        }
        json(out, "{}");
    }

    private void deleteTree(File f) throws IOException {
        if (f.isDirectory() && !isSymlink(f)) { File[] c = f.listFiles(); if (c != null) for (File x : c) deleteTree(x); }
        f.delete();
    }

    private static boolean isSymlink(File f) throws IOException {
        File p = f.getParentFile();
        return p != null && !f.getCanonicalPath().equals(new File(p.getCanonicalFile(), f.getName()).getPath());
    }

    private void apiUpload(Req r, OutputStream out) throws IOException {
        if (needWrite(out)) return;
        File d = resolve(r.q.get("p"));
        String bad = badName(r.q.get("name"));
        if (d == null || !d.isDirectory() || bad != null) { text(out, 400, bad == null ? "Bad folder" : bad); return; }
        if (r.contentLength < 0) { text(out, 400, "Length required"); return; }
        if (r.contentLength > maxUpload) { text(out, 413, "File too big"); return; }
        if (d.getUsableSpace() < r.contentLength + 10 * 1024 * 1024) { text(out, 413, "Phone storage is full"); return; }
        String name = r.q.get("name");
        File dst = new File(d, name);
        int i = 1;
        while (dst.exists()) {
            int dot = name.lastIndexOf('.');
            dst = new File(d, dot > 0 ? name.substring(0, dot) + " (" + i + ")" + name.substring(dot) : name + " (" + i + ")");
            i++;
        }
        File tmp = new File(d, ".airdrive-" + newToken().substring(0, 12) + ".part");
        boolean ok = false;
        try {
            FileOutputStream fo = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[65536];
                long left = r.contentLength;
                while (left > 0) {
                    int k = r.in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (k < 0) throw new IOException("short body");
                    fo.write(buf, 0, k);
                    left -= k;
                    bytesIn.addAndGet(k);
                }
            } finally { fo.close(); }
            ok = tmp.renameTo(dst);
        } finally { if (!ok) tmp.delete(); }
        if (!ok) { text(out, 500, "Could not save"); return; }
        log("UPLOAD " + relOf(dst) + "  (" + r.contentLength + " B) <- " + r.ip);
        json(out, "{\"name\":" + js(dst.getName()) + "}");
    }
}
