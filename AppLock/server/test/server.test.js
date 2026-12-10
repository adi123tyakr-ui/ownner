'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { spawn } = require('node:child_process');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const L = require('../lib');

test('isLocalAddress accepts only private/loopback ranges', () => {
  for (const ok of ['127.0.0.1', '10.1.2.3', '172.16.0.1', '172.31.255.255', '192.168.1.20', '::ffff:192.168.0.5', '::1', 'fe80::1', 'fd00::5', '169.254.1.1', '100.64.0.1'])
    assert.ok(L.isLocalAddress(ok), ok);
  for (const bad of ['8.8.8.8', '172.32.0.1', '172.15.0.1', '1.1.1.1', '::ffff:8.8.4.4', '2001:4860::8888', '', null, 'localhost', '192.169.0.1'])
    assert.ok(!L.isLocalAddress(bad), String(bad));
});

test('lanAddresses prefers Wi-Fi over virtual adapters and skips loopback', () => {
  const r = L.lanAddresses({
    lo: [{ family: 'IPv4', address: '127.0.0.1', internal: true }],
    docker0: [{ family: 'IPv4', address: '172.17.0.1', internal: false }],
    wlan0: [{ family: 'IPv4', address: '192.168.1.42', internal: false }],
    eth9: [{ family: 'IPv4', address: '8.8.8.8', internal: false }],
  });
  assert.deepStrictEqual(r.map((x) => x.address), ['192.168.1.42', '172.17.0.1']);
});

test('parseRange', () => {
  assert.deepStrictEqual(L.parseRange('bytes=0-9', 100), { start: 0, end: 9 });
  assert.deepStrictEqual(L.parseRange('bytes=90-', 100), { start: 90, end: 99 });
  assert.deepStrictEqual(L.parseRange('bytes=-10', 100), { start: 90, end: 99 });
  assert.deepStrictEqual(L.parseRange('bytes=50-500', 100), { start: 50, end: 99 });
  assert.strictEqual(L.parseRange('bytes=100-', 100), 'invalid');
  assert.strictEqual(L.parseRange('bytes=5-1', 100), 'invalid');
  assert.strictEqual(L.parseRange(undefined, 100), null);
  assert.strictEqual(L.parseRange('bytes=0-1,5-6', 100), null);
});

test('RateLimiter blocks after max failures and resets after window', () => {
  let t = 0;
  const r = new L.RateLimiter(3, 1000, () => t);
  for (let i = 0; i < 3; i++) { assert.ok(!r.blocked('a')); r.fail('a'); }
  assert.ok(r.blocked('a'));
  assert.ok(!r.blocked('b'));
  t = 1001;
  assert.ok(!r.blocked('a'));
});

test('escapeHtml', () => assert.strictEqual(L.escapeHtml('<a href="x">&\'</a>'), '&lt;a href=&quot;x&quot;&gt;&amp;&#39;&lt;/a&gt;'));

// ---------------------------------------------------------------- live server

function startServer(extraArgs, dir) {
  return new Promise((resolve, reject) => {
    const port = 20000 + crypto.randomInt(0, 20000);
    const p = spawn(process.execPath, [path.join(__dirname, '..', 'server.js'), '--port', String(port), '--dir', dir, '--no-qr', ...extraArgs], { stdio: ['ignore', 'pipe', 'pipe'] });
    let out = '';
    p.stdout.on('data', (d) => { out += d; if (out.includes('Stop:')) resolve({ p, port, out: () => out }); });
    p.stderr.on('data', (d) => { out += d; });
    p.on('exit', (c) => reject(new Error('server exited ' + c + '\n' + out)));
    setTimeout(() => reject(new Error('timeout\n' + out)), 8000);
  });
}

function req(port, pathname, opts = {}) {
  return new Promise((resolve, reject) => {
    const r = http.request({ host: '127.0.0.1', port, path: pathname, method: opts.method || 'GET', headers: Object.assign({ Host: `127.0.0.1:${port}` }, opts.headers || {}) }, (res) => {
      const chunks = [];
      res.on('data', (d) => chunks.push(d));
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, body: Buffer.concat(chunks) }));
    });
    r.on('error', reject);
    if (opts.body) r.write(opts.body);
    r.end();
  });
}

function fixtureDir() {
  const d = fs.mkdtempSync(path.join(os.tmpdir(), 'slsrv-'));
  const apk = crypto.randomBytes(300000);
  fs.writeFileSync(path.join(d, 'app-debug.apk'), apk);
  fs.writeFileSync(path.join(d, 'secret.txt'), 'TOP-SECRET');
  fs.writeFileSync(path.join(d, 'build-info.json'), JSON.stringify({ versionName: '2.0.0', versionCode: 20, minSdk: 26, buildTime: '2026-01-01T00:00:00Z',
    apks: [{ file: 'app-debug.apk', buildType: 'debug', sha256: crypto.createHash('sha256').update(apk).digest('hex'), signingCertSha256: 'ab'.repeat(32) }] }));
  return { d, apk, sha: crypto.createHash('sha256').update(apk).digest('hex') };
}

test('serves page + APK with correct MIME/checksum, nothing else', async (t) => {
  const f = fixtureDir();
  const s = await startServer([], f.d);
  t.after(() => s.p.kill('SIGTERM'));
  assert.match(s.out(), /0\.0\.0\.0|http:\/\//);

  const page = await req(s.port, '/');
  assert.strictEqual(page.status, 200);
  const html = page.body.toString();
  assert.match(html, /Download debug APK/);
  assert.ok(html.includes(f.sha), 'page shows live SHA-256');
  assert.match(html, /<svg/);
  assert.match(page.headers['content-security-policy'], /default-src 'none'/);
  assert.strictEqual(page.headers['x-content-type-options'], 'nosniff');

  const apk = await req(s.port, '/download/app-debug.apk');
  assert.strictEqual(apk.status, 200);
  assert.strictEqual(apk.headers['content-type'], 'application/vnd.android.package-archive');
  assert.match(apk.headers['content-disposition'], /attachment; filename="ShieldLock-2\.0\.0-debug\.apk"/);
  assert.strictEqual(crypto.createHash('sha256').update(apk.body).digest('hex'), f.sha);

  const part = await req(s.port, '/download/app-debug.apk', { headers: { Range: 'bytes=100-199' } });
  assert.strictEqual(part.status, 206);
  assert.deepStrictEqual(part.body, f.apk.subarray(100, 200));
  assert.strictEqual((await req(s.port, '/download/app-debug.apk', { headers: { Range: 'bytes=999999-' } })).status, 416);

  for (const bad of ['/secret.txt', '/download/secret.txt', '/download/../secret.txt', '/download/..%2fsecret.txt', '/download/%2e%2e/secret.txt',
    '/build-info.json', '/server.js', '/../package.json', '/download/app-release.apk', '/.env', '/download//etc/passwd']) {
    const r = await req(s.port, bad);
    assert.ok([400, 404].includes(r.status), `${bad} -> ${r.status}`);
    assert.ok(!r.body.toString().includes('TOP-SECRET'), bad);
  }
  assert.strictEqual((await req(s.port, '/', { method: 'POST' })).status, 405);
  assert.strictEqual((await req(s.port, '/', { method: 'DELETE' })).status, 405);
  assert.strictEqual((await req(s.port, '/', { headers: { Host: 'evil.example.com' } })).status, 421, 'DNS-rebinding host rejected');
  const st = await req(s.port, '/status.json');
  assert.strictEqual(JSON.parse(st.body).ok, true);
});

test('pairing PIN: required, rate limited, cookie grants access', async (t) => {
  const f = fixtureDir();
  const s = await startServer(['--pin', '482915'], f.d);
  t.after(() => s.p.kill('SIGTERM'));
  assert.match(s.out(), /Pairing PIN:\s+482915/);

  const page = await req(s.port, '/');
  assert.match(page.body.toString(), /Enter the pairing PIN/);
  assert.ok(!page.body.toString().includes(f.sha));
  assert.strictEqual((await req(s.port, '/download/app-debug.apk')).status, 401);

  const form = { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' } };
  const wrong = await req(s.port, '/pair', Object.assign({ body: 'pin=000000' }, form));
  assert.strictEqual(wrong.status, 401);
  const ok = await req(s.port, '/pair', Object.assign({ body: 'pin=482915' }, form));
  assert.strictEqual(ok.status, 303);
  const cookie = ok.headers['set-cookie'][0].split(';')[0];
  assert.match(ok.headers['set-cookie'][0], /HttpOnly; SameSite=Strict/);
  const apk = await req(s.port, '/download/app-debug.apk', { headers: { Cookie: cookie } });
  assert.strictEqual(apk.status, 200);
  assert.strictEqual(crypto.createHash('sha256').update(apk.body).digest('hex'), f.sha);
  assert.strictEqual((await req(s.port, '/download/app-debug.apk', { headers: { Cookie: 'sl_pair=forged' } })).status, 401);

  for (let i = 0; i < 5; i++) await req(s.port, '/pair', Object.assign({ body: 'pin=111111' }, form));
  const blocked = await req(s.port, '/pair', Object.assign({ body: 'pin=482915' }, form));
  assert.strictEqual(blocked.status, 429, 'correct PIN refused while rate-limited');
});

test('stops cleanly on SIGTERM and removes pid file', async () => {
  const f = fixtureDir();
  const s = await startServer([], f.d);
  const pidFile = path.join(__dirname, '..', '.server.pid');
  assert.strictEqual(fs.readFileSync(pidFile, 'utf8').trim(), String(s.p.pid));
  const code = await new Promise((resolve) => { s.p.removeAllListeners('exit'); s.p.on('exit', resolve); s.p.kill('SIGTERM'); });
  assert.strictEqual(code, 0);
  assert.ok(!fs.existsSync(pidFile));
  assert.match(s.out(), /Server stopped/);
});
