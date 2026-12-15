# CleanGuard: offline security scan + cleaner for Android

Features: app risk scan (sideloaded apps, SMS/accessibility/device-admin/overlay permissions, debuggable/old apps), file & APK scan (signature-mismatch "fake update" check, optional SHA-256 blocklist, EICAR test file), junk cleaner (temp/log/thumbnail files, empty files and folders, leftover installers, own cache), duplicate finder, large-file finder, app manager (size, source, uninstall), device security check (screen lock, USB debugging, patch level, accessibility services, device admins), storage overview, full scan with a safety score and a shareable report.

**Honest limits:** no internet permission and no virus-signature database, so it is not a replacement for a real antivirus. It flags risky behaviour and matches hashes you provide in `Download/cleanguard-hashes.txt`. Keep Google Play Protect on.

Install: download `cleanguard-v1.0.0.apk`, allow "Install unknown apps", install, grant "All files access" when asked.

Build: `apt install aapt apksigner zipalign dalvik-exchange` then `./build.sh` (needs a JDK 17+). The debug signing key is created outside the repo.
