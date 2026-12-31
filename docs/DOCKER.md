# Docker deployment notes

## Important limitation

The current desktop-control server relies on the host's active graphical session for screen capture and mouse/keyboard input. Running it in a generic container does **not** automatically give it access to the host desktop, audio devices, or input devices. The safest supported path today is to run PocketRemote directly as your logged-in desktop user, optionally through its systemd user service.

The sample Docker assets in this repository are for **standalone web services and server-lab experiments**, not a one-click containerized desktop-control deployment.

## Start an example web server

From the repository root:

```bash
cd deploy/compose-templates/nginx-static
 docker compose config
 docker compose up -d
 docker compose ps
```

Open `http://localhost:8088`. Stop it with `docker compose down`.

## Safety rules

- Never mount the Docker socket into PocketRemote or a public-facing container.
- Do not use `privileged: true` unless there is a documented, reviewed need.
- Avoid host network/PID namespaces and host root mounts.
- Bind example ports to `127.0.0.1` by default.
- Use named volumes and back up important data before upgrades.
- Pin images to a version or digest for repeatable deployments; update them deliberately.
- Do not put secrets in Compose files committed to Git. Use an untracked `.env` or a secrets manager.

## Why there is no Docker socket integration yet

A Docker daemon API can create privileged containers, mount host filesystems, and often obtain host-level control. Adding a web endpoint for arbitrary Docker API access would effectively turn a remote-control app into a root-equivalent remote administration interface. A future provider must expose a small allowlist of operations, validate templates, enforce resource ceilings, require confirmation for destructive operations, and log every action. The present app does not implement that provider.
