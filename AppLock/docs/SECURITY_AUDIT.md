# Security Audit — ShieldLock 2.0.0

Scope: the app source in `app/src/main`, the build script and the local download server. Method: design review against the **OWASP MASVS v2** control groups, plus automated tests (see [TEST_RESULTS.md](TEST_RESULTS.md)). This is a self-audit by the developer, **not** an independent penetration test. No app can be "100% unhackable", and this report does not claim it is.

## Threat model

| Attacker | Goal | Main defences |
|---|---|---|
| Someone holding the unlocked phone (friend, family, thief) | Open locked apps, see vault files | Lock screen over protected apps, vault PIN, cooldowns, intruder log/photo, emergency and decoy PINs |
| Same person, with time | Remove ShieldLock | Guard on uninstall/deactivate screens, device admin, alerts, events (friction only, see limitations) |
| Thief with a powered-off or reset phone | Read the vault | Files encrypted with Keystore keys that never leave the device; a factory reset destroys the keys |
| Malicious app on the same phone | Read ShieldLock data | App sandbox, no exported components holding data, provider not exported, one-time share tokens |
| Network attacker | Intercept data | The app has no INTERNET permission. The download server is LAN-only and serves no secrets. |
| Repackager | Ship a modified APK | Signing-certificate pinning baked in at build time, tamper alert, SHA-256 on the download page and in the app |

## MASVS mapping

### MASVS-STORAGE
- **All app data is encrypted at rest**: settings, credentials metadata, event log, vault index, notes, passwords. `SecureStore` uses AES-256-GCM with per-store AAD, a key in the Android Keystore (StrongBox if available, otherwise TEE), and atomic writes. Tampered or undecryptable files are quarantined, never trusted (tested).
- Vault files use streaming encryption: a fresh 256-bit data key per file, wrapped by a Keystore key, and 64 KB chunks with AAD carrying the chunk index and a last-chunk flag. Truncation, reordering, appended data and bit flips are all detected (tested).
- **Credentials are never stored in plaintext**: PBKDF2-HMAC-SHA256, 120,000 iterations, 16-byte random salt, constant-time comparison. Inputs are `char[]` and wiped after use.
- `allowBackup=false` and data-extraction rules exclude everything. The only way out is the user's password-encrypted backup (PBKDF2 310,000 iterations + AES-GCM; wrong password rejected, entries allow-listed, so zip-slip is impossible).
- Clipboard: copied passwords are flagged `EXTRA_IS_SENSITIVE` and cleared automatically.
- Logs: the app never writes credentials or vault content to Logcat. The event log is itself encrypted.
- Residual risk: video playback needs a seekable file, so the video is decrypted into app-private cache. The file is deleted when you leave the viewer, lock the vault or restart the app.

### MASVS-CRYPTO
- Only standard primitives: AES-256-GCM (random 96-bit IV from the provider), PBKDF2-HMAC-SHA256, SHA-256, `SecureRandom`. No custom crypto and **no hard-coded keys**.
- Keystore keys are non-exportable and have `setRandomizedEncryptionRequired(true)`.
- Note: the keys are not bound to user authentication (`setUserAuthenticationRequired` is false). ShieldLock must decrypt its settings in the background service, before any unlock. So code running as ShieldLock's UID (root or a debuggable build) could use the keys.

### MASVS-AUTH
- Brute force: 4 free attempts, then 30 s doubling up to 30 min per attempt. That allows at most about 50 guesses a day once the cap is reached: a random 6-digit PIN would take decades, a 4-digit one months. The UI recommends 6 digits or a password. The counter lives in the encrypted store, survives restarts, and **resists clock rollback**.
- Biometrics go only through the system `BiometricPrompt`. ShieldLock never sees biometric data. Biometrics are refused during a cooldown and in emergency mode.
- Sensitive changes (lock type, PINs, protection toggles, trusted Wi-Fi, device-owner policy, erase, clearing the timeline) require re-entering the main credential.
- The recovery code is one-time, stored only as a hash, and shares the cooldown.
- Session: leaving ShieldLock for more than 30 s, or turning the screen off, ends the session.

### MASVS-NETWORK
- The app has **no INTERNET permission**, so it makes no network connections. TLS and pinning don't apply.
- Download server (`server/`): refuses non-private source addresses, validates the Host header (DNS rebinding), uses fixed routes with no file-system mapping, sets strict CSP and security headers, supports an optional pairing PIN with rate limiting and `HttpOnly`/`SameSite=Strict` cookies, never port-forwards, and auto-stops when idle. It is plain HTTP because it runs on your own LAN. Integrity comes from the SHA-256 shown on the page and in `SHA256SUMS.txt`, and from APK signature verification.

### MASVS-PLATFORM
- Only three components are exported: the launcher activity, the device-admin receiver (protected by `BIND_DEVICE_ADMIN`) and the Quick Settings tile (protected by `BIND_QUICK_SETTINGS_TILE`). The accessibility service (`BIND_ACCESSIBILITY_SERVICE`), boot, widget and action receivers, `LockActivity` and the share provider are **not exported**. The system still reaches the ones it needs.
- `VaultShareProvider`: not exported, grants per URI, tokens are random, single-use and expire after 5 minutes, and content is streamed through a pipe.
- `FLAG_SECURE` on the lock screen (always) and the main UI (default on): no screenshots, screen recording or recents thumbnail.
- PendingIntents are `FLAG_IMMUTABLE`. The dynamic receiver uses the correct export flag on Android 13+.
- **Accessibility** is used only to detect which app is in the foreground and, if you opt in, to recognise ShieldLock's own uninstall/admin pages. It doesn't read or log text from other apps, doesn't perform gestures, and is explained with a prominent disclosure before the system screen opens.
- **Device admin** policies are limited to `watch-login` and `force-lock`. Deactivating is never blocked. It only shows a warning, and an alert follows.

### MASVS-CODE
- minSdk 26 and targetSdk 34. No third-party dependencies, so no vulnerable libraries.
- All inputs that reach the file system are validated: vault IDs are UUIDs matched by regex, the vault space is checked against an allow-list, and backup entry names match strict patterns.
- The release build is not debuggable. **The debug APK in `build-output/` is debuggable (normal for debug builds)**, which lets `adb run-as` access the app sandbox on a phone with USB debugging enabled. Use a release build for real-world protection.

### MASVS-RESILIENCE
- The signing certificate SHA-256 is compiled in by `build-apk.sh`. If it differs at runtime, a tamper event and an alert follow. Gradle builds fall back to trust-on-first-use.
- Debugger-attached and debuggable checks, root indicators (su binaries, test-keys, Magisk paths and similar), an emulator heuristic, and the installer source are all checked.
- These are **local** checks. A skilled attacker with root can patch them out. Play Integrity attestation would need a server and Google Play services, which this offline app does not use (not implemented, documented in the app).
- R8 obfuscation is off. Nothing secret is in the code, and obfuscation only slows analysis.

### MASVS-PRIVACY
- No accounts, analytics, ads or trackers. Nothing is uploaded.
- Every sensitive capability is **off by default and opt-in, with an explanation first**: camera (intruder photo), SMS alerts, location (trusted Wi-Fi name, or location in alert SMS), usage access.
- **The camera is never used secretly.** It captures one photo only while ShieldLock's own lock screen is showing after failed attempts. The lock screen says so, and Android shows its camera indicator.
- No remote commands exist, so nothing can be triggered remotely without the owner.

## Findings fixed during development
1. A vault share or backup could re-open a locked vault session. **Fixed** by adding space-explicit file access (`Vault.open(ctx, space, id)`).
2. A permission-removed event repeated daily. **Fixed**: the feature is turned off and logged once.
3. Recommendation titles described the passed state ("App-lock service running") on failing checks. **Fixed**: they now show the action.
4. Credential type names appeared in lower case ("Enter your pin"). **Fixed** with `Auth.typeName`.

## Residual risks and recommendations
| Risk | Severity | Recommendation |
|---|---|---|
| A locked app may flash for a moment before the lock overlay appears (accessibility events are asynchronous) | Medium | This is inherent to accessibility-based lockers. Keep the service enabled and exempt it from battery optimization. |
| Debug APK is debuggable | Medium (debug only) | Distribute release builds signed with your own key |
| Keystore keys not bound to user auth | Low–Medium | Acceptable trade-off for background operation. A future option: auth-bound key for the vault only. |
| Root defeats local checks | Inherent | Server-side Play Integrity, if a backend is ever added |
| No independent pentest yet | — | Run MobSF static analysis and a device-based dynamic test before a public release |
