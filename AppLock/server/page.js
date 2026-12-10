'use strict';
// HTML for the local download page. Everything is inline (no external fonts/CDNs): the page
// works on a Wi-Fi network without internet access.

const { escapeHtml: e, formatBytes } = require('./lib');

const SHIELD = `<svg viewBox="0 0 64 64" width="56" height="56" aria-hidden="true"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#2563EB"/><stop offset="1" stop-color="#7C3AED"/></linearGradient></defs><path d="M32 4 8 13v17c0 15 10 26 24 30 14-4 24-15 24-30V13Z" fill="url(#g)"/><path d="m21 32 8 8 15-16" fill="none" stroke="#fff" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/></svg>`;

const CSS = `
:root{--bg:#05070D;--navy:#070D1D;--card:rgba(255,255,255,.06);--stroke:rgba(255,255,255,.12);--text:#F1F5FF;--dim:#A8B3CF;--faint:#6B7896;--blue:#2563EB;--purple:#7C3AED;--green:#22C55E;--red:#EF4444;--amber:#F59E0B}
@media (prefers-color-scheme: light){:root{--bg:#EEF2FB;--navy:#F7F9FF;--card:#FFFFFF;--stroke:#DCE3F2;--text:#0B1220;--dim:#46536E;--faint:#7A869F}}
*{box-sizing:border-box}html{-webkit-text-size-adjust:100%}
body{margin:0;font:16px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:var(--text);background:radial-gradient(1200px 600px at 20% -10%,rgba(37,99,235,.35),transparent 60%),radial-gradient(900px 500px at 110% 10%,rgba(124,58,237,.30),transparent 60%),var(--bg);min-height:100vh}
main{max-width:560px;margin:0 auto;padding:24px 16px 48px}
.card{background:var(--card);border:1px solid var(--stroke);border-radius:22px;padding:20px;margin:14px 0;backdrop-filter:blur(14px);-webkit-backdrop-filter:blur(14px)}
.hero{display:flex;gap:14px;align-items:center}
h1{font-size:26px;margin:0;line-height:1.15}h2{font-size:17px;margin:0 0 10px}
.sub{color:var(--dim);margin:2px 0 0;font-size:14px}
.pills{display:flex;flex-wrap:wrap;gap:8px;margin-top:14px}
.pill{font-size:12px;font-weight:600;padding:5px 10px;border-radius:999px;border:1px solid var(--stroke);color:var(--dim)}
.pill.ok{color:var(--green);border-color:rgba(34,197,94,.4)}.pill.warn{color:var(--amber);border-color:rgba(245,158,11,.45)}
.status{display:flex;align-items:center;gap:8px;font-size:14px;color:var(--dim)}
.dot{width:10px;height:10px;border-radius:50%;background:var(--green);box-shadow:0 0 0 0 rgba(34,197,94,.6);animation:p 2s infinite}
.dot.off{background:var(--red);animation:none}
@keyframes p{0%{box-shadow:0 0 0 0 rgba(34,197,94,.55)}70%{box-shadow:0 0 0 10px rgba(34,197,94,0)}100%{box-shadow:0 0 0 0 rgba(34,197,94,0)}}
@media (prefers-reduced-motion: reduce){.dot{animation:none}}
.btn{display:flex;align-items:center;justify-content:center;gap:10px;width:100%;min-height:56px;border:0;border-radius:16px;font:600 17px system-ui,sans-serif;color:#fff;text-decoration:none;background:linear-gradient(135deg,var(--blue),var(--purple));box-shadow:0 10px 30px rgba(37,99,235,.35);cursor:pointer;margin-top:12px}
.btn:focus-visible{outline:3px solid #93C5FD;outline-offset:3px}
.btn.secondary{background:transparent;border:1px solid var(--stroke);color:var(--text);box-shadow:none}
dl{display:grid;grid-template-columns:auto 1fr;gap:8px 14px;margin:0;font-size:14px}dt{color:var(--faint)}dd{margin:0;word-break:break-word}
.mono{font:12px/1.5 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;word-break:break-all;user-select:all;-webkit-user-select:all;background:rgba(127,127,127,.12);padding:8px 10px;border-radius:10px;margin-top:4px}
ol,ul{padding-left:20px;margin:6px 0;color:var(--dim);font-size:14px}li{margin:6px 0}
.qr{display:flex;gap:16px;align-items:center}.qr .code{background:#fff;border-radius:14px;padding:8px;flex:0 0 auto;width:156px;height:156px}.qr .code svg{width:140px;height:140px;display:block}
.small{font-size:13px;color:var(--faint)}
input{width:100%;min-height:52px;font:600 22px ui-monospace,monospace;letter-spacing:.3em;text-align:center;border-radius:14px;border:1px solid var(--stroke);background:rgba(127,127,127,.1);color:var(--text)}
.err{color:var(--red);font-size:14px;margin-top:8px}
details summary{cursor:pointer;font-weight:600}
footer{text-align:center;color:var(--faint);font-size:12px;margin-top:20px}
`;

function layout(title, body, nonce) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="color-scheme" content="dark light"><meta name="robots" content="noindex,nofollow">
<title>${e(title)}</title><style>${CSS}</style></head><body><main>${body}</main>
<script nonce="${nonce}">
(function(){var d=document.getElementById('dot'),t=document.getElementById('st');if(!d)return;
function ok(v){d.className=v?'dot':'dot off';t.textContent=v?'Server online · same Wi-Fi only':'Server stopped — restart it on the computer';}
setInterval(function(){fetch('/status.json',{cache:'no-store'}).then(function(r){ok(r.ok)}).catch(function(){ok(false)})},5000);})();
</script></body></html>`;
}

function pinPage({ name, error, nonce, blocked }) {
  return layout(`${name} · Enter pairing PIN`, `
<div class="card hero">${SHIELD}<div><h1>${e(name)}</h1><p class="sub">Local download · pairing required</p></div></div>
<div class="card"><h2>Enter the pairing PIN</h2>
<p class="sub">The 6-digit PIN is shown in the terminal on the computer running this server.</p>
<form method="post" action="/pair" autocomplete="off">
<input name="pin" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" required aria-label="Pairing PIN" ${blocked ? 'disabled' : 'autofocus'}>
${error ? `<div class="err" role="alert">${e(error)}</div>` : ''}
<button class="btn" type="submit" ${blocked ? 'disabled' : ''}>Continue</button></form></div>
<div class="card"><div class="status"><span id="dot" class="dot"></span><span id="st">Server online · same Wi-Fi only</span></div></div>`, nonce);
}

function downloadPage({ name, info, apks, url, qrSvg, nonce, pairing }) {
  const apkCards = apks.map((a) => `
<a class="btn${a.buildType === 'debug' && apks.length > 1 ? ' secondary' : ''}" href="/download/${e(a.file)}" download="${e(a.downloadName)}">
<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12m0 0-5-5m5 5 5-5M4 21h16"/></svg>
Download ${e(a.buildType === 'release' ? 'APK' : 'debug APK')} · ${e(formatBytes(a.size))}</a>`).join('');

  const details = apks.map((a) => `
<div class="card"><h2>${e(a.file)}</h2><dl>
<dt>Version</dt><dd>${e(info.versionName)} (${e(info.versionCode)})</dd>
<dt>Build type</dt><dd>${e(a.buildType)}${a.buildType === 'debug' ? ' — signed with a local debug key' : ''}</dd>
<dt>Size</dt><dd>${e(formatBytes(a.size))} (${a.size.toLocaleString('en-US')} bytes)</dd>
<dt>Built</dt><dd>${e(info.buildTime || 'unknown')}</dd>
<dt>Android</dt><dd>${e(String(info.minSdk))}+ (Android 8.0 or newer)</dd></dl>
<div class="small" style="margin-top:12px">SHA-256 of the APK</div><div class="mono">${e(a.sha256)}</div>
${a.signingCertSha256 ? `<div class="small" style="margin-top:10px">Signing certificate SHA-256</div><div class="mono">${e(a.signingCertSha256)}</div>` : ''}
</div>`).join('');

  return layout(`${name} ${info.versionName} · Download`, `
<div class="card">
<div class="hero">${SHIELD}<div><h1>${e(name)}</h1><p class="sub">App lock &amp; mobile security for Android</p></div></div>
<div class="pills"><span class="pill">v${e(info.versionName)}</span><span class="pill ${apks.some((a) => a.buildType === 'release') ? 'ok' : 'warn'}">${apks.some((a) => a.buildType === 'release') ? 'Release build' : 'Debug build'}</span><span class="pill">Android ${e(String(info.minSdk))}+</span>${pairing ? '<span class="pill ok">Paired</span>' : ''}</div>
${apkCards}
<div class="status" style="margin-top:14px"><span id="dot" class="dot"></span><span id="st">Server online · same Wi-Fi only</span></div>
</div>

<div class="card"><h2>Install on your phone</h2><ol>
<li>Tap <b>Download</b>. If Chrome warns that the file can harm your device, choose <b>Download anyway</b> (this APK is not from the Play Store).</li>
<li>Open the downloaded file from the notification or the <b>Files / Downloads</b> app.</li>
<li>When asked, allow <b>Install unknown apps</b> for your browser or Files app, then go back and tap <b>Install</b>.</li>
<li>Open <b>ShieldLock</b> and follow the setup. You can turn <i>Install unknown apps</i> off again afterwards.</li>
</ol>
<p class="small">Updating: install the new APK over the old one. If Android says the app conflicts with an existing package, the new APK was signed with a different key — export an encrypted backup, uninstall, install, then restore.</p></div>

${details}

<div class="card"><h2>Open on another phone</h2>
<div class="qr"><div class="code" role="img" aria-label="QR code for ${e(url)}">${qrSvg}</div>
<div><p class="sub" style="margin-top:0">Scan with the phone's camera. The phone must be on the <b>same Wi-Fi</b>.</p><div class="mono">${e(url)}</div></div></div></div>

<div class="card"><details><summary>Troubleshooting</summary><ul>
<li><b>Page doesn't open:</b> phone and computer must be on the same Wi-Fi (not mobile data, not a guest network with "client isolation").</li>
<li><b>Still blocked:</b> allow Node.js through the computer's firewall for <i>private</i> networks only, or try another port: <code>npm run server -- --port 8090</code>.</li>
<li><b>"App not installed":</b> free some storage, or uninstall an older ShieldLock signed with a different key.</li>
<li><b>Blocked by Play Protect:</b> choose <i>More details → Install anyway</i>. Verify the SHA-256 above first.</li>
<li><b>Download stuck:</b> keep the screen on; the server supports resuming (HTTP range requests).</li>
</ul></details></div>

<div class="card"><h2>Safety</h2><ul>
<li>This server answers only devices on your local network and serves only this page and the APK file(s).</li>
<li>Compare the SHA-256 on this page with <code>build-output/SHA256SUMS.txt</code> on the computer.</li>
<li>Stop the server when you're done: press <b>Ctrl+C</b> in its terminal, or run <code>npm run server:stop</code>.</li>
</ul></div>
<footer>Served from your computer on the local network · nothing is uploaded to the internet</footer>`, nonce);
}

function noApkPage(nonce) {
  return layout('ShieldLock · APK not built', `
<div class="card hero">${SHIELD}<div><h1>ShieldLock</h1><p class="sub">No APK has been built yet.</p></div></div>
<div class="card"><p class="sub">On the computer, run <code>npm run build:apk</code>, then reload this page.</p></div>`, nonce);
}

module.exports = { pinPage, downloadPage, noApkPage };
