# AirDrive: phone file server

Turns an Android phone (6.0+) into a password-protected file server for its own Wi-Fi or hotspot.
Open the link shown in the app from any browser (laptop, TV, another phone). No app is needed on the other device.

**Download:** [airdrive-latest.apk](airdrive-latest.apk)

## Features
- Browse all storage, or only Download / DCIM / Pictures / Documents / Music / Movies
- Download files, or a whole folder as ZIP
- Photo viewer, video and audio streaming with seek (HTTP Range)
- Upload many files at once with progress, drag and drop, no overwrite (adds " (1)")
- New folder, rename, delete (goes to a Trash folder; delete again inside Trash to purge)
- Search across the shared folder
- One-time share links: a single download, expire after 10 minutes, no password needed
- Runs in the background (foreground service with a Stop button), keeps Wi-Fi awake
- Auto-stop timer (15, 30, 60 or 120 minutes, or never)
- Live stats: devices logged in, data sent and received; activity log
- Works on Wi-Fi, hotspot and USB tethering; shows a link for each

## Security
- New random 8-character password every start; "New password" logs everyone out
- 5 wrong passwords from one device locks it out for 5 minutes
- Only local-network clients (private, link-local and loopback addresses) are accepted
- Session cookie is random, HttpOnly, SameSite=Strict, tied to the device's IP, 1-hour idle timeout
- CSRF token on every change, plus Origin check
- DNS-rebinding guard: the Host header must be an IP address
- Path jail: `..`, absolute paths, NUL bytes and symlinks cannot leave the shared folder
- Read-only by default; changes must be switched on in the app
- HTML, SVG and scripts are never served as active content; strict CSP with a per-page nonce
- Header size limit, chunked bodies refused, a cap on concurrent connections
- App screen blocks screenshots and screen recording (protects the password)
- "Kick all devices" button

**Limit:** traffic is plain HTTP (no TLS), so someone on the same network could read it.
Use it on your own Wi-Fi or your own hotspot, not on public Wi-Fi.

## Build and test
```
./build.sh                                    # build/airdrive.apk
javac -d /tmp/t src/com/airdrive/app/FileServer.java tests/ServerTest.java && java -cp /tmp/t ServerTest
cd tests/android && mvn -q test               # Robolectric smoke test (run ./build.sh first)
```
