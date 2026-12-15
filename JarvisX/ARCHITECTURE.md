# Architecture

```
ui (Compose screens) ── Hub ViewModel ──┬─ ai: ModelManager, LlmEngine ── JNI ── llama.cpp (C++)
                                        ├─ ai: Assistant ── tools: CommandParser, ToolRegistry, ToolExecutor ── AndroidToolBackend
                                        ├─ english: GrammarChecker, EnglishContent, EnglishTutor
                                        ├─ voice: VoiceController (SpeechRecognizer + TTS)
                                        ├─ server: LocalServer/ServerService ── ServerModule (Ktor, pure + testable)
                                        ├─ files: FileAccess (SAF)      vault: Vault (Keystore)
                                        ├─ backup: BackupManager        device: DeviceHealth   comms: Comms
                                        └─ core: Settings (DataStore), AppDatabase (Room+SQLCipher), ActivityLog,
                                                 AuthManager, KeystoreCrypto, PasswordCrypto, SecurityMonitor
```

* **DI:** Hilt. Services are `@Singleton`s. `AppModule` provides the encrypted database and the DAOs.
* **Pure core for testing:** `GrammarChecker`, `CommandParser`, `ToolRegistry`/`ToolExecutor` (behind the `PermissionGate`/`ToolBackend` interfaces), `PasswordCrypto` and `jarvisServer` (behind `ServerBackend`) have no Android dependencies. They are covered by JVM unit tests.
* **LLM threading:** all native calls run on one dedicated thread. Generation is a `callbackFlow`. The native side streams UTF-8-safe pieces and can be stopped from the token callback. The KV cache is cleared for each request, so every chat call is stateless and the history is passed in again.
* **Native:** `app/src/main/cpp` builds `libjarvis_llm.so` from the pinned llama.cpp submodule (`third_party/llama.cpp`, tag b13338) for CPU only on arm64-v8a, with 16 KB page alignment.
* **MVVM compromise:** one `Hub` ViewModel exposes the services to all screens instead of one ViewModel per screen. This kept the 22 screens small. Splitting it is a refactor, not a behaviour change.
