# Architecture

## Current application

- **Web client (`web/`)**: responsive browser/PWA UI, remote input, stream display, reconnect logic, pairing flow, settings and diagnostics.
- **Python service (`pocketremote/`)**: aiohttp HTTP/WebSocket server, PIN/session validation, rate limiting, pairing/session state, and message dispatch.
- **Desktop adapter (`pocketremote/desktop.py`)**: captures the active desktop and sends mouse/keyboard events through local libraries. It depends on the host's graphical session and input permissions.
- **Android shell (`android/`)**: a starter native Android project wrapping the web client; it is not a separate native remote-control protocol implementation.
- **systemd user service (`systemd/`)**: optional, user-managed background process template.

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
