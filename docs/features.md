# Feature and capability matrix

| Area | Current status | Notes |
|---|---|---|
| Phone/laptop browser UI | Implemented | Responsive web interface/PWA shell |
| PIN login and session expiry | Implemented | In-memory sessions expire on restart/TTL |
| Quick pairing | Implemented | Six-digit, single-use, short expiry |
| Multiple paired clients | Partial | Multiple sessions; one active remote controller at a time |
| View-only mode | Implemented | Server rejects remote input in this mode |
| Desktop screen streaming | Implemented, environment-dependent | Intended for an interactive Linux X11 session |
| Pointer/keyboard input | Implemented, environment-dependent | Operates with the desktop user's privileges |
| Persistent device registry | Not implemented | Pairing/session records are currently in memory |
| Native Android | Companion | Host profiles, WebView dashboard, native permission-scoped local media browser |
| Webcam/microphone relay | Not implemented | Requires consent-first WebRTC design |
| File transfer/storage browser | Implemented, scoped | One shared folder (`POCKETREMOTE_SHARE`) with bounded atomic uploads, folder creation, rename, non-recursive delete, and five-minute ticketed downloads |
| Terminal/shell execution | Intentionally absent | No arbitrary command endpoint |
| Docker packaging | Optional starter | Host display access needs deliberate configuration; see Docker guide |
| VM/container lifecycle management | Not implemented | Documentation gives safe external deployment patterns, not a remote hypervisor API |
| Server dashboard/monitoring | Basic health + authenticated network diagnostics | Read-only DNS/Tailscale/tool summary; no config mutation |
| Access audit | Implemented | Local JSONL events for login, pairing, revocation, and WebSocket sessions; no media/input payloads |
| Auto-configuration | Implemented | Bootstrap builds Rust release and random PIN; doctor is read-only |
| Camera/microphone | Not implemented | Future consent-first, visible, encrypted media only |
| Browser history | Not available | Browser sandbox prevents general history access; not collected |

Never infer a feature is available merely because it appears on the roadmap.
