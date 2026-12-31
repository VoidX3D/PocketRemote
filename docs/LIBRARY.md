# Library

The web library is served at `/library` and shares the host's configured `POCKETREMOTE_SHARE` directory. It is intentionally scoped to that one directory tree.

## Web UI modules

- `web/library.html` — semantic page structure, accessible controls, and settings dialog.
- `web/library.css` — responsive Material 3-inspired presentation, list/grid modes, player dock, preview dialog, focus states, and reduced-motion handling.
- `web/library-ui.js` — reusable DOM lookup, inline SVG symbol, status message, safe text escaping, media labels, and byte formatting helpers.
- `web/library.js` — API client, sign-in and pairing, breadcrumbs, filtering, sorting-by-host order, uploads, media tickets, previews, playback queue, and view preferences.

## Supported library behaviours

- PIN login and a separate one-time pairing-code flow.
- Folder navigation, breadcrumbs, current-folder search, media-type filters, grid/list layouts, and refresh.
- Audio playback with next/previous and autoplay controls; video playback and image preview where the browser supports the media type.
- Uploading multiple files into the current shared folder, subject to host role and upload-size limits.
- Ticketed file URLs with a one-hour expiry; the host returns inline content for audio/video/images and attachment downloads for other file types.
- Files are classified using extension sets for audio, video, images, and documents. This is a convenience classification, not a guarantee that a codec is playable.

## Host configuration

Set `POCKETREMOTE_SHARE` to an existing folder. The default is `~/PocketShare`. Create the folder before opening the library. Uploads are limited by `POCKETREMOTE_MAX_UPLOAD_MB` (default 2048 MB). Only a controller session may upload; view-only paired sessions may browse and download.

## Android local library

The native Android companion has a separate `LocalMediaActivity`. It queries MediaStore for audio, video, and images, requests the relevant Android media permissions at runtime, provides search and recent-open history, and hands selected items to an installed Android viewer/player. `MediaLibraryDb` stores a small local SQLite history table. This feature does not upload local media to the host automatically.

## Limitations

- The web library is not a full remote NAS administrator and does not expose arbitrary host paths.
- Bluetooth system pairing is available from Android settings, but Bluetooth is not yet a transport for the desktop-control protocol.
- The browser player depends on browser codec support; use an installed player for unsupported formats.
- Uploading a file with a name that already exists returns a conflict rather than overwriting data.
