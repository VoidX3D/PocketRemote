# Open-source integration and attribution

PocketRemote keeps its own server protocol and UI implementation, and uses maintained open-source platform libraries rather than copying large application codebases without checking their licenses.

## Libraries and references

- **AndroidX Compose / Material 3** — native Android presentation, controls, dialogs, and accessibility semantics. Apache-2.0. Repository: https://github.com/androidx/androidx
- **Android MediaStore** — platform API for enumerating media that the Android user has permitted the app to read. Android platform API; permission behaviour follows the installed Android version.
- **Android SQLiteOpenHelper** — platform SQLite persistence for local playback/open history. The database stores content URIs and display metadata, not media bytes.
- **Asuka Player** — Apache-2.0 reference project for a modular Compose media-library architecture and local-first playback state. Reference: https://github.com/qianmokano/Asukaplayer
- **AndroidX Media3** — official open-source media playback stack for future in-app playback integration. Apache-2.0. Repository: https://github.com/androidx/media
- **Couch-Control** — prior architecture reference for a browser-based remote-control workflow; PocketRemote is a separate implementation and does not bundle its source. Reference already documented in the project README: https://github.com/sithulaka/Couch-Control

## Reuse policy

The Android companion uses official AndroidX/Compose APIs and the platform media index. The UI primitives in `web/library-ui.js` are PocketRemote's reusable presentation helpers. No third-party application source files have been copied into the project as part of this change. If upstream source code is copied in a future change, its exact license, copyright notice, and any source modifications must be recorded here and included in the distribution.

## Application boundaries

- Remote-library access is limited to `POCKETREMOTE_SHARE`; it is not a general host filesystem browser.
- Android local-media access is permission-scoped through MediaStore and remains on the device unless the user explicitly opens a media item in another app.
- Bluetooth pairing opens Android's system pairing UI. The current desktop-control protocol remains HTTP/WebSocket over a trusted network; Bluetooth transport requires a matching implementation on both endpoints and is not represented as connected when it is not.
- Long sessions use a sliding idle timeout and a hard 24-hour limit. The host PIN, pairing codes, and session tokens are not stored in the Android SQLite history database.
