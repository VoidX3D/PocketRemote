# Architecture

## Current application

- **Web client (`web/`)**: responsive browser/PWA UI, remote input, stream display, reconnect logic, pairing flow, settings and diagnostics; the library is split into `library.html`, `library.css`, `library-ui.js`, and `library.js`.
- **Rust service (`rust/`)**: primary axum HTTP/WebSocket server with embedded web assets, authentication, library routes, audit, network diagnostics, persistent preferences, and X11 capture/input modules (`src/desktop.rs`, `src/auth.rs`, `src/library.rs`, `src/config.rs`, `src/prefs.rs`, `src/audit.rs`, `src/network.rs`).
- **Python reference (`pocketremote/`)**: aiohttp implementation retained as a parity oracle and test suite.
- **Android companion (`android/`)**: native Compose host-profile shell with WebView dashboard, permission guidance, and `LocalMediaActivity`/`MediaLibraryDb` for permission-scoped on-device media.
- **systemd user service (`systemd/`)**: optional, user-managed background process template running the Rust release binary.

## Data path

1. A browser opens the service URL and authenticates with the configured PIN or pairing flow.
2. The service creates a short-lived session.
3. A WebSocket connection authenticates before stream/control messages are accepted.
4. The desktop adapter captures frames and emits compressed images.
5. The client sends normalized pointer/keyboard events; server-side mode and session checks gate control.

## Server-lab extension (planned, not implemented)

A future server-lab feature should be a separate service boundary rather than running Docker/VM management inside the desktop-control process:

- **Control plane**: authenticated API, device inventory, roles, audit trail, configuration.
- **Agent**: small local daemon with a fixed allowlist of operations and no arbitrary shell endpoint.
- **Providers**: Docker Engine, libvirt/KVM, and optionally LXC/LXD adapters.
- **Templates**: versioned declarative Compose/VM definitions, schema validation, resource limits, and explicit review before launch.
- **Policy engine**: deny privileged containers, host PID/network, host root mounts, device passthrough, and Docker socket mounts by default.
- **Audit**: record who requested an operation, template/version, target, result, and timestamps without recording secrets.

Do not merge the remote-desktop session token with server-administration authorization. Use separate credentials and roles.
