# ShieldLock: permissions

ShieldLock asks for **no INTERNET permission**, so the app itself cannot send data over the network. Every runtime permission is **optional** and is requested only when you turn on the feature that needs it. If you refuse, that feature stays off and everything else keeps working.

## Normal (install-time) permissions

| Permission | Why it is needed |
|---|---|
| `QUERY_ALL_PACKAGES` | Lists your installed apps so you can choose which to lock, and shows the permission-risk list. App lockers are an accepted use case under Play policy, but Play still requires a declaration. |
| `RECEIVE_BOOT_COMPLETED` | Restores protection and the daily checkup after a reboot. |
| `USE_BIOMETRIC` | Optional fingerprint/face unlock through `BiometricPrompt`. |
| `VIBRATE` | Haptic feedback on the keypad. |
| `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Network checks in the scanner (open Wi-Fi, VPN, private DNS) and the trusted Wi-Fi rule. |

## Runtime permissions (all opt-in)

| Permission | Feature | When it is requested |
|---|---|---|
| `POST_NOTIFICATIONS` (Android 13+) | Alerts for new apps, intruders and the checkup | Onboarding permissions step, or the first time a feature that notifies is turned on |
| `CAMERA` | Intruder photo (front camera, **only after failed unlocks**, never in the background, never silently started at any other time) | Intruder screen toggle, which is off by default |
| `SEND_SMS` | Emergency or SIM-change alert to **your own trusted contacts**, which you add yourself | Anti-theft screen toggle, off by default |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Optionally adds your last known location to that emergency SMS. Android also needs it to read the Wi-Fi SSID for trusted Wi-Fi | Anti-theft or Automation toggle, off by default, with an explanation shown first |

## Special access (granted by you in system Settings)

| Access | Why it is needed | What happens without it |
|---|---|---|
| Accessibility service | Detects which app comes to the foreground so the lock screen can be shown. It only reads window-state-change events (package name). It does **not** read screen content, type text or perform gestures. | App locking does not work. The dashboard shows this. |
| Usage access (`PACKAGE_USAGE_STATS`) | Fallback foreground detection and "recently used" suggestions | Suggestions are less accurate |
| Device admin (optional) | Lets the app lock the screen on emergency, and adds an uninstall barrier: you must first turn admin off in Settings, which requires your PIN in the app. | The emergency lock-screen and uninstall barrier are unavailable. **You can always remove the app**: turn admin off in Settings, then uninstall. Safe mode also works. |
| Device owner (only via `adb`, for advanced users) | Can block uninstall and Safe Mode | Not used unless you set it up yourself. Release is a single button in the app. |

## What ShieldLock never does

- It never turns on the camera, microphone or location without a visible toggle that you switched on.
- It never shares a location remotely. The only outgoing channel is an SMS to contacts you added yourself, triggered by you or by an automation rule you enabled.
- It never uses accessibility to read or change other apps' content.
- It never hides itself from the launcher or the app list.
