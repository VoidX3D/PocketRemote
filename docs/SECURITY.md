# Security model and hardening

## Trust boundaries

PocketRemote can control the logged-in desktop session. A remote controller can interact with applications and data already available to that user. Treat a controller account as highly privileged even though PocketRemote does not expose a shell API.

## Current safeguards

- PIN login and login rate limiting.
- Expiring in-memory sessions; restart invalidates sessions.
- WebSocket authentication before streaming/control.
- Server-side control mode checks and single-controller ownership.
- Quick pairing codes are intended to be short-lived and single-use.
- No general-purpose shell endpoint or unrestricted filesystem API.
- Loopback bind is the default.

## Deployment rules

1. Keep the service bound to `127.0.0.1` unless remote access is needed.
2. For phone-on-Wi-Fi access, use a trusted LAN and understand that plain HTTP does not encrypt credentials or screen data.
3. For remote access, prefer a private VPN such as Tailscale or a correctly configured HTTPS reverse proxy/tunnel with identity access controls.
4. Never port-forward the service directly to the public internet.
5. Use a long unique secret in `.env`; do not commit `.env`, pairing codes, tokens, or logs containing sensitive data.
6. Run as a non-root user. Do not grant `sudo`, unrestricted filesystem access, or Docker socket access to the remote-control process.
7. Review every Compose file before running it. A container with `privileged: true`, host root mounts, host PID namespace, or Docker socket access can defeat container isolation.
8. Keep the OS, Rust toolchain/dependencies, Docker, and Android build tools updated.
9. Revoke devices you no longer own/control and stop the service when not needed.

## Threat model

Protect against accidental LAN exposure, stolen paired devices, guessing of login secrets, and unsafe deployment configuration. This project is not a hardened multi-tenant remote support platform. It has not undergone an independent security audit. Do not use it to administer untrusted machines or expose it as a public service.

## Future server-management safety requirements

Any future server-lab agent must use named, schema-validated operations rather than arbitrary command strings; require explicit confirmation for destructive changes; use least-privilege credentials; isolate workloads; cap CPU/RAM/disk; maintain an audit log; and provide a kill switch. Never mount `/var/run/docker.sock` into the PocketRemote web container.
