# ShieldLock — App Lock & Mobile Security for Android

ShieldLock locks your apps, keeps private files in an encrypted vault, and gives you emergency, anti-theft and device-security tools. It works offline: the app has **no internet permission**.

> **About the "existing project":** this repository did not contain an Android App Lock project. Its branches hold `compress.py` + images (`main`), WordPress SEO backups, and an unrelated RAM-cleaner app ("RamGuard"). Nothing was deleted or changed there. ShieldLock was built new in `AppLock/`. See [docs/AUDIT_AND_FEATURES.md](docs/AUDIT_AND_FEATURES.md).

| Dashboard | App lock | Vault | Emergency | Scanner |
|---|---|---|---|---|
| ![](docs/images/app/06-dashboard.png) | ![](docs/images/app/60-app-lock.png) | ![](docs/images/app/40-vault.png) | ![](docs/images/app/23-emergency.png) | ![](docs/images/app/45-scan-result.png) |

*These screenshots come from the automated UI test. It runs the real app code on Robolectric's Android 14 runtime. They are not mock-ups.*

---

## Quick start

```bash
cd AppLock
npm install            # once: installs the QR-code library for the download server
npm run build:apk      # builds build-output/app-debug.apk (+ build-info.json, SHA256SUMS.txt)
npm run server         # shares the APK on your Wi-Fi
```

After that, open the printed address on your phone (for example `http://192.168.1.23:8080/`) and tap **Download**.

| Command | What it does |
|---|---|
| `npm run build:apk` | Debug APK, built without Gradle (aapt, javac, dx/d8, zipalign, apksigner) |
| `npm run build:release` | Debug APK, plus a release APK **only if** the signing environment variables are set (see below) |
| `npm run server` / `npm run serve:apk` | Local Wi-Fi download server on port 8080 |
| `npm run serve:pin` | Same server, but the phone must enter a 6-digit pairing PIN shown in the terminal |
| `npm run server -- --port 8090` | Use another port (`PORT=8090` also works) |
| `npm run server:stop` | Stop the running server (Ctrl+C in its terminal also works) |
| `npm test` | Download-server tests |
| `npm run test:android` | JVM + Robolectric tests of the app (crypto, auth, vault, backup, every screen) |
| `./gradlew assembleDebug` | Standard Android Studio / Gradle build (needs the Android SDK) |

---

## Install on your phone over Wi-Fi

1. Connect the **computer and the phone to the same Wi-Fi**. Mobile data or a guest network won't work.
2. On the computer, run `npm run server`. The terminal shows a URL and a QR code.
3. On the phone, scan the QR code with the camera, or type the URL into Chrome.
4. Tap **Download debug APK**. If Chrome warns you, choose **Download anyway**.
5. Open the file. When Android asks, allow **Install unknown apps** for Chrome or Files, then tap **Install**.
6. Open ShieldLock: choose a PIN, pattern or password, then save the recovery code.
7. Turn on the **App-lock service** (accessibility) when asked. Without it, locked apps are not protected.
8. When you're done, stop the server with **Ctrl+C** or `npm run server:stop`. The server also stops by itself after 60 idle minutes (`--idle 0` turns that off).

To check the file, compare the SHA-256 on the page with `build-output/SHA256SUMS.txt`. The app's **About** screen shows the installed APK's SHA-256 too.

### Download server security

- It listens on `0.0.0.0:<port>` but **refuses every client outside private or loopback address ranges** (`10/8`, `172.16/12`, `192.168/16`, `127/8`, link-local, `fc00::/7`).
- It never sets up port forwarding, UPnP or tunnels, and never contacts the internet.
- It serves exactly five routes: the page, `/download/app-debug.apk` and `/download/app-release.apk` (from a fixed allow-list), `/qr.svg`, `/status.json` and `/pair`. URL paths are never mapped to the file system, so path traversal can't work. Source code, keys, `.env` and every other file are unreachable. This is tested.
- It rejects unknown `Host` headers (protection against DNS rebinding). It sends a strict Content-Security-Policy, `nosniff`, `no-referrer` and `X-Frame-Options: DENY`.
- With the optional pairing PIN, downloads need a session cookie (`HttpOnly`, `SameSite=Strict`). Wrong PINs are limited to 5 per 10 minutes per device.
- The APK uses MIME type `application/vnd.android.package-archive`, and interrupted downloads can resume (HTTP range requests).

### Troubleshooting

| Problem | Fix |
|---|---|
| The phone can't open the page | Use the same Wi-Fi on both. Some routers or guest networks have *client/AP isolation*: turn it off or use another network. |
| Still can't connect | Allow Node.js through the computer's firewall for **private** networks (Windows: *Allow an app through firewall*; macOS: *System Settings → Network → Firewall*). Or try `--port 8090`. |
| "No local network address found" | The computer isn't on Wi-Fi or Ethernet. Connect it, then restart the server. |
| "Port 8080 is already in use" | `npm run server -- --port 8090` |
| "App not installed" | Free up storage, or uninstall an older ShieldLock that was signed with a different key. Make an encrypted backup first. |
| Play Protect blocks the install | Choose *More details → Install anyway*. Check the SHA-256 first. |
| `npm run build:apk` says a tool is missing | Linux: `sudo apt install aapt apksigner zipalign dalvik-exchange openjdk-17-jdk`. Or build with Android Studio / `./gradlew assembleDebug`. |

---

## Building

### A. Command-line build (`tools/build-apk.sh`)

This build needs no Gradle and no Android Studio. It uses `aapt`, `javac` (Java 8 bytecode), `d8` or `dx`, `zipalign` and `apksigner`. The Android API jar comes from `$ANDROID_JAR`. If that isn't set, the script downloads the Android 14 platform classes once from Maven Central. The script:

- creates a **debug** signing key outside the repository (`~/.android/shieldlock-debug.keystore`, standard public debug passwords)
- writes the APK's signing-certificate fingerprint into `BuildInfo` (in the build folder, never in the sources). The app uses it to detect repackaging.
- writes `build-output/app-debug.apk`, `build-info.json` and `SHA256SUMS.txt`

### B. Gradle / Android Studio

Open `AppLock/` in Android Studio, or run `./gradlew assembleDebug`. This needs the Android SDK and Google's Maven repository. The GitHub Actions workflow `.github/workflows/shieldlock-android.yml` runs this build, lint, the command-line build and all tests on every push.

### Release signing

Release builds are signed **only** from environment variables. No key, password or keystore is ever stored in the repository, and `.gitignore` blocks `*.jks`, `*.keystore` and `.env`:

```bash
export SHIELDLOCK_KEYSTORE=/secure/path/release.jks
export SHIELDLOCK_KEYSTORE_PASSWORD=...   SHIELDLOCK_KEY_ALIAS=...   SHIELDLOCK_KEY_PASSWORD=...
npm run build:release          # or ./gradlew assembleRelease
```

If they aren't set, the release build is skipped and a message explains why. No release APK was produced in this delivery, because no signing key was provided.

---

## What's inside

| Area | Highlights |
|---|---|
| **App lock** | PIN, pattern (optionally invisible) or password. Fingerprint/face through Android's BiometricPrompt. Random keypad. Lock single apps or all apps, with search, categories, a "new" filter and bulk select. Smart suggestions. Relock on exit, after a delay or on screen-off. Schedules, trusted apps, trusted Wi-Fi, profiles. Alert when a new app is installed. |
| **Credentials** | Salted PBKDF2-SHA256 hashes only. Cooldown that grows after 4 wrong attempts and survives restarts and clock changes. One-time recovery code. Separate vault PIN. Decoy PIN. Emergency and recovery PINs. |
| **Vault** | Photos, videos, documents and files encrypted with AES-256-GCM and keys in the Android Keystore. Notes. Password manager with a generator, weak/reused-password audit and a self-clearing clipboard. Auto-lock. One-time sharing links. A separate decoy space. |
| **Emergency** | Panic button, Quick Settings tile, home-screen widget, temporary mode, emergency PIN, automatic emergency mode after N wrong attempts, privacy mode, history. |
| **Intruders** | Failed-attempt counter and timeline. Optional single intruder photo: off by default, needs camera permission, and a notice is shown. Break-in alerts. |
| **Anti-theft** | Lost-device mode with an owner message on every lock screen. SIM-change alerts. Trusted contacts with optional SMS alerts (off by default). Guidance for Google Find My Device. |
| **Anti-tamper** | Device admin, a confirmation step on uninstall/deactivate screens, alerts when protection or permissions are turned off, signature, debugger, root and emulator checks, daily checkup, real uninstall block on device-owner (managed) phones only. |
| **Security tools** | Permission risk analyzer (not an antivirus), APK signature/hash viewer, root, USB-debugging, patch-level and network checks, security score, rule-based "smart assistant", 7-day chart, timeline, encrypted backup and restore. |
| **UI** | Deep-navy / black / blue / purple design. Dark, light, AMOLED and system themes. 5 accent colours. Larger-text and reduced-motion options. Screenshot blocking. |

The full status list, including what isn't possible on Android and why, is in **[docs/AUDIT_AND_FEATURES.md](docs/AUDIT_AND_FEATURES.md)**.

## Reports

- [Audit & feature implementation report](docs/AUDIT_AND_FEATURES.md)
- [Security audit (OWASP MASVS)](docs/SECURITY_AUDIT.md)
- [Permissions report](docs/PERMISSIONS.md)
- [UI/UX report](docs/UI_UX_REPORT.md)
- [Performance report](docs/PERFORMANCE.md)
- [Test results](docs/TEST_RESULTS.md)

## Honest limitations

No app can promise 100% protection. App locking depends on the accessibility service. The owner can always uninstall apps on a normal phone. A rooted device can bypass app-level protection. The scanner reviews settings and permissions, but it **is not an antivirus**. Remote lock and locate use Google Find My Device. The app has only been tested on Robolectric's Android runtime. It has **not yet been tested on a physical phone or emulator**: see [docs/TEST_RESULTS.md](docs/TEST_RESULTS.md).
