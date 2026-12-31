# PocketRemote

Self-hosted, browser-based remote desktop for your own Linux computer. The interface is designed for phones and laptops, with layered glassmorphism, live screen preview, trackpad input, direct screen control, and keyboard input.

**Architecture reference:** [sithulaka/Couch-Control](https://github.com/sithulaka/Couch-Control) informed the project direction (browser-based desktop control, touch input, and self-hosted access). PocketRemote is a separate implementation and does not bundle Couch-Control source code.

## Features
- Rust server with full remote-desktop and library parity (Python reference implementation retained for tests)
- Responsive Material 3 Expressive web UI and installable PWA shell
- Live screen preview with connection state and latency indicator
- Trackpad mode, direct screen control, keyboard input, and allowlisted quick actions
- Shared media library with audio/video/image previews, uploads, and ticketed downloads
- PIN authentication, rate-limited login, sliding sessions with a 24-hour cap, quick pairing, device revocation
- Persistent host preferences, audit log, network diagnostics, and security headers
- Android companion with host profiles, native local-media library, and permission guidance
- Safe default: binds to loopback, exposes no arbitrary shell or file API
- Configuration through environment variables / `.env`

## Phone + laptop workflow

Run the server on the laptop, then open its LAN address from the phone while both devices are on the same trusted Wi-Fi. On the phone, use the browser menu's **Install app** / **Add to Home Screen** option. The same URL and PIN work from a laptop browser too. The server keeps the same PIN between restarts only when you set `POCKETREMOTE_PIN` in `.env`; login sessions themselves expire and are intentionally not persisted. If Wi-Fi drops, the client retries with backoff and resumes when the page is visible again.

Quick actions are deliberately allowlisted. PocketRemote does not expose arbitrary terminal commands, unrestricted file browsing, or covert microphone/camera access. Webcam and audio relay are not implemented in this version; adding them safely requires a separate WebRTC media channel, visible consent controls, browser permission prompts, and clear indicators while media is active. Remote access still requires a private network or an HTTPS setup for browser media APIs.

## Requirements
Linux desktop running an interactive X11 session, Rust stable toolchain (1.88+), Python 3 (used by setup scripts), and input/capture permissions. Wayland support varies by compositor and is not guaranteed.

On Ubuntu:
```bash
sudo apt update
sudo apt install build-essential libx11-6 libxtst6 libxcb1 python3
# Install Rust stable from https://rustup.rs if cargo is not already available
```

## Install and run
```bash
git clone https://github.com/YOUR_USERNAME/PocketRemote.git
cd PocketRemote
bash scripts/bootstrap.sh
./rust/target/release/pocketremote
```
`scripts/bootstrap.sh` builds the Rust server and creates `.env` with a random owner-only PIN if one does not exist. To set your own PIN, edit `POCKETREMOTE_PIN` in `.env` before starting.

Open `http://127.0.0.1:8765` on the laptop. For a trusted Wi-Fi LAN, set `POCKETREMOTE_HOST=0.0.0.0` in `.env`, restart, then visit `http://LAPTOP_LAN_IP:8765` on your phone. The Python reference server remains available with `python -m pocketremote` after installing `requirements.txt` into a virtual environment.

For access away from home, use a private network such as Tailscale or a Cloudflare Tunnel protected by Cloudflare Access. A tunnel alone is not an authentication layer. Do not forward port 8765 directly to the public internet. Plain HTTP on a LAN does not encrypt credentials or screen content.

## CLI and shared-file operations

The Rust binary supports explicit startup overrides and diagnostics:

```bash
./rust/target/release/pocketremote --help
./rust/target/release/pocketremote --check-config
./rust/target/release/pocketremote --doctor
./rust/target/release/pocketremote --generate-pin
./rust/target/release/pocketremote --host 127.0.0.1 --port 8766
./rust/target/release/pocketremote --share-dir ~/PocketShare
```

`--check-config` prints non-secret effective settings. `--doctor` checks display-session availability, shared-folder state, and whether the listener can bind. A missing graphical session is expected on a headless server and means desktop capture/input cannot work there without a display-backed host session. The server defaults to loopback; use `--host 0.0.0.0` only on a trusted private LAN/VPN. The Python reference server exposes the same CLI through `python -m pocketremote`.

The authenticated library supports folder listing, media playback/download tickets, streamed uploads, folder creation, rename, and file deletion. Uploads are streamed to a temporary file, bounded by `POCKETREMOTE_MAX_UPLOAD_MB`, synced, and published without overwriting an existing filename. File operations are confined to `POCKETREMOTE_SHARE`; hidden paths, path traversal, and symbolic links are rejected. Folder deletion is deliberately non-recursive. Viewer sessions can browse but cannot upload, create folders, rename, or delete. Media links are short-lived bearer links (five minutes) and should not be shared.

Additional library configuration:

| Variable | Default | Purpose |
|---|---:|---|
| `POCKETREMOTE_SHARE` | `~/PocketShare` | The only directory exposed by the library |
| `POCKETREMOTE_MAX_UPLOAD_MB` | `2048` | Per-file upload limit (1–10240 MiB) |

## Configuration
| Variable | Default | Purpose |
|---|---|---|
| `POCKETREMOTE_HOST` | `127.0.0.1` | Bind address; `0.0.0.0` for LAN |
| `POCKETREMOTE_PORT` | `8765` | HTTP port |
| `POCKETREMOTE_PIN` | generated temporary value | Login secret; set your own in `.env` |
| `POCKETREMOTE_FPS` | `8` | Capture frame rate (1–20) |
| `POCKETREMOTE_MAX_WIDTH` | `1440` | Maximum capture width |
| `POCKETREMOTE_JPEG_QUALITY` | `65` | JPEG quality (20–90) |
| `POCKETREMOTE_SESSION_TTL` | `3600` | Session lifetime in seconds |

## Security model
- Login and pairing are rate-limited by client IP; sessions use a sliding idle timeout with a hard 24-hour cap and are invalidated on restart.
- WebSocket control requires an authenticated session before screen streaming or input is accepted.
- The library, settings, audit, network, and device APIs are scoped; no arbitrary command execution is exposed.
- Anyone controlling the desktop can use applications and permissions available to the logged-in desktop user. Only run this on a computer you own or have permission to administer.
- Use private networking / HTTPS for off-LAN access. Never publish `.env` or your PIN.

## Project structure
```text
rust/          Primary Rust server (src/main.rs, auth, config, desktop, library, audit, network, prefs)
pocketremote/  Python reference server and tests
web/           Responsive UI, split library modules, styles, JS and PWA manifest
android/       Native Android companion (profiles, local MediaStore library, WebView host)
tests/         Python parity/configuration tests
deploy/        Optional nginx/Caddy Compose examples
scripts/       Bootstrap and read-only doctor
systemd/       Optional user service template
```

## Multi-device, library and Android companion

- Multiple sessions may connect, but only one remote controller owns input at a time; others receive a view-only stream. Pairing codes are six digits, single-use, and expire after 120 seconds; paired sessions cannot change host settings or create codes.
- Host settings (view mode, FPS, JPEG quality) are enforced server-side and persisted atomically in `$XDG_CONFIG_HOME/pocketremote/runtime.json` with owner-only permissions. Revoking or expiring a session stops its stream even while idle.
- The `/library` UI is split into `library.html`, `library.css`, `library-ui.js`, and `library.js`, with folder navigation, filters, grid/list views, uploads, previews, audio queue playback, and ticketed media downloads.
- The Android companion includes named host profiles, permission setup shortcuts, a native `LocalMediaActivity` MediaStore browser, and SQLite-backed recent-open history (`MediaLibraryDb`).
- `systemd/pocketremote.service` runs the Rust release binary as an optional user service. CI covers Rust, Python tests, and Android assembly.

### Optional background service on Ubuntu

After placing this repository at `~/PocketRemote` and running `bash scripts/bootstrap.sh`:

```bash
mkdir -p ~/.config/systemd/user
cp systemd/pocketremote.service ~/.config/systemd/user/
systemctl --user daemon-reload
systemctl --user enable --now pocketremote.service
systemctl --user status pocketremote.service
```

To stop it: `systemctl --user disable --now pocketremote.service`.

### Android app

Open the `android/` directory in Android Studio and let Gradle sync. Build/install the `app` configuration. Enter the laptop server URL (for example, `http://192.168.1.20:8765` on a trusted LAN), then sign in with the host PIN or a quick pairing code in the web interface. Prefer HTTPS or a private VPN when available; cleartext HTTP exposes session traffic to anyone able to observe that network.

### Current boundaries

No arbitrary terminal/shell execution, Termux command execution, or unrestricted host filesystem browsing is exposed. No background microphone/camera capture is implemented. A future file-transfer feature should be explicitly enabled and scoped to a directory, and webcam/audio should use visible permission prompts and a separate encrypted WebRTC media path. The laptop process remains the authority; the phone app does not silently gain Android system privileges.


## Media library and Android companion

The `/library` UI is split into reusable HTML, CSS, and JavaScript modules. It supports scoped folder browsing, media-type filters, list/grid layouts, uploads, audio queue playback, browser video/image previews, a preferences dialog, and ticketed downloads. Configure `POCKETREMOTE_SHARE` to the one folder you intend to share; the default is `~/PocketShare`. The Android companion includes a native MediaStore browser for permission-granted local audio, video and images, with SQLite-backed recent-open history. Bluetooth pairing opens Android's system UI; it is not advertised as a remote-desktop transport because both endpoints still need a matching Bluetooth protocol.

Active sessions now use a sliding idle timeout with a hard 24-hour cap. Set `POCKETREMOTE_SESSION_TTL` to choose the idle window (60–86400 seconds). This improves long active sessions without creating indefinite credentials.

Open-source references and reuse/attribution policy are recorded in [`docs/OPEN_SOURCE_INTEGRATION.md`](docs/OPEN_SOURCE_INTEGRATION.md). Library implementation details are in [`docs/LIBRARY.md`](docs/LIBRARY.md).

## Full documentation

Start at [`docs/README.md`](docs/README.md). The documentation covers architecture, the security model, troubleshooting, operations, Docker/Compose, virtualization, and a proposed server-lab roadmap.

### Server lab and virtualization status

PocketRemote is **not yet a server/VM management console**. A safe, localhost-only Nginx Compose example is included at [`deploy/compose-templates/nginx-static/`](deploy/compose-templates/nginx-static/). It can be run manually with Docker Compose. The app does not control Docker, create VMs, expose a remote terminal, or execute arbitrary commands. KVM/libvirt and LXC guidance is documented as setup guidance only. Future server management should be a separate least-privilege provider/agent with reviewed templates, explicit confirmations, resource caps, and an audit log.

### Documentation map

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- [`docs/SECURITY.md`](docs/SECURITY.md)
- [`docs/DOCKER.md`](docs/DOCKER.md)
- [`docs/SERVER-LAB.md`](docs/SERVER-LAB.md)
- [`docs/VIRTUALIZATION.md`](docs/VIRTUALIZATION.md)
- [`docs/TROUBLESHOOTING.md`](docs/TROUBLESHOOTING.md)
- [`docs/OPERATIONS.md`](docs/OPERATIONS.md)
- [`docs/ROADMAP.md`](docs/ROADMAP.md)

### Docker, virtualization and server-maker direction

An optional `Dockerfile` and `compose.yaml` are included for reproducible packaging. Compose binds the web port to loopback by default and uses a restricted container profile. **Container packaging does not automatically enable host desktop capture or input**; see [`docs/deployment/docker.md`](docs/deployment/docker.md) before changing display access. For controlling the laptop's existing desktop, the user-level systemd service is usually the simpler path.

PocketRemote is not yet a VM/hypervisor manager or a general server provisioning platform. The virtualization guide describes host, VM, and container deployment choices. The roadmap proposes a future server-maker dashboard for health checks, Compose templates, validation, logs, backups, and approval-gated lifecycle operations. Arbitrary remote shell execution and direct Docker-socket access are intentionally excluded from the core web app.

## Auto-configuration, DNS and audit logging

For a guided local setup, run `bash scripts/bootstrap.sh`, then `python3 scripts/doctor.py`. The bootstrap builds the Rust release binary, preserves an existing `.env`, and creates a random PIN only for a new configuration. The read-only doctor checks the Rust toolchain/binary, `.env` PIN, optional Docker/Tailscale tools, LAN address discovery, and X11 display.

Authenticated host administrators can query `GET /api/network` for a bounded DNS/Tailscale/tool summary and `GET /api/audit?limit=100` for recent access events. Events are stored in `~/.local/state/pocketremote/audit.jsonl` (or `$XDG_STATE_HOME`). The log excludes PINs, tokens, screen frames, audio, camera frames, and raw input. See [privacy and observability](docs/PRIVACY-AND-OBSERVABILITY.md) and [auto-configuration](docs/AUTO-CONFIG.md).

Camera/microphone streaming, browser-history reading, and arbitrary filesystem access are not implemented. Future media support must use explicit OS permission prompts, visible indicators, authenticated pairing, and encrypted transport.


### Implementation status

See [implementation status](docs/IMPLEMENTATION-STATUS.md) for verified features, verification results, and items intentionally not implemented.
