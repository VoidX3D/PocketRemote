# Configuration reference

Configuration is loaded from environment variables; `.env` is loaded by the Rust and Python entry points. Restart the process after changing environment settings.

| Variable | Default | Meaning |
|---|---|---|
| `POCKETREMOTE_HOST` | `127.0.0.1` | Bind address. Loopback is safest; use `0.0.0.0` only when you understand LAN exposure. |
| `POCKETREMOTE_PORT` | `8765` | HTTP listen port. |
| `POCKETREMOTE_PIN` | generated temporary secret | Persistent login secret. Set a long, unique value. |
| `POCKETREMOTE_FPS` | `8` | Screen capture rate, bounded by app validation. |
| `POCKETREMOTE_MAX_WIDTH` | `1440` | Capture width limit. |
| `POCKETREMOTE_JPEG_QUALITY` | `65` | JPEG compression quality. |
| `POCKETREMOTE_SESSION_TTL` | `3600` | Sliding idle session lifetime in seconds; a hard 24-hour cap still applies. |
| `POCKETREMOTE_SHARE` | `~/PocketShare` | The single folder exposed by the authenticated library. |
| `POCKETREMOTE_MAX_UPLOAD_MB` | `2048` | Per-file library upload limit, clamped to 1–10240 MiB. |

Both the Rust binary and the Python reference accept `--host`, `--port`, `--share-dir`, `--check-config`, `--doctor`, `--generate-pin`, `--version`, and `--help`. Command-line overrides take precedence over `.env` and environment values. `--check-config` and `--doctor` never print the configured PIN or temporary PIN.

Runtime control mode and stream quality settings persist in `$XDG_CONFIG_HOME/pocketremote/runtime.json` (owner-only permissions) and survive restarts. Never commit `.env`, credentials, cookies, or pairing codes. For remote use, prefer Tailscale/WireGuard or HTTPS with an authentication layer. A tunnel is not automatically an authentication layer.
