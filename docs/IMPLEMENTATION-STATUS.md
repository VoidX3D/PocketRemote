# Implementation status

## Current Python host

Implemented: PIN authentication, one-time device pairing, active-session listing and revocation, single-controller policy, responsive web/PWA remote desktop, bounded screen streaming, keyboard/pointer controls, library routes, network diagnostics, audit events, optional user service, persistent bounded host preferences, HTTP security headers, setup doctor, and deployment examples.

The host settings file is stored at `$XDG_CONFIG_HOME/pocketremote/runtime.json` or `~/.config/pocketremote/runtime.json` with owner-only permissions. Session tokens and pairing codes are intentionally ephemeral. A revoked or expired session's screen stream is now stopped even if the remote client is idle.

## Rust status

The Rust service remains an alpha library/media server and is **not a drop-in replacement** for the Python remote desktop server yet. It currently implements PIN/pairing authentication and a scoped shared-library API. It does not yet port screen capture, desktop input, session/device administration parity, host settings, audit, or network diagnostics. Keep Python as the desktop-control backend until the Rust parity checklist is complete and the Rust build has been run in CI.

## Not implemented / deliberately excluded

- Covert camera/microphone access, browser-history scraping, unrestricted shell execution, and unrestricted host filesystem access.
- VM/container creation or destructive server lifecycle actions from a browser without a separate least-privilege agent, validation, resource caps, explicit confirmation, and audit logging.
- Native Android remote-control protocol; Android currently wraps the web client.

## Verification

Python unit tests run with `python -m pytest -q`. The library JavaScript passes Node syntax checks, HTML IDs are unique, and CSS blocks are balanced. The Android source has not been compiled in this environment because Gradle and Android build caches are unavailable; build it in Android Studio before installing it on a device. The Rust CI workflow runs `cargo test`; local Rust verification requires a Rust toolchain and should be completed before relying on the alpha service. Hardware/desktop validation is still needed on the target Linux/X11 host and Android device.

## Android companion update

The Android companion supports multiple named host profiles stored locally, selecting and removing profiles, and opening Android's native App info/permissions, Network & Internet, Accessibility, Bluetooth pairing, and Developer options screens. A native local-media browser uses MediaStore permission scopes for audio/video/images and SQLite-backed recent-open history. Opening a local item delegates to an installed Android app with a read-only content URI grant. The web shared-folder library is separated into reusable `library-ui.js`, `library.js`, and `library.css` modules and supports audio, video, image, and document classifications. Existing `server_url` preferences are migrated into a profile on first launch. Profiles are not synced to a cloud account.

This is not unrestricted Android device administration. Android intentionally requires system consent for screen capture and explicit user-granted permissions for sensitive capabilities. Future remote Android-control features should be implemented as a separate, visible companion agent with a persistent notification while active, explicit pairing, scoped commands, an audit trail, and an immediate stop/revoke control. Accessibility should only be used for clearly disclosed assistive control, not to bypass consent or capture private data. Camera/microphone streaming must be foreground-visible and consent-based; files should use Android's Storage Access Framework. ADB-based debugging requires the device owner's developer-mode and debugging authorization.
