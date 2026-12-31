# Roadmap and implementation status

## Present in this repository

- Responsive web/PWA remote desktop client.
- PIN login, session expiry, and authenticated WebSocket flow.
- Multiple browser sessions, pairing flow, and single-controller policy.
- Browser settings/diagnostics for implemented streaming/control options.
- Optional systemd user service template.
- Starter Android Studio wrapper project.
- Tests and CI configuration.
- Documentation and a safe localhost-only static Nginx Compose example.

## Needs real-device validation

- Screen capture and input on the target Ubuntu/X11 desktop.
- Phone touch interactions across Android browser versions.
- Android Studio Gradle sync, APK build, and device install.
- Reconnect behavior under real Wi-Fi/VPN interruptions.

## Not implemented

- WebRTC webcam/microphone relay.
- Native Android remote-control protocol.
- Remote file browser or transfers.
- Remote terminal/Termux execution.
- Docker/Compose management UI or daemon agent.
- VM/LXC creation and lifecycle management.
- Multi-host orchestration, backup scheduling, and role-based admin UI.

## Suggested next milestones

1. End-to-end test and stabilize the existing remote desktop flow.
2. Add consent-driven WebRTC audio/video as a separate module.
3. Build a read-only Docker inventory provider that has no web-accessible socket.
4. Add schema-validated deployment templates and a local agent with fixed operations.
5. Add libvirt read-only inventory before VM lifecycle actions.
6. Build and test a genuinely native Android client if a WebView wrapper proves limiting.
