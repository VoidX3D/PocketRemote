# Implementation status

## Current Rust host (primary)

The Rust service (`rust/`) is the primary server and provides parity with the Python reference implementation: PIN authentication, one-time pairing, rate limiting, sliding sessions with a 24-hour hard cap, active device listing/revocation, single-controller policy, X11 screen capture, keyboard/pointer/allowlisted shortcut input, persistent bounded host preferences, audit events, network diagnostics, security headers, hardened shared-library media and file-management routes (folder creation, rename, non-recursive delete, bounded atomic uploads, five-minute tickets), and embeddable web/PWA assets including the split library UI modules.

Host settings persist at `$XDG_CONFIG_HOME/pocketremote/runtime.json` (or `~/.config/pocketremote/runtime.json`) with owner-only permissions. Audit events persist at `$XDG_STATE_HOME/pocketremote/audit.jsonl` (or `~/.local/state/pocketremote/audit.jsonl`). Session tokens and pairing codes are intentionally ephemeral; revoked or expired sessions stop streaming even while idle.

Packaging is Rust-first: `scripts/bootstrap.sh` builds `rust/target/release/pocketremote`, systemd runs that binary, and the Dockerfile uses a multi-stage Rust build. `pocketremote/` remains the Python reference implementation and parity test suite.

## Android companion update

The Android companion supports multiple named host profiles stored locally, selecting and removing profiles, and opening Android's native App info/permissions, Network & Internet, Accessibility, Bluetooth pairing, and Developer options screens. A native local-media browser (`LocalMediaActivity`) uses MediaStore permission scopes for audio/video/images and `MediaLibraryDb` SQLite-backed recent-open history. Opening a local item delegates to an installed Android app with a read-only content URI grant. The web shared-folder library is split into reusable `library-ui.js`, `library.js`, `library.css`, and `library.html` modules supporting audio, video, image, and document classifications. Profiles are not synced to a cloud account.

This is not unrestricted Android device administration. Android requires system consent for screen capture and explicit user-granted permissions for sensitive capabilities. Future remote Android-control features should be implemented as a separate, visible companion agent with a persistent notification while active, explicit pairing, scoped commands, an audit trail, and an immediate stop/revoke control. Accessibility should only be used for clearly disclosed assistive control, not to bypass consent or capture private data.

## Not implemented / deliberately excluded

- Covert camera/microphone access, browser-history scraping, unrestricted shell execution, and unrestricted host filesystem access.
- VM/container creation or destructive server lifecycle actions from a browser without a separate least-privilege agent, validation, resource caps, explicit confirmation, and audit logging.
- Native Android remote-control protocol; the Android app hosts the web dashboard and provides a native local media browser, not a native remote desktop engine.
- In-app webcam/audio relay and full server-lab orchestration.

## Verification

- Rust: `cargo test` passes 14 unit tests; `cargo build --release` succeeds; CLI diagnostics (`--version`, `--check-config`, `--doctor`, `--generate-pin`) work; HTTP + authenticated WebSocket smoke test passes (login, library types/inline media, upload/folder/rename/delete, range requests, upload limits, diagnostics, ping/pong).
- Python reference: `python -m pytest -q` passes 23 tests; `python -m compileall -q pocketremote tests` passes; `scripts/verify.sh` runs the combined verification suite.
- Web: `node --check` passes for `web/app.js`, `web/library.js`, and `web/library-ui.js`.
- Android: `./android/gradlew -p android assembleDebug --no-daemon` builds the debug APK successfully with JDK 21 and Android SDK 35.
- Physical-device Android UI/media QA and real-target desktop input/capture behavior still require testing on the intended hardware.
