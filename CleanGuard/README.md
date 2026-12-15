# CleanGuard: offline security scan + cleaner for Android

Features: app risk scan (sideloaded apps, SMS/accessibility/device-admin/overlay permissions, debuggable/old apps), file & APK scan (signature-mismatch "fake update" check, optional SHA-256 blocklist, EICAR test file), junk cleaner (temp/log/thumbnail files, empty files and folders, leftover installers, own cache), duplicate finder, large-file finder, app manager (size, source, uninstall), device security check (screen lock, USB debugging, patch level, accessibility services, device admins), storage overview, full scan with a safety score and a shareable report.

**Honest limits:** no internet permission and no virus-signature database, so it is not a replacement for a real antivirus. It flags risky behaviour and matches hashes you provide in `Download/cleanguard-hashes.txt`. Keep Google Play Protect on.

Install: download `cleanguard-latest.apk`, allow "Install unknown apps", install, grant "All files access" when asked.

Build: `apt install aapt apksigner zipalign dalvik-exchange` then `./build.sh` (needs a JDK 17+). The debug signing key is created outside the repo.

## v1.1: no reinstall needed for new threat data

- **Auto-updating threat definitions:** SHA-256 hash lists are downloaded automatically (on app start and about once a day on Wi-Fi) from GitHub (`feeds/hashes.txt` in this folder; edit it on GitHub and every phone picks it up), abuse.ch MalwareBazaar, and any https list you add in Settings. Installed apps and APK files are matched against them.
- **VirusTotal lookup (optional):** add your own free API key; only the file hash is sent.
- **Link checker** (offline phishing heuristics), **permission manager**, **unused apps** (needs Usage access), **RAM view**, **app update check** (`latest.json`).
- Works on Android 6+ (minSdk 23); layout is dp-based, respects system bars/notches and uses a centred column on tablets/landscape.
- Internet is used only for downloading lists/update info over https. No files or personal data are uploaded.
- The MalwareBazaar source is a public feed that may change or rate-limit; failures are shown per source in Threat definitions.

## v1.2

Quarantine (move flagged files into the app instead of deleting; restore or delete later), scan history, old-downloads cleaner (90+ days), app details with APK and signer SHA-256, battery and phone-health card, and extra device checks (root/custom ROM signs, VPN/Wi-Fi/mobile data, proxy, Private DNS).

## v1.3

Share-to-CleanGuard link check (share a link from WhatsApp/SMS/browser straight into the checker), new-app alert on open (flags risky apps installed since your last visit), weekly background scan with a notification only when something risky is found (Settings), "I trust this app" ignore list, check a single file by picking it (SHA-256 vs threat lists, EICAR, optional VirusTotal), and save/share a full text report.

## v2.0: new design, boost, protection

- **New UI:** animated safety-score ring, bottom navigation (Home / Protect / Clean / More), gradient tool tiles, back arrow header.
- **Boost RAM:** asks Android to stop background processes of your apps and shows free RAM before/after. Android restarts some apps, so the gain is temporary.
- **Chat media cleaner** (WhatsApp, WhatsApp Business, Telegram), **storage map** by file type.
- **Protect CleanGuard itself:** optional PIN lock (salted SHA-256, 5 tries then growing lock-out), hide-in-recents / block screenshots, https-only network, custom feed URLs cannot point at local/private addresses, deletes only real files inside shared storage (symlink-safe), App integrity screen (signing certificate + APK SHA-256).
- **Faster app scan:** APK hashing runs on 4 threads.
- Tests: `cd tests && mvn test` (Robolectric smoke test that opens every screen).

Limits: no real-time protection (Android does not let ordinary apps watch installs/files in the background), and no virus-signature engine.

## v2.1.0
- 5 themes (Dark, AMOLED, Light, Ocean, Sunset) in Settings / Appearance
- Wi-Fi safety: open, WEP, WPA and fake-twin hints (needs Location permission, nothing leaves the phone)
- Clipboard guard: spots OTPs, card numbers, links and password-like text; one-tap clear
- Tracker detector: lists apps containing known ad/analytics SDKs
- Launcher shortcuts: long-press the icon for "Boost RAM" and "Scan now"
