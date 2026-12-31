# PocketRemote

Self-hosted, browser-based remote desktop for your own Linux computer. The interface is designed for phones and laptops, with layered glassmorphism, live screen preview, trackpad input, direct screen control, and keyboard input.

**Architecture reference:** [sithulaka/Couch-Control](https://github.com/sithulaka/Couch-Control) informed the project direction (browser-based desktop control, touch input, and self-hosted access). PocketRemote is a separate implementation and does not bundle Couch-Control source code.

## Features
- Responsive glass UI and installable PWA shell
- Live screen preview with connection state and latency indicator
- Trackpad mode: movement, click, double-click, right-click, scroll
- Direct screen mode: tap and drag on the desktop preview
- Keyboard controls, modifier keys, text input, and allowlisted quick actions (app switch, show desktop, focus address bar)
- Touch tap-to-click on the trackpad, plus reconnect backoff and automatic recovery when returning to the browser
- Works from phone or laptop browser; can be installed as a PWA on supported devices
- PIN authentication, rate-limited login, expiring in-memory sessions
- Authenticated WebSocket; no token in URL query string
- Safe default: binds to loopback, exposes no arbitrary shell or file API
- Configuration through environment variables / `.env`

## Phone + laptop workflow

Run the server on the laptop, then open its LAN address from the phone while both devices are on the same trusted Wi-Fi. On the phone, use the browser menu's **Install app** / **Add to Home Screen** option. The same URL and PIN work from a laptop browser too. The server keeps the same PIN between restarts only when you set `POCKETREMOTE_PIN` in `.env`; login sessions themselves expire and are intentionally not persisted. If Wi-Fi drops, the client retries with backoff and resumes when the page is visible again.

Quick actions are deliberately allowlisted. PocketRemote does not expose arbitrary terminal commands, unrestricted file browsing, or covert microphone/camera access. Webcam and audio relay are not implemented in this version; adding them safely requires a separate WebRTC media channel, visible consent controls, browser permission prompts, and clear indicators while media is active. Remote access still requires a private network or an HTTPS setup for browser media APIs.

## Requirements
Linux desktop running an interactive X11 session, Python 3.10+, and input/capture permissions. Wayland support varies by compositor and is not guaranteed.

On Ubuntu:
```bash
sudo apt update
sudo apt install python3-venv libx11-6 libxtst6
```

## Install and run
```bash
git clone https://github.com/YOUR_USERNAME/PocketRemote.git
cd PocketRemote
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
python3 -c 'import secrets; print(secrets.token_urlsafe(24))'
```
Put the generated value in `.env` as `POCKETREMOTE_PIN`, then:
```bash
python -m pocketremote
```
Open `http://127.0.0.1:8765` on the laptop. For a trusted Wi-Fi LAN, set `POCKETREMOTE_HOST=0.0.0.0` in `.env`, restart, then visit `http://LAPTOP_LAN_IP:8765` on your phone.

For access away from home, use a private network such as Tailscale or a Cloudflare Tunnel protected by Cloudflare Access. A tunnel alone is not an authentication layer. Do not forward port 8765 directly to the public internet. Plain HTTP on a LAN does not encrypt credentials or screen content.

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
- Login is rate-limited by client IP; sessions expire and are invalidated on restart.
- WebSocket control requires an authenticated session before screen streaming or input is accepted.
- The app does not expose arbitrary command execution or a filesystem API.
- Anyone controlling the desktop can use applications and permissions available to the logged-in desktop user. Only run this on a computer you own or have permission to administer.
- Use private networking / HTTPS for off-LAN access. Never publish `.env` or your PIN.

## Project structure
```text
pocketremote/  Python server, config and desktop adapter
web/           Responsive UI, styles, JavaScript and PWA manifest
 tests/        Lightweight configuration tests
```

## Version 0.2: multi-device + Android launcher

- Multiple browser sessions can connect to the same host. Only one remote controller owns input at a time; other sessions receive a view-only stream until they reconnect after the controller disconnects.
- **Quick pairing:** sign in on the host/admin browser, choose **Generate quick code**, then enter the six-digit code on another browser. Codes expire in 120 seconds and are single-use. Paired sessions cannot change host settings or create new pairing codes.
- **Settings / Dev:** switch between view-only and single-controller mode, adjust frame rate and JPEG quality, and show basic connection diagnostics. Settings live in memory and reset when the server restarts.
- Host settings are enforced server-side. Switching to view-only blocks pointer, keyboard, and shortcut events immediately. FPS, JPEG quality, and control mode persist across restarts in an owner-only config file. Revoking or expiring a session also stops its screen stream, including when the client is idle.
- `systemd/pocketremote.service` is an optional visible user service template for background operation. It starts only when enabled by the logged-in user and restarts on failure; it is not installed or enabled automatically.
- `android/` contains an Android Studio launcher project. It opens the self-hosted web client inside a native Android shell. It is an initial wrapper, not a fully native remote desktop engine, and it does not yet implement native camera/microphone streaming.

### Optional background service on Ubuntu

After placing this repository at `~/PocketRemote` and creating `.venv`:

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

For a guided local setup, run `bash scripts/bootstrap.sh`, then `python scripts/doctor.py`. The bootstrap preserves an existing `.env` and creates a random PIN only for a new configuration. The read-only doctor checks dependencies, optional Docker/Tailscale tools, and LAN address discovery.

Authenticated host administrators can query `GET /api/network` for a bounded DNS/Tailscale/tool summary and `GET /api/audit?limit=100` for recent access events. Events are stored in `~/.local/state/pocketremote/audit.jsonl` (or `$XDG_STATE_HOME`). The log excludes PINs, tokens, screen frames, audio, camera frames, and raw input. See [privacy and observability](docs/PRIVACY-AND-OBSERVABILITY.md) and [auto-configuration](docs/AUTO-CONFIG.md).

Camera/microphone streaming, browser-history reading, and arbitrary filesystem access are not implemented. Future media support must use explicit OS permission prompts, visible indicators, authenticated pairing, and encrypted transport.


### Implementation status

See [implementation status](docs/IMPLEMENTATION-STATUS.md) for the verified Python features, Rust parity gaps, and items intentionally not implemented.
