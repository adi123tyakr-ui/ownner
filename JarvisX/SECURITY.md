# Security model

Jarvis X reduces risk. It does not make a phone impossible to hack, and nothing in the app claims that.

## Principles
* **Zero trust by default.** Every capability except memory starts **off**. Turning one on is logged with a timestamp.
* **The AI is untrusted.** Model output is treated as data. The only way it can act is a `<tool>{json}</tool>` call, and that call goes through these steps:
  1. **Allowlist.** Only the 17 tools in `ToolRegistry` exist. There is no shell, no reflection and no intent passthrough.
  2. **Schema validation.** Unknown arguments, wrong types, out-of-range numbers, values outside `oneOf` and control characters are rejected. Text that looks like a secret (password, PIN, OTP, CVV or token) cannot be saved to memory.
  3. **Capability check.** The tool is blocked if its Access Control Center switch is off.
  4. **Android permission check.** The tool is blocked if the runtime permission is not granted. The AI cannot ask for or grant permissions.
  5. **Confirmation.** Calls and SMS always need a tap on a dialog that shows the exact action.
  6. **Audit.** Every allowed, blocked or failed action is written to the activity log.
* **No hidden recording.** The microphone is used only while listening is shown on screen. No camera recording exists.

## Data at rest
| Data | Protection |
|---|---|
| Room database (chats, memory, logs, progress) | SQLCipher. The random 256-bit passphrase is wrapped with an Android Keystore AES-GCM key and stored in `noBackupFilesDir`. |
| Vault files | Streaming AES-256-GCM with a non-exportable Keystore key, the item id as AAD, and a SHA-256 integrity check. |
| PIN | PBKDF2-HMAC-SHA256 with 210,000 iterations and a random salt. Only the hash is stored. |
| Backups | Password-based: PBKDF2 with 210,000 iterations, then AES-256-GCM. The header is authenticated. The password is never stored. |
| Settings | DataStore. It holds no secrets. |

`allowBackup=false` is set and the data extraction rules exclude everything. Screens use FLAG_SECURE, which blocks screenshots and the recents preview.

## Local server
* It binds to `127.0.0.1` unless the LAN capability is on.
* A new 192-bit random token is created on every start, and you can revoke it at any time. Token checks run in constant time.
* WebSocket clients send the token as their first frame, so it never appears in URLs or logs.
* Limits: 60 requests per minute per client. 10 wrong tokens ban the client for 10 minutes. The request body is limited to 8 KB.
* Responses carry `nosniff` and `no-store` headers. The server stops itself when idle and shows a foreground notification while running.
* **Limitation:** LAN traffic is plain HTTP. Use it only on a network you trust.

## Lock
* 5 wrong PINs start a lockout. It begins at 30 s and grows to a 1 h cap, and survives restarts.
* Auto-lock is configurable. Sensitive actions (vault, PIN change) need a recent authentication.

## Device checks
The app checks for root hints, a signature change since the first run, a debuggable build, ADB, the screen lock, the security patch age and unknown sources. These are **best-effort signals**. A rooted or compromised OS can hide from any app.

## Reporting
Open a GitHub issue without sensitive details, or contact the repository owner privately.
