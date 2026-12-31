# Privacy, access logs and media permissions

## Access audit log

Security-relevant events are appended to `~/.local/state/pocketremote/audit.jsonl` (or `$XDG_STATE_HOME/pocketremote/audit.jsonl`) with owner-only file permissions where supported. Events include successful/failed PIN login, pairing, revocation, and WebSocket connect/disconnect. The log intentionally excludes PINs, session tokens, raw input, screen frames, audio, camera frames, and request bodies. The host administrator can read recent events through `GET /api/audit?limit=100` using an administrator session.

Logs are local and append-only by application convention, not tamper-proof. Protect backups, establish a retention period, and delete logs when no longer needed. Avoid collecting client IPs or sensitive browsing data unless there is a clear operational need and a disclosed retention policy.

## Network visibility

`GET /api/network` requires an administrator session and returns a bounded, read-only summary: configured Linux DNS nameservers and whether common optional tools are present, plus a Tailscale status summary if its CLI is installed. It never applies DNS changes, alters firewall rules, scans arbitrary networks, or configures VPN peers.

## Camera and microphone

Camera and microphone streaming are not implemented. Any future media feature must:

- start only after an explicit user action on the device providing media;
- use the browser/Android OS permission prompts and display a persistent active indicator;
- offer an obvious stop control and stop tracks on disconnect/backgrounding;
- require authenticated pairing and encrypted transport (HTTPS/WSS; WebRTC DTLS-SRTP for media);
- never capture secretly, bypass OS permissions, or automatically enable a device's camera/microphone in the background.

## Browser history and storage

PocketRemote does not read browser history, passwords, cookies, private app data, or arbitrary device storage. Browsers intentionally isolate this data. If file transfer is later added, it should use a user-selected file picker, an explicit destination, size limits, and audit events rather than unrestricted disk browsing.
