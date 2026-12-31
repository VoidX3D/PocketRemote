# Auto-configuration and diagnostics

## Quick setup on Ubuntu/Linux

```bash
bash scripts/bootstrap.sh
source .venv/bin/activate
python scripts/doctor.py
python -m pocketremote
```

The bootstrap script creates `.venv`, installs the Python dependencies, and generates a random PIN only if `.env` does not already exist. Existing configuration is never overwritten. Review `.env` before enabling LAN access.

## Read-only diagnostics

`python scripts/doctor.py` checks Python version, importable dependencies, availability of optional tools (`tailscale`, `docker`, `systemctl`, `ip`), a best-effort LAN address, and whether a sufficiently long PIN is present in the process environment. It makes no system changes.

## Admin API

- `GET /api/health`: basic service liveness; no authentication.
- `GET /api/network`: host-admin-only network/tool summary.
- `GET /api/audit?limit=100`: host-admin-only recent access events.

Network and audit endpoints require `X-Session-Token` from a host administrator login. These endpoints are diagnostics, not an unrestricted remote administration API.
