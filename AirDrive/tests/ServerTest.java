import com.airdrive.app.FileServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class ServerTest {
    static int port; static String cookie = "", csrf = ""; static int fail = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fail++; }

    static Object[] req(String method, String path, byte[] body, boolean auth, boolean withCsrf, String... hdr) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path).openConnection();
        c.setRequestMethod(method);
        c.setInstanceFollowRedirects(false);
        if (auth) c.setRequestProperty("Cookie", cookie);
        if (withCsrf) c.setRequestProperty("X-CSRF", csrf);
        for (int i = 0; i < hdr.length; i += 2) c.setRequestProperty(hdr[i], hdr[i + 1]);
        if (body != null) { c.setDoOutput(true); c.setFixedLengthStreamingMode(body.length); c.getOutputStream().write(body); }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        byte[] b = in == null ? new byte[0] : in.readAllBytes();
        return new Object[]{code, b, c};
    }
    static String s(Object[] r) { return new String((byte[]) r[1]); }
    static int code(Object[] r) { return (Integer) r[0]; }

    public static void main(String[] a) throws Exception {
        Path tmp = Files.createTempDirectory("ad"), root = tmp.resolve("root"), outside = tmp.resolve("outside");
        Files.createDirectories(root.resolve("Docs")); Files.createDirectories(outside);
        Files.write(root.resolve("hello.txt"), "0123456789".getBytes());
        Files.write(root.resolve("Docs/a.html"), "<script>alert(1)</script>".getBytes());
        Files.write(outside.resolve("secret.txt"), "TOP SECRET".getBytes());
        Files.createSymbolicLink(root.resolve("evil"), outside);
        FileServer fs = new FileServer(root.toFile(), "pw12345!", "LOGIN {{NONCE}}", "INDEX {{NONCE}} {{CSRF}}", null);
        fs.start(0, false); port = fs.port();

        check("login page when anonymous", s(req("GET", "/", null, false, false)).startsWith("LOGIN"));
        check("api needs login", code(req("GET", "/api/list?p=", null, false, false)) == 401);
        check("file needs login", code(req("GET", "/file?p=hello.txt", null, false, false)) == 401);

        Object[] l = req("POST", "/login", "pw12345!".getBytes(), false, false);
        check("login ok", code(l) == 200);
        String sc = ((HttpURLConnection) l[2]).getHeaderField("Set-Cookie");
        check("cookie flags", sc.contains("HttpOnly") && sc.contains("SameSite=Strict"));
        cookie = sc.split(";")[0];
        String idx = s(req("GET", "/", null, true, false));
        csrf = idx.split(" ")[2].trim();
        check("index has csrf", csrf.length() == 48);
        Object[] ix = req("GET", "/", null, true, false);
        String csp = ((HttpURLConnection) ix[2]).getHeaderField("Content-Security-Policy");
        check("CSP + nosniff", csp.contains("nonce-") && "nosniff".equals(((HttpURLConnection) ix[2]).getHeaderField("X-Content-Type-Options")));

        String list = s(req("GET", "/api/list?p=", null, true, false));
        check("list", list.contains("hello.txt") && list.contains("Docs") && list.contains("\"write\":false"));
        check("trash hidden", !list.contains(".airdrive-trash"));
        check("traversal ../", code(req("GET", "/file?p=../outside/secret.txt", null, true, false)) == 404);
        check("traversal encoded", code(req("GET", "/file?p=%2e%2e%2foutside%2fsecret.txt", null, true, false)) == 404);
        check("traversal abs", code(req("GET", "/file?p=/etc/passwd", null, true, false)) == 404);
        check("symlink escape", code(req("GET", "/file?p=evil/secret.txt", null, true, false)) == 404);
        check("symlink list escape", code(req("GET", "/api/list?p=evil", null, true, false)) == 404);
        check("nul byte", code(req("GET", "/file?p=hello.txt%00.png", null, true, false)) == 404);

        Object[] f = req("GET", "/file?p=hello.txt", null, true, false);
        check("download", s(f).equals("0123456789"));
        Object[] rg = req("GET", "/file?p=hello.txt", null, true, false, "Range", "bytes=2-5");
        check("range 206", code(rg) == 206 && s(rg).equals("2345"));
        check("suffix range", s(req("GET", "/file?p=hello.txt", null, true, false, "Range", "bytes=-3")).equals("789"));
        check("bad range 416", code(req("GET", "/file?p=hello.txt", null, true, false, "Range", "bytes=50-60")) == 416);
        Object[] h = req("GET", "/file?p=Docs/a.html", null, true, false);
        check("html not active", "application/octet-stream".equals(((HttpURLConnection) h[2]).getHeaderField("Content-Type")));
        check("search", s(req("GET", "/api/search?q=HELLO", null, true, false)).contains("hello.txt"));

        check("upload blocked read-only", code(req("POST", "/api/upload?p=&name=x.txt", "abc".getBytes(), true, true)) == 403);
        fs.setWrite(true);
        check("upload w/o csrf", code(req("POST", "/api/upload?p=&name=x.txt", "abc".getBytes(), true, false)) == 403);
        try (Socket sk = new Socket("127.0.0.1", port)) {
            sk.getOutputStream().write(("POST /api/mkdir?p=&name=z HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nOrigin: http://evil.com\r\nCookie: " + cookie + "\r\nX-CSRF: " + csrf + "\r\n\r\n").getBytes());
            check("bad origin", new String(sk.getInputStream().readAllBytes()).startsWith("HTTP/1.1 403") && !Files.exists(root.resolve("z")));
        }
        check("upload ok", code(req("POST", "/api/upload?p=&name=x.txt", "abc".getBytes(), true, true)) == 200 && Files.readString(root.resolve("x.txt")).equals("abc"));
        check("upload no overwrite", code(req("POST", "/api/upload?p=&name=x.txt", "def".getBytes(), true, true)) == 200 && Files.readString(root.resolve("x (1).txt")).equals("def"));
        check("upload name traversal", code(req("POST", "/api/upload?p=&name=..%2Fpwn.txt", "x".getBytes(), true, true)) == 400 && !Files.exists(tmp.resolve("pwn.txt")));
        check("upload into symlink escape", code(req("POST", "/api/upload?p=evil&name=p.txt", "x".getBytes(), true, true)) == 400 && !Files.exists(outside.resolve("p.txt")));
        check("no .part leftovers", Files.list(root).noneMatch(p -> p.toString().endsWith(".part")));
        check("mkdir", code(req("POST", "/api/mkdir?p=&name=New", null, true, true)) == 200 && Files.isDirectory(root.resolve("New")));
        check("rename", code(req("POST", "/api/rename?p=New&to=Renamed", null, true, true)) == 200 && Files.isDirectory(root.resolve("Renamed")));
        check("rename traversal", code(req("POST", "/api/rename?p=Renamed&to=..%2Fx", null, true, true)) == 400);
        check("delete root refused", code(req("POST", "/api/delete?p=", null, true, true)) == 400);
        check("delete -> trash", code(req("POST", "/api/delete?p=x.txt", null, true, true)) == 200 && Files.exists(root.resolve(".airdrive-trash/x.txt")) && !Files.exists(root.resolve("x.txt")));
        check("purge from trash", code(req("POST", "/api/delete?p=.airdrive-trash/x.txt", null, true, true)) == 200 && !Files.exists(root.resolve(".airdrive-trash/x.txt")));
        check("delete symlink only", code(req("POST", "/api/delete?p=evil", null, true, true)) == 400 || Files.exists(outside.resolve("secret.txt")));
        check("outside intact", Files.exists(outside.resolve("secret.txt")));

        Object[] z = req("GET", "/zip?p=", null, true, false);
        ZipInputStream zi = new ZipInputStream(new ByteArrayInputStream((byte[]) z[1]));
        Set<String> names = new HashSet<>(); ZipEntry e; while ((e = zi.getNextEntry()) != null) names.add(e.getName());
        check("zip has files, no escape", names.contains("hello.txt") && names.contains("Docs/a.html") && !names.contains("evil/secret.txt") && !names.contains("secret.txt"));

        String link = s(req("POST", "/api/share?p=hello.txt", null, true, true)).split("\"")[3];
        check("share first use", s(req("GET", link, null, false, false)).equals("0123456789"));
        check("share single use", code(req("GET", link, null, false, false)) == 404);

        try (Socket sk = new Socket("127.0.0.1", port)) {
            sk.getOutputStream().write(("GET / HTTP/1.1\r\nHost: evil.example.com\r\n\r\n").getBytes());
            check("DNS-rebinding host refused", new String(sk.getInputStream().readAllBytes()).startsWith("HTTP/1.1 400"));
        }
        try (Socket sk = new Socket("127.0.0.1", port)) {
            sk.getOutputStream().write(("POST /login HTTP/1.1\r\nHost: 127.0.0.1\r\nTransfer-Encoding: chunked\r\n\r\n").getBytes());
            check("chunked rejected", new String(sk.getInputStream().readAllBytes()).startsWith("HTTP/1.1 400"));
        }
        try (Socket sk = new Socket("127.0.0.1", port)) {
            sk.getOutputStream().write(("GET /" + "a".repeat(20000) + " HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").getBytes());
            check("huge header rejected", new String(sk.getInputStream().readAllBytes()).startsWith("HTTP/1.1 400"));
        }
        check("DELETE method refused", code(req("DELETE", "/file?p=hello.txt", null, true, false)) == 405);

        req("POST", "/logout", null, true, true);
        check("logout kills session", code(req("GET", "/api/list?p=", null, true, false)) == 401);
        int last = 0; for (int i = 0; i < 6; i++) last = code(req("POST", "/login", "wrong".getBytes(), false, false));
        check("lockout after 5 fails", last == 429);
        check("lockout blocks right password", code(req("POST", "/login", "pw12345!".getBytes(), false, false)) == 429);
        fs.stop();
        System.out.println(fail == 0 ? "ALL PASS" : fail + " FAILED");
        System.exit(fail);
    }
}
