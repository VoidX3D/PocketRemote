# Roadmap

Items below are proposals, not implemented features.

## P1 — Reliability and security
- Automated integration tests for login, pairing, revocation and control-mode changes.
- Ensure active WebSockets are closed promptly when sessions are revoked or settings change.
- Persistent device registry with hashed credentials, migrations, and admin-only revocation.
- CSRF/origin protections and secure-cookie/token lifecycle review.
- Test against a real X11 desktop and document Wayland limitations.

## P2 — Better device experience
- Native Android WebSocket client and foreground service with persistent notification.
- QR pairing, device names, last-seen timestamps, per-device permissions and revoke-all.
- Reconnect/resume state, network quality indicator and adaptive streaming.
- Explicit handoff between controllers and host-local emergency takeover.

## P3 — Consent-first media and transfer
- WebRTC screen/media transport where appropriate.
- Camera/microphone use only after visible user action and OS/browser permission.
- Scoped file transfer with a selected root folder, read-only default, quotas and audit log.

## P4 — Server maker
- Read-only service inventory and health dashboard.
- Compose template catalog, config linting, port/volume conflict detection and resource estimates.
- Deploy/stop/restart actions behind explicit approvals and narrowly scoped service identities.
- Logs with secrets redacted, health checks, backup/restore and rollback.
- Optional libvirt adapter separated from the remote desktop process.

## Non-goals for the core web service
- Generic shell/terminal execution from remote clients.
- Covert capture of camera/microphone.
- Unrestricted host filesystem access.
- Direct public exposure of privileged Docker or hypervisor APIs.
