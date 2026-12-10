#!/usr/bin/env node
'use strict';
/*
 * ShieldLock local APK download server.
 *
 *   npm run server                     # port 8080, all interfaces, LAN clients only
 *   npm run server -- --port 8090      # other port (or PORT=8090)
 *   npm run server -- --pin            # require a random 6-digit pairing PIN (or --pin 482915 / PAIR_PIN=...)
 *   npm run server -- --idle 0         # disable auto-stop (default: stop after 60 idle minutes)
 *   npm run server:stop                # stop a running server
 *
 * Serves exactly: "/" (download page), "/download/<apk>" for the APK files listed in
 * build-output/, "/qr.svg", "/status.json" and "/pair". Nothing else on disk is reachable.
 * Requests from outside private/loopback address ranges are refused. No port forwarding,
 * UPnP or tunnelling is ever set up.
 */

const crypto = require('crypto');
const fs = require('fs');
const http = require('http');
const os = require('os');
const path = require('path');
const QRCode = require('qrcode');
const L = require('./lib');
const P = require('./page');

const args = L.parseArgs(process.argv.slice(2));
const ROOT = path.resolve(__dirname, '..');
const OUT_DIR = path.resolve(args.dir || process.env.APK_DIR || path.join(ROOT, 'build-output'));
const PORT = Number(args.port || process.env.PORT || 8080);
const HOST = String(args.host || process.env.HOST || '0.0.0.0');
const IDLE_MIN = Number(args.idle !== undefined ? args.idle : (process.env.IDLE_MINUTES || 60));
const PID_FILE = path.join(__dirname, '.server.pid');
const NAME = 'ShieldLock';
const ALLOWED_APKS = ['app-release.apk', 'app-debug.apk']; // fixed allow-list; no path from the URL touches the disk

let pin = args.pin !== undefined ? args.pin : process.env.PAIR_PIN;
if (pin === true || pin === 'true' || pin === 'auto') pin = String(crypto.randomInt(0, 1000000)).padStart(6, '0');
if (pin !== undefined && !/^[0-9]{6}$/.test(String(pin))) {
  console.error('Pairing PIN must be exactly 6 digits.');
  process.exit(2);
}
if (!Number.isInteger(PORT) || PORT < 1 || PORT > 65535) {
  console.error(`Invalid port: ${args.port || process.env.PORT}`);
  process.exit(2);
}

const sessions = new Map(); // token -> expiry
const limiter = new L.RateLimiter(5, 10 * 60 * 1000);
let lastActivity = Date.now();
let apkCache = { key: '', list: [] };

function readInfo() {
  try { return JSON.parse(fs.readFileSync(path.join(OUT_DIR, 'build-info.json'), 'utf8')); } catch { return {}; }
}

/** Current APKs with live SHA-256 (recomputed when a file changes, never trusted from JSON alone). */
async function apks() {
  const info = readInfo();
  const found = [];
  for (const f of ALLOWED_APKS) {
    const p = path.join(OUT_DIR, f);
    try {
      const st = fs.statSync(p);
      if (st.isFile()) found.push({ file: f, path: p, size: st.size, mtime: st.mtimeMs });
    } catch { /* not built */ }
  }
  const key = found.map((a) => `${a.file}:${a.size}:${a.mtime}`).join('|');
  if (key !== apkCache.key) {
    for (const a of found) {
      a.sha256 = await L.sha256File(a.path);
      const meta = (info.apks || []).find((x) => x.file === a.file) || {};
      a.buildType = meta.buildType || a.file.replace(/^app-|\.apk$/g, '');
      a.signingCertSha256 = meta.sha256 === a.sha256 ? meta.signingCertSha256 : null;
      a.downloadName = `ShieldLock-${info.versionName || 'app'}-${a.buildType}.apk`;
    }
    apkCache = { key, list: found };
  }
  return { info, list: apkCache.list };
}

function primaryUrl() {
  const lan = L.lanAddresses();
  const host = lan.length ? lan[0].address : '127.0.0.1';
  return `http://${host}:${PORT}/`;
}

/** Defeats DNS-rebinding: only IP literals and this machine's own names are accepted as Host. */
function hostAllowed(hostHeader) {
  if (!hostHeader) return false;
  let h = String(hostHeader).toLowerCase();
  if (h.startsWith('[')) h = h.slice(1, h.indexOf(']'));
  else h = h.replace(/:\d+$/, '');
  const me = os.hostname().toLowerCase();
  return require('net').isIP(h) !== 0 || h === 'localhost' || h === me || h === `${me}.local`;
}

function baseHeaders(extra = {}) {
  return Object.assign({
    'X-Content-Type-Options': 'nosniff',
    'Referrer-Policy': 'no-referrer',
    'X-Frame-Options': 'DENY',
    'Cross-Origin-Resource-Policy': 'same-origin',
    'Permissions-Policy': 'camera=(), microphone=(), geolocation=()',
  }, extra);
}

function send(res, status, body, type, extra = {}) {
  const buf = Buffer.from(body);
  res.writeHead(status, baseHeaders(Object.assign({ 'Content-Type': type, 'Content-Length': buf.length, 'Cache-Control': 'no-store' }, extra)));
  res.end(res.req.method === 'HEAD' ? undefined : buf);
}

function html(res, status, page, nonce) {
  send(res, status, page, 'text/html; charset=utf-8', {
    'Content-Security-Policy': `default-src 'none'; style-src 'unsafe-inline'; img-src 'self' data:; script-src 'nonce-${nonce}'; connect-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'`,
  });
}

function paired(req) {
  if (pin === undefined) return true;
  const t = L.parseCookies(req.headers.cookie).sl_pair;
  const exp = t && sessions.get(t);
  if (exp && exp > Date.now()) return true;
  if (t) sessions.delete(t);
  return false;
}

function log(req, status) {
  const ip = (req.socket.remoteAddress || '').replace(/^::ffff:/, '');
  console.log(`${new Date().toISOString()}  ${ip.padEnd(15)}  ${req.method.padEnd(4)} ${req.url.slice(0, 80)}  ${status}`);
}

function readBody(req, limit) {
  return new Promise((resolve, reject) => {
    let size = 0; const chunks = [];
    req.on('data', (d) => { size += d.length; if (size > limit) { reject(new Error('too large')); req.destroy(); } else chunks.push(d); });
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

async function handle(req, res) {
  const ip = req.socket.remoteAddress;
  if (!L.isLocalAddress(ip)) { log(req, 403); return send(res, 403, 'Local network only.\n', 'text/plain; charset=utf-8'); }
  if (!hostAllowed(req.headers.host)) { log(req, 421); return send(res, 421, 'Unknown host name.\n', 'text/plain; charset=utf-8'); }
  lastActivity = Date.now();

  let url;
  try { url = new URL(req.url, 'http://local'); } catch { log(req, 400); return send(res, 400, 'Bad request\n', 'text/plain'); }
  const p = url.pathname;
  const nonce = crypto.randomBytes(16).toString('base64');

  if (p === '/pair') {
    if (req.method !== 'POST') { log(req, 405); return send(res, 405, 'Method not allowed\n', 'text/plain', { Allow: 'POST' }); }
    if (pin === undefined) { res.writeHead(303, baseHeaders({ Location: '/' })); log(req, 303); return res.end(); }
    if (limiter.blocked(ip)) { log(req, 429); return html(res, 429, P.pinPage({ name: NAME, nonce, blocked: true, error: 'Too many wrong PINs. Try again in 10 minutes.' }), nonce); }
    let body;
    try { body = await readBody(req, 1024); } catch { log(req, 413); return send(res, 413, 'Too large\n', 'text/plain'); }
    const given = new URLSearchParams(body).get('pin') || '';
    if (L.safeEqual(given, pin)) {
      limiter.reset(ip);
      const token = crypto.randomBytes(32).toString('hex');
      sessions.set(token, Date.now() + 12 * 3600 * 1000);
      res.writeHead(303, baseHeaders({ Location: '/', 'Set-Cookie': `sl_pair=${token}; HttpOnly; SameSite=Strict; Path=/; Max-Age=43200`, 'Cache-Control': 'no-store' }));
      log(req, 303);
      return res.end();
    }
    limiter.fail(ip);
    log(req, 401);
    return html(res, 401, P.pinPage({ name: NAME, nonce, error: 'Wrong PIN.' }), nonce);
  }

  if (req.method !== 'GET' && req.method !== 'HEAD') { log(req, 405); return send(res, 405, 'Method not allowed\n', 'text/plain', { Allow: 'GET, HEAD' }); }

  if (p === '/status.json') {
    log(req, 200);
    return send(res, 200, JSON.stringify({ ok: true, app: NAME, pairing: pin !== undefined }), 'application/json');
  }

  if (p === '/' || p === '/index.html') {
    if (!paired(req)) { log(req, 200); return html(res, 200, P.pinPage({ name: NAME, nonce }), nonce); }
    const { info, list } = await apks();
    if (!list.length) { log(req, 503); return html(res, 503, P.noApkPage(nonce), nonce); }
    const target = `http://${req.headers.host}/`;
    const qrSvg = await QRCode.toString(target, { type: 'svg', margin: 1, errorCorrectionLevel: 'M' });
    log(req, 200);
    return html(res, 200, P.downloadPage({ name: NAME, info, apks: list, url: target, qrSvg, nonce, pairing: pin !== undefined }), nonce);
  }

  if (p === '/qr.svg') {
    if (!paired(req)) { log(req, 401); return send(res, 401, 'Pairing required\n', 'text/plain'); }
    const svg = await QRCode.toString(`http://${req.headers.host}/`, { type: 'svg', margin: 1 });
    log(req, 200);
    return send(res, 200, svg, 'image/svg+xml');
  }

  if (p.startsWith('/download/')) {
    const name = p.slice('/download/'.length);
    if (!ALLOWED_APKS.includes(name)) { log(req, 404); return send(res, 404, 'Not found\n', 'text/plain'); }
    if (!paired(req)) { log(req, 401); return send(res, 401, 'Pairing required: open the page and enter the PIN first.\n', 'text/plain'); }
    const { list } = await apks();
    const a = list.find((x) => x.file === name);
    if (!a) { log(req, 404); return send(res, 404, 'Not built\n', 'text/plain'); }
    const headers = baseHeaders({
      'Content-Type': 'application/vnd.android.package-archive',
      'Content-Disposition': `attachment; filename="${a.downloadName}"`,
      'Accept-Ranges': 'bytes',
      ETag: `"${a.sha256}"`,
      'Cache-Control': 'no-cache',
      'X-Checksum-SHA256': a.sha256,
    });
    const r = L.parseRange(req.headers.range, a.size);
    if (r === 'invalid') {
      res.writeHead(416, Object.assign(headers, { 'Content-Range': `bytes */${a.size}` }));
      log(req, 416);
      return res.end();
    }
    const start = r ? r.start : 0, end = r ? r.end : a.size - 1;
    headers['Content-Length'] = end - start + 1;
    if (r) headers['Content-Range'] = `bytes ${start}-${end}/${a.size}`;
    res.writeHead(r ? 206 : 200, headers);
    log(req, r ? 206 : 200);
    if (req.method === 'HEAD') return res.end();
    const s = fs.createReadStream(a.path, { start, end });
    s.on('data', () => { lastActivity = Date.now(); });
    s.on('error', () => res.destroy());
    return s.pipe(res);
  }

  log(req, 404);
  return send(res, 404, 'Not found\n', 'text/plain');
}

const server = http.createServer((req, res) => {
  handle(req, res).catch((err) => {
    console.error('Request failed:', err.message);
    if (!res.headersSent) send(res, 500, 'Internal error\n', 'text/plain');
    else res.destroy();
  });
});
server.requestTimeout = 5 * 60 * 1000;
server.headersTimeout = 20 * 1000;

function shutdown(reason) {
  console.log(`\nStopping server (${reason})…`);
  try { if (fs.readFileSync(PID_FILE, 'utf8').trim() === String(process.pid)) fs.unlinkSync(PID_FILE); } catch { /* ignore */ }
  server.close(() => { console.log('Server stopped. The APK is no longer being shared.'); process.exit(0); });
  setTimeout(() => process.exit(0), 3000).unref();
  server.closeAllConnections && server.closeAllConnections();
}
process.on('SIGINT', () => shutdown('Ctrl+C'));
process.on('SIGTERM', () => shutdown('stop requested'));

server.on('error', (err) => {
  if (err.code === 'EADDRINUSE') console.error(`Port ${PORT} is already in use. Try: npm run server -- --port ${PORT + 10}`);
  else if (err.code === 'EACCES') console.error(`No permission to use port ${PORT}. Use a port above 1024.`);
  else console.error('Server error:', err.message);
  process.exit(1);
});

server.listen(PORT, HOST, async () => {
  fs.writeFileSync(PID_FILE, String(process.pid));
  const { info, list } = await apks();
  const lan = L.lanAddresses();
  const url = primaryUrl();
  const line = '─'.repeat(62);
  console.log(`\n${line}\n  ${NAME} — local APK download server\n${line}`);
  if (!list.length) console.log(`  ⚠  No APK in ${OUT_DIR}. Run: npm run build:apk`);
  for (const a of list) {
    console.log(`  APK      ${a.file}  (${a.buildType}, ${L.formatBytes(a.size)})`);
    console.log(`  SHA-256  ${a.sha256}`);
  }
  if (info.versionName) console.log(`  Version  ${info.versionName} (${info.versionCode})   built ${info.buildTime || '?'}`);
  console.log(line);
  if (lan.length) {
    console.log('  On your phone (same Wi-Fi), open:\n');
    console.log(`      ${url}\n`);
    for (const x of lan.slice(1)) console.log(`      other interface ${x.name}: http://${x.address}:${PORT}/`);
  } else {
    console.log('  ⚠  No local network address found. Connect this computer to Wi-Fi/Ethernet.');
    console.log(`     (This computer only: http://127.0.0.1:${PORT}/)`);
  }
  if (pin !== undefined) console.log(`\n  Pairing PIN:  ${pin}   (enter it on the phone)`);
  if (lan.length && !args['no-qr']) {
    try { console.log('\n' + await QRCode.toString(url, { type: 'terminal', small: true })); } catch { /* terminal QR is optional */ }
  }
  console.log('  Only devices on your local network can connect. Nothing is exposed to the internet.');
  console.log(`  Stop: Ctrl+C  or  npm run server:stop${IDLE_MIN > 0 ? `   (auto-stops after ${IDLE_MIN} idle minutes)` : ''}`);
  console.log(`${line}\n`);
});

if (IDLE_MIN > 0) {
  setInterval(() => {
    if (Date.now() - lastActivity > IDLE_MIN * 60 * 1000) shutdown(`idle for ${IDLE_MIN} minutes`);
  }, 30 * 1000).unref();
}
setInterval(() => { const now = Date.now(); for (const [t, exp] of sessions) if (exp < now) sessions.delete(t); }, 60 * 1000).unref();
