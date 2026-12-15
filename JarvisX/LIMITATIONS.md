# Known limitations and compatibility report

Everything in this list is an honest gap. Nothing here is presented in the app as working.

| Feature | Status | Why | What would finish it |
|---|---|---|---|
| "Hey Jarvis" wake word in the background | **Not implemented.** You can tap the mic or turn on continuous mode while the app is open. | Android 14 limits background microphone use to a visible foreground service with a notification, and a reliable offline wake-word model (e.g. openWakeWord/Porcupine) adds a separate engine. | Add openWakeWord via ONNX Runtime and a `microphone` foreground service with a persistent notification. |
| Fully offline speech-to-text | Depends on the phone | The app uses Android `SpeechRecognizer` with `EXTRA_PREFER_OFFLINE`. On Samsung, offline works once the offline language pack is downloaded in Google/Samsung voice settings. | Bundle whisper.cpp or Vosk (about 40–150 MB). |
| Real LLM speed on the phone | **Not measured** | The native wrapper was tested on x86 Linux with a tiny random-weight GGUF: load, stream, stop and the bad-path error. It has not run on a physical phone from this build environment. | Install it on the phone and download Qwen2.5 0.5B to check speed. Expect roughly 5–20 tokens/s for 0.5–1.5B models on recent Snapdragon/Exynos. |
| Grammar correction | Rule-based | It covers common Indian-English errors, tenses, agreement and articles. It is not a full parser, so unusual sentences may pass unchanged. With a model installed, "Explain" uses the LLM. | A larger grammar model or a fine-tuned small LM. |
| Pronunciation scoring | Word match only | Speaking practice shows which words the speech recogniser understood (labelled "word matching"). There is no phoneme or accent scoring, and recognition quality depends on the phone and may use Google's online service. | An on-device phoneme model. |
| LAN server encryption | HTTP only | A self-signed TLS certificate gives browser warnings, and certificate pinning would need a companion client. | Optional TLS with a generated certificate and a fingerprint shown in the app. |
| Speakerphone / call audio | Not available | Third-party apps can't switch call audio routing unless they are the default dialer. | Implement `InCallService` and the dialer role. |
| CPU usage / temperature | Shown as "not available" | Android 8+ blocks `/proc/stat` and thermal zones for apps. | Not possible for a normal app. |
| Scheduled automatic backup | Reminder only | Making the backup automatic would mean storing the backup password, which would weaken it. | Keystore-key backups (but those are useless on a new phone). |
| Focus Mode | Safe: system Do Not Disturb. Full: clearable notifications only | Android does not let apps remove ongoing notifications such as calls, music or navigation. Notifications already on screen when Focus Mode starts stay there. | — |
| Play Protect | Safe build has no SMS, call-control or notification-access permissions | Google decides on its own servers what to block. No app can promise it will never be flagged. Notification access and a non-Play signature can still lead to a warning. | Publish through the Play Store, or submit the APK to Google for review. |
| SMS/call permissions on Play Store | Full build only, sideload only | Google Play limits these permissions to default SMS and dialer apps. | Remove them from a Play build flavor. |
| Release signing | A self-generated key | Keep `keystore.properties` and the `.jks` file private. Losing them means updates can't be installed over the existing app. | — |
| ABIs | arm64-v8a only | It keeps the APK small. Every modern Samsung phone is arm64. | Add `x86_64` to `abiFilters` for emulators. |

## Tested
* JVM unit tests: grammar, tool security (allowlist, schema, capability, permission, confirmation, audit), offline commands, crypto (round trip, wrong password, tamper, PIN), GGUF check and the Ktor server (auth, ban, rate limit, chat, WebSocket auth).
* Native: a host build of `llm_core` against the pinned llama.cpp with a tiny GGUF.
* Build: `assembleDebug`/`assembleRelease` with R8, and the APK signature verified with `apksigner`.

## Not tested here
There is no Android device or emulator in this build environment, so these have not been tried on a real phone: the UI flows, permissions dialogs, SpeechRecognizer/TTS, Keystore, biometrics, SAF and the foreground service.

## Learning features (v0.3)
- **UI not tested on a real phone or emulator.** This build environment has no emulator (no KVM). The theme contrast, logic, content and database migration are covered by unit tests; the screens have only been compiled and linted.
- The lesson content is written in-app (20 lessons, 14 grammar topics, 12 listening items, 9 writing tasks, 12 roleplays). It is a starter course, not a full curriculum.
- Writing and chat corrections use the offline rule-based checker, which can miss mistakes. The "improved version" and full conversations need a downloaded AI model.
- Listening uses the phone's text-to-speech voice. Without an offline English voice installed, Android may need internet for it.
- XP and achievements reward practice; they are not a measure of fluency.
