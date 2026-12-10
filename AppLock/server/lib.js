'use strict';
// Pure helpers for the local APK server (unit-tested in server/test).

const crypto = require('crypto');
const fs = require('fs');
const net = require('net');
const os = require('os');

/** True for addresses that can only come from this machine or the local network. */
function isLocalAddress(addr) {
  if (!addr) return false;
  let a = String(addr);
  if (a.startsWith('::ffff:')) a = a.slice(7); // IPv4-mapped IPv6
  if (net.isIPv4(a)) {
    const p = a.split('.').map(Number);
    return p[0] === 10 ||
      p[0] === 127 ||
      (p[0] === 172 && p[1] >= 16 && p[1] <= 31) ||
      (p[0] === 192 && p[1] === 168) ||
      (p[0] === 169 && p[1] === 254) ||
      (p[0] === 100 && p[1] >= 64 && p[1] <= 127); // carrier-grade NAT / some hotspots
  }
  if (net.isIPv6(a)) {
    const l = a.toLowerCase();
    return l === '::1' || l.startsWith('fe80:') || l.startsWith('fc') || l.startsWith('fd');
  }
  return false;
}

/** Private IPv4 addresses of this machine, best Wi-Fi/Ethernet candidate first. */
function lanAddresses(ifaces = os.networkInterfaces()) {
  const out = [];
  for (const [name, list] of Object.entries(ifaces)) {
    for (const i of list || []) {
      if (i.family !== 'IPv4' && i.family !== 4) continue;
      if (i.internal || !isLocalAddress(i.address) || i.address.startsWith('127.') || i.address.startsWith('169.254.')) continue;
      const virtual = /^(docker|br-|veth|vmnet|vboxnet|virbr|utun|tun|tap|zt|tailscale|wg)/i.test(name);
      const wifi = /^(wlan|wlp|wl|wi-?fi|en0|en1|wireless)/i.test(name);
      const home = i.address.startsWith('192.168.') || i.address.startsWith('10.');
      out.push({ name, address: i.address, score: (virtual ? 0 : 10) + (wifi ? 5 : 0) + (home ? 2 : 0) });
    }
  }
  return out.sort((x, y) => y.score - x.score);
}

function sha256File(file) {
  return new Promise((resolve, reject) => {
    const h = crypto.createHash('sha256');
    fs.createReadStream(file).on('data', (d) => h.update(d)).on('error', reject).on('end', () => resolve(h.digest('hex')));
  });
}

function formatBytes(n) {
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / 1024 / 1024).toFixed(2)} MB`;
}

function escapeHtml(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

/** Parses "bytes=a-b" for a file of `size` bytes. Returns {start,end}, null (no/ignored range) or 'invalid'. */
function parseRange(header, size) {
  if (!header) return null;
  const m = /^bytes=(\d*)-(\d*)$/.exec(String(header).trim());
  if (!m) return null; // multi-range or unknown unit: serve the whole file
  let start, end;
  if (m[1] === '' && m[2] === '') return 'invalid';
  if (m[1] === '') { // suffix range
    const n = Number(m[2]);
    if (n === 0) return 'invalid';
    start = Math.max(0, size - n); end = size - 1;
  } else {
    start = Number(m[1]); end = m[2] === '' ? size - 1 : Math.min(Number(m[2]), size - 1);
  }
  if (start >= size || start > end) return 'invalid';
  return { start, end };
}

/** Fixed-window failure counter per key (pairing-PIN brute-force protection). */
class RateLimiter {
  constructor(max = 5, windowMs = 10 * 60 * 1000, now = Date.now) {
    this.max = max; this.windowMs = windowMs; this.now = now; this.map = new Map();
  }
  blocked(key) {
    const e = this.map.get(key);
    if (!e) return false;
    if (this.now() - e.first > this.windowMs) { this.map.delete(key); return false; }
    return e.count >= this.max;
  }
  fail(key) {
    const e = this.map.get(key);
    if (!e || this.now() - e.first > this.windowMs) this.map.set(key, { first: this.now(), count: 1 });
    else e.count++;
  }
  reset(key) { this.map.delete(key); }
}

function safeEqual(a, b) {
  const x = Buffer.from(String(a)), y = Buffer.from(String(b));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

function parseCookies(h) {
  const out = {};
  String(h || '').split(';').forEach((p) => {
    const i = p.indexOf('=');
    if (i > 0) out[p.slice(0, i).trim()] = p.slice(i + 1).trim();
  });
  return out;
}

function parseArgs(argv) {
  const o = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (!a.startsWith('--')) continue;
    const [k, v] = a.slice(2).split('=');
    if (v !== undefined) o[k] = v;
    else if (argv[i + 1] && !argv[i + 1].startsWith('--')) o[k] = argv[++i];
    else o[k] = true;
  }
  return o;
}

module.exports = { isLocalAddress, lanAddresses, sha256File, formatBytes, escapeHtml, parseRange, RateLimiter, safeEqual, parseCookies, parseArgs };
