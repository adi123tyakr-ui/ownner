# ShieldLock: test results

Run date: 2026-12-10. Environment: Linux container with JDK 17/21, Node 22 and Robolectric 4.14.1 (Android 14 runtime, SDK 34).

## Summary

| Suite | Command | Result |
|---|---|---|
| Android unit and UI (Robolectric) | `npm run test:android` (`mvn -B test` in `tests/`) | **26 tests, 0 failures** |
| Wi-Fi APK server | `npm test` | **8 tests, 8 passed** |
| APK build and signature | `npm run build:apk` | Builds. `apksigner verify` passes (v2 and v3 schemes) |
| Server end-to-end | real server plus headless Chromium (Pixel 7 emulation) | Page loads, the APK downloads, and the SHA-256 matches `SHA256SUMS.txt` |

## Android tests

| Class | Tests | Covers |
|---|---|---|
| `CryptoCoreTest` | 9 | Salted PBKDF2 hash/verify, AES-GCM round trip + tamper detection, chunked stream round trip at all sizes, stream truncation/reorder/wrong-key detection, password-key derivation, password generator, recovery-code format, strength meter, SHA-256 known vector |
| `PoliciesTest` | 6 | Cooldown growth and cap, PIN rules, schedule windows, relock decisions, permission-based risk rating, security score |
| `SecurityLayerTest` | 6 | Encrypted SecureStore with tamper quarantine. PIN lifecycle with cooldown, decoy and emergency PINs, one-time recovery code. Vault import, open, decoy isolation and wipe. Encrypted backup export, restore, and rejection of a wrong password. Lock profiles. Uses a fake AndroidKeyStore. |
| `UiSmokeTest` | 5 | Onboarding. Lock gate with correct and wrong PIN. 25 screens plus 4 vault screens all build (dark and light). Decoy PIN opens a separate space. The lock screen appears for a protected app. |

## Server tests

- LAN address detection
- Path traversal blocked
- Non-LAN client blocked (403)
- Unknown Host header blocked (421)
- Pairing PIN and rate limit
- Range requests and invalid ranges (416)
- Correct APK MIME type and checksum header

## OWASP MASVS reference

The mapping is in [SECURITY_AUDIT.md](SECURITY_AUDIT.md).

## NOT tested (needs a real device)

- Accessibility service catching real app launches on Android 8–15 and OEM skins (MIUI, One UI and others may kill background services)
- Biometric prompt, real hardware Keystore and StrongBox
- Intruder camera capture, sending SMS, reading location
- Device admin and device owner flows; behaviour after a reboot
- Play Integrity (not integrated, because the app has no network access by design)
- Download from a phone over real Wi-Fi: the build container has no private LAN interface. The same server code was tested over loopback.
- Gradle build. The CI workflow `.github/workflows/shieldlock-android.yml` runs `assembleDebug` on GitHub, but the container cannot reach Google Maven.
