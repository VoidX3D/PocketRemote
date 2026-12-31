# PocketRemote in Rust

This is the primary PocketRemote server. It has feature parity with the Python reference service:

- PIN login, rate limiting, sliding sessions with a hard 24-hour cap, one-time pairing codes, device listing and revocation
- Linux X11 screen capture and input (pointer, keyboard, allowlisted shortcuts) over an authenticated WebSocket
- Single-controller policy, view-only mode, persistent FPS/quality/control-mode preferences
- Hardened shared-folder library: media classification, five-minute ticketed streaming/downloads with Range support, bounded atomic uploads, folder creation, rename, non-recursive file deletion, audit log, network diagnostics
- Embedded web UI (remote dashboard and library), security headers, and health endpoint

## Build and run

```bash
cd rust
cargo build --release
cd ..
cp .env.example .env   # set a unique POCKETREMOTE_PIN
./rust/target/release/pocketremote
```

The server loads `.env` from the current working directory. Open `http://127.0.0.1:8765`.

CLI options: `--host`, `--port`, `--share-dir`, `--check-config`, `--doctor`, `--generate-pin`, `--version`, `--help`. `--check-config` prints safe non-secret settings; `--doctor` checks display, shared folder, and listener availability. File writes require a controller or host-admin session and stay confined to `POCKETREMOTE_SHARE`; hidden paths, traversal, and symlinks are rejected.

## Verify

```bash
cargo test --manifest-path rust/Cargo.toml
```

The Python package under `pocketremote/` and its tests remain as a reference implementation and parity oracle; Docker, systemd, bootstrap, and CI use the Rust server.
