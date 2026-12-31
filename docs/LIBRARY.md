# Library: files and music

Open `/library` on any device with a browser and sign in with the PIN or a pairing code.

- Share a folder: `POCKETREMOTE_SHARE=/mnt/nas` (default `~/PocketShare`; create it first).
- Upload limit: `POCKETREMOTE_MAX_UPLOAD_MB` (default 2048). Existing files are never overwritten.
- Google Drive: `rclone mount gdrive: ~/PocketShare/drive --vfs-cache-mode writes`
- Docker: mount the folder into the container and set `POCKETREMOTE_SHARE` to that path.
- Use a trusted LAN or VPN. Plain HTTP is not encrypted.

## Next
1. Native Android app (background audio, share-to-upload).
2. Delete, rename, new folder, playlists.
3. Multiple hosts in one view (the first step toward clustering).
