# Android companion: capability roadmap

## Available in this version

- Multiple named server profiles saved locally on the phone.
- Connect, select, and remove host profiles.
- Migration from the earlier single `server_url` preference.
- Native shortcuts to app permissions, network settings, accessibility settings, and developer options.
- Same-host WebView navigation only; local file/content access is disabled in the WebView.

## Next implementation milestones

1. **Pairing and device identity** — per-install random device identity, one-time pairing, revocation, and encrypted transport (HTTPS or a private VPN).
2. **Visible Android agent** — a foreground service with a persistent notification, clear active-session indicator, and stop button. Start only after an explicit user action.
3. **Screen viewing** — use Android MediaProjection with the platform consent prompt every time the system requires it; stop capture when the user revokes or the session ends.
4. **Touch and navigation** — implement only through a clearly disclosed, user-enabled AccessibilityService where appropriate. Explain the service's capabilities and provide a direct settings link; never enable it programmatically.
5. **Files** — use the Storage Access Framework and user-selected URIs. Do not crawl private app storage or browser history.
6. **Device status** — show battery, network type, app version, storage summary, and connectivity using supported APIs with minimal permissions.
7. **Camera and microphone** — optional, explicit, foreground-visible sessions with runtime permission prompts and obvious active indicators. No background or covert capture.
8. **Admin actions** — each sensitive action should have an allowlist, confirmation, least-privilege authorization, audit record, and a revoke path.
9. **Testing and release** — Android unit/instrumentation tests, API-level compatibility checks, release signing, and a documented permission review.

## Platform boundaries

A normal Android application cannot silently obtain unrestricted control over another device. Secure lock-screen bypass, stealth surveillance, private browser-history extraction, silent permission grants, and unrestricted shell access are out of scope. Device-owner/enterprise capabilities require explicit provisioning and should be a separate managed-device mode, not a hidden escalation.


## Implemented companion updates (December 2026)

- Native MediaStore browser for audio, video, and images with category-scoped permission requests and search.
- SQLite-backed local history of recently opened media; the DB stores URI/name/MIME/timestamp only.
- Native host profiles remain local to the app.
- Bluetooth pairing opens Android's system Bluetooth settings. Bluetooth is not yet a desktop-control transport; the host/client need a mutually implemented RFCOMM or Bluetooth-network transport before a session can use it.
- Long-lived active web sessions refresh their idle expiry when used and have a hard 24-hour cap.

Android Studio/Gradle build and real-device permission flows remain mandatory validation steps; this environment did not contain Gradle or Android build caches.
