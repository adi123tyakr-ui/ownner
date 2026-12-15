#!/usr/bin/env node
'use strict';
/*
 * Drive Downloader - local Wi-Fi APK server (no npm install needed, Node 18+).
 *   node serve.js            # port 8080
 *   node serve.js 9000       # other port
 * Open the printed http://<your-pc-ip>:PORT link on your phone (same Wi-Fi) and tap Download.
 * Serves only "/" and the .apk files in this folder, and only to private/local addresses.
 */
const http = require('http'), fs = require('fs'), os = require('os'), path = require('path');
const PORT = Number(process.argv[2] || process.env.PORT || 8080);
const DIR = __dirname;
const apks = () => fs.readdirSync(DIR).filter(f => /^drive-downloader.*\.apk$/.test(f)).sort();
const priv = a => { a = (a || '').replace(/^::ffff:/, '');
  return a === '::1' || /^(127\.|10\.|192\.168\.|169\.254\.|172\.(1[6-9]|2\d|3[01])\.)/.test(a) || /^f[cd]/i.test(a) || /^fe80/i.test(a); };
http.createServer((req, res) => {
  if (!priv(req.socket.remoteAddress)) { res.writeHead(403); return res.end('LAN only'); }
  const url = decodeURIComponent((req.url || '/').split('?')[0]);
  const list = apks();
  if (url === '/') {
    const items = list.map(f => `<a class="b" href="/${f}">Download ${f} (${(fs.statSync(path.join(DIR, f)).size / 1048576).toFixed(2)} MB)</a>`).join('') || '<p>No APK found.</p>';
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    return res.end(`<!doctype html><meta name=viewport content="width=device-width,initial-scale=1"><title>Drive Downloader</title>
<style>body{font-family:sans-serif;background:#1a1b2e;color:#fff;padding:24px;text-align:center}.b{display:block;background:#6c5ce7;color:#fff;padding:16px;border-radius:14px;margin:16px 0;text-decoration:none;font-weight:bold}</style>
<h2>Drive Downloader</h2>${items}<p style="color:#aab">Uninstall the old version first (different signing key). Allow "Install unknown apps" for your browser.</p>`);
  }
  const name = url.slice(1);
  if (list.includes(name)) {
    const p = path.join(DIR, name);
    res.writeHead(200, { 'Content-Type': 'application/vnd.android.package-archive', 'Content-Length': fs.statSync(p).size, 'Content-Disposition': `attachment; filename="${name}"` });
    return fs.createReadStream(p).pipe(res);
  }
  res.writeHead(404); res.end('Not found');
}).listen(PORT, '0.0.0.0', () => {
  console.log('Drive Downloader server running. Open on your phone (same Wi-Fi):');
  for (const l of Object.values(os.networkInterfaces()))
    for (const i of l) if (i.family === 'IPv4' && !i.internal) console.log(`  http://${i.address}:${PORT}`);
  console.log(`  http://localhost:${PORT}  (this computer)\nCtrl+C to stop.`);
});
