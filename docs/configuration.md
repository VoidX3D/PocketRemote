# Configuration reference

Configuration is loaded from environment variables; `.env` is loaded by the Python entry point. Restart the process after changing environment settings.

| Variable | Default | Meaning |
|---|---|---|
| `POCKETREMOTE_HOST` | `127.0.0.1` | Bind address. Loopback is safest; use `0.0.0.0` only when you understand LAN exposure. |
| `POCKETREMOTE_PORT` | `8765` | HTTP listen port. |
| `POCKETREMOTE_PIN` | generated temporary secret | Persistent login secret. Set a long, unique value. |
| `POCKETREMOTE_FPS` | `8` | Screen capture rate, bounded by app validation. |
| `POCKETREMOTE_MAX_WIDTH` | `1440` | Capture width limit. |
| `POCKETREMOTE_JPEG_QUALITY` | `65` | JPEG compression quality. |
| `POCKETREMOTE_SESSION_TTL` | `3600` | Session lifetime in seconds. |

Runtime control mode and stream quality settings are currently held in memory and reset at restart. Never commit `.env`, credentials, cookies, or pairing codes. For remote use, prefer Tailscale/WireGuard or HTTPS with an authentication layer. A tunnel is not automatically an authentication layer.
