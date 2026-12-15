# Jarvis X — local AI assistant for Android

Jarvis X is a privacy-first Android assistant. Its AI model runs **on the phone** through llama.cpp. It uses no paid APIs and has no cloud account.

* **Platform:** Android 10+ (minSdk 29, target 35), arm64 phones. Built for and aimed at Samsung Android 14.
* **Stack:** Kotlin, Jetpack Compose, Hilt, Room + SQLCipher, DataStore, WorkManager, Ktor (CIO) and llama.cpp (JNI/NDK).

## What is in the app

| Area | What it does |
|---|---|
| AI brain | Downloads Qwen2.5 0.5B/1.5B/3B or Gemma 3 1B GGUF files from Hugging Face (HTTPS, host allowlist, resumable, GGUF magic check, SHA-256), or imports a GGUF. Chat streams offline. Idle models unload after 10 min and also unload when memory is low. |
| Voice | Android SpeechRecognizer (it prefers on-device recognition) and TextToSpeech, with speed, pitch and voice choice. Continuous conversation mode. The mic is only on while the mic indicator is shown. |
| Commands | Offline English/Hinglish parser for timer, alarm, reminder, battery, storage, time, open app, settings pages, flashlight, volume, media, call, SMS, navigation, web search and memory. |
| English learning (v0.3) | Bottom tabs: Home, Learn, AI Chat, Progress, Profile. Placement test and 4 levels. A 20-lesson path with unlocking and 9 exercise types (choice, fill-in, translate, arrange, listen, speak, match, fix the sentence, conversation). 14 grammar topics with Hindi notes and quizzes. Vocabulary with spaced-repetition flashcards, favourites, search and a quiz. Speaking practice (speech-recognition word matching, not a pronunciation score). 12 listening items with speed control and transcripts. 9 writing tasks with corrections that keep your original text. 12 roleplays with a feedback report. A mistake notebook with "Practise my mistakes". XP, streaks, a 7-day chart, a 30-day calendar, skill accuracy and 12 achievements, all computed from your real activity. An optional daily reminder (off by default). |
| AI English teacher | Voice or text chat: corrections, explanations, an optional Hindi hint, "Now try saying…", replay, mute, clear, continue a previous session, and level-adapted replies. Full conversation needs a downloaded model; grammar corrections work without one. |
| Themes | Dark, Light or Follow system, saved across restarts. Every text/background pair is unit-tested for WCAG AA contrast (≥ 4.5:1). |
| Local server | Ktor on `127.0.0.1` (LAN only when you allow it). It uses a random bearer token per start, rate limiting, brute-force bans, an idle auto-stop and a foreground notification with a Stop button. |
| Access Control Center | Per-capability switches: mic, contacts, phone, SMS, notifications, files, camera/flash, location, internet, LAN and memory. Each shows its Android permission state. |
| Files | SAF folders you pick, each with its own read/write/delete/share rights. Search, storage analysis, duplicate finder, copy/move/rename/delete with confirmation. |
| Vault | Android Keystore AES-256-GCM encrypted files with an integrity check and PIN re-authentication. |
| Security | PIN (PBKDF2) plus biometric lock, auto-lock, lockout, FLAG_SECURE, an encrypted database, and checks for root hints, signature, debuggable/ADB, screen lock and patch level. |
| Tool security | Allowlist of 17 tools, strict argument schema, capability and Android permission check, confirmation for calls and SMS, and an audit log. The model cannot run shell commands or grant permissions. |
| Focus Mode | Safe build: turns on the phone's Do Not Disturb. Full build: blocks notifications from the apps you choose. Either until you turn it off or for 30 min / 1 h / 2 h. Voice: "turn on focus mode for 1 hour". |
| To-do | An encrypted to-do list. Voice: "add milk to my list", "what's on my list", "mark milk done". |
| Quick Tools | Offline calculator ("15% of 2400", "sqrt of 144"), unit converter (length, weight, volume, speed, data, time, temperature) and a daily briefing ("good morning"). |
| Shortcuts | A Quick Settings tile ("Jarvis") and long-press app icon shortcuts (Talk, To-do, Grammar). The app PIN lock still applies. |
| Other | Device health, notifications reader (opt-in, allowed apps only), call announcer, AI memory, and encrypted backup/restore. |

## Build

Requirements: JDK 17+, Android SDK 35, NDK 27.2.12479018 and CMake 3.22.1.

```bash
git submodule update --init JarvisX/third_party/llama.cpp
cd JarvisX
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew testDebugUnitTest      # unit tests
./gradlew assembleSafeDebug      # or assembleFullDebug
```

To build a signed release, create `keystore.properties` (it is gitignored and must never be committed):

```
storeFile=/path/to/release.jks
storePassword=...
keyAlias=jarvisx
keyPassword=...
```

Then run `./gradlew assembleSafeRelease assembleFullRelease`.

## Two builds: Safe (recommended) and Full

| | **Safe** `jarvisx-safe.apk` | **Full** `jarvisx-full.apk` |
|---|---|---|
| Call a contact | Dialer opens with the number already filled in. You press Call. | Calls directly after you confirm. |
| Send SMS | Messaging app opens with the text already filled in. You press Send. | Sends directly after you confirm. |
| Answer/end calls, read SMS, announce callers | — | ✓ |
| Focus Mode | Phone's Do Not Disturb (priority only) | Blocks the apps you choose, using notification access |
| Read notifications aloud / summary | — | ✓ |
| Sensitive permissions | **None**: no SMS, no call control, no notification access | CALL_PHONE, ANSWER_PHONE_CALLS, READ_PHONE_STATE, READ_SMS, SEND_SMS, notification listener |
| Google Play Protect | Usually installs normally | May show **"App blocked to protect your device"** |

In some countries, including India, Google Play Protect's fraud protection blocks sideloaded apps that request SMS permissions or **notification access**. It shows "App blocked to protect your device" and gives no "Install anyway" button. The Safe build requests none of these, so it should install normally.

If Play Protect still warns you, tap **More details → Install anyway**. Only do this for an APK you downloaded from this repository, and check its SHA-256 first.

SHA-256 (v0.3.0):
* `jarvisx-safe.apk`: `33fbb015363296f03e53bf8058d7b78694c6067c3a9e3dda5255def8d81d54a8`
* `jarvisx-full.apk`: `c85aa06493a31a9ba601578db98d3fda7efc08e216eb0d15564df1f131e16de7`

Updating from v0.2.x keeps your data: the database migrates from version 1 to version 2 automatically.

## Install and first run

1. Copy `jarvisx-safe.apk` to the phone and allow installs from your file manager.
   Signer certificate SHA-256 is `3bd493174a8077de87b610094b75655d16c9d9c8e24f0c4e3aec91308361b613`.
2. Set a PIN. You can also turn on fingerprint later in Settings.
3. Go to **AI Models**. The app recommends a model for your RAM. **Qwen2.5 1.5B** suits most 6–8 GB phones. Download it over Wi-Fi (about 1 GB).
4. Turn on only the capabilities you need in the **Access Control Center**.

See [SECURITY.md](SECURITY.md), [ARCHITECTURE.md](ARCHITECTURE.md) and [LIMITATIONS.md](LIMITATIONS.md).
