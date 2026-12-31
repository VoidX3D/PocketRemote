# Auto-configuration and diagnostics

## Quick setup on Ubuntu/Linux

```bash
bash scripts/bootstrap.sh
python3 scripts/doctor.py
./rust/target/release/pocketremote
```

The bootstrap script builds the Rust release server and generates a random PIN only if `.env` does not already exist. Existing configuration is never overwritten. Review `.env` before enabling LAN access.

## Read-only diagnostics

`python3 scripts/doctor.py` checks the Rust toolchain and release binary, `.env`/PIN, optional tools (`tailscale`, `docker`, `systemctl`, `ip`, `cargo`), a best-effort LAN address, and whether an X11 `DISPLAY` is set. It makes no system changes.

## Admin API

- `GET /api/health`: basic service liveness; no authentication.
- `GET /api/network`: host-admin-only network/tool summary.
- `GET /api/audit?limit=100`: host-admin-only recent access events.

Network and audit endpoints require `X-Session-Token` from a host administrator login. These endpoints are diagnostics, not an unrestricted remote administration API.
