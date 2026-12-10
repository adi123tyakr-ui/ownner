# ShieldLock: performance

These are measured values, unless marked *not measured*.

| Item | Value | How it was measured |
|---|---|---|
| Debug APK size | about 213 KB | `ls -l build-output/app-debug.apk` |
| Classes / method IDs | 434 / 2,419 (single dex, far below the 64K limit) | `dexdump` |
| Third-party libraries | none (no AndroidX, no Play Services) | manifest and dex review |
| PBKDF2-SHA256 with 120,000 iterations (PIN hash or verify) | about 44 ms | JVM on a 2.1 GHz Xeon. Expect roughly 150–400 ms on a mid-range phone. It runs off the UI thread. |
| AES-256-GCM vault stream encryption | about 51 MB/s (50 MB in 0.98 s) | same JVM benchmark. Phones are slower but have hardware AES. |
| Backup key derivation | PBKDF2 with 310,000 iterations, only on export or restore | design |

## Design choices that affect battery and memory

- The accessibility service only subscribes to `TYPE_WINDOW_STATE_CHANGED` and ignores everything else. Each event is a HashSet lookup.
- The installed-app list is cached for 60 s. Icons load lazily.
- Vault thumbnails are decoded with `inSampleSize` sampling, so full-resolution bitmaps are never held in memory.
- Vault files are streamed in chunks (SLV2 format), so large videos are never loaded into RAM.
- The daily checkup uses `JobScheduler` with `setRequiresBatteryNotLow(true)`. There is no wake lock, polling loop or persistent foreground service.
- The event log is capped and pruned.

## Not measured

The following can only be measured on a real device: cold-start time, memory usage, battery drain over a day, and lock-screen latency after switching apps. No device or emulator was available in the build environment. To measure them yourself, use `adb shell am start -W`, `adb shell dumpsys meminfo com.shieldlock.app` and `adb shell dumpsys batterystats`.
