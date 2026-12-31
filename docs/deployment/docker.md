# Docker and Compose

Docker is useful for reproducible packaging, but it does **not** automatically give a container access to your laptop's graphical desktop. The included Compose file intentionally binds the web port to `127.0.0.1` and applies a restrictive container profile. In this default setup, expect the HTTP app/health endpoint to be testable, but desktop capture/input may not work until a display integration is deliberately configured.

## Build and start

```bash
cp .env.example .env
# Set a unique POCKETREMOTE_PIN in .env and keep it out of Git
docker compose build
docker compose up -d
docker compose logs -f
docker compose ps
curl http://127.0.0.1:8765/api/health
```

Stop it with `docker compose down`.

## Desktop integration caveat

To control a host desktop, the process needs access to the correct X11 display, X authorization credentials, and compatible input facilities. Sharing `/tmp/.X11-unix`, `DISPLAY`, `XAUTHORITY`, or host input devices expands the container's access to the host desktop. Do not blindly add `privileged: true`, mount `/` or `/var/run/docker.sock`, or publish the port publicly. Review the security implications first. For a personal laptop, running PocketRemote as a normal user service inside the logged-in desktop session is usually simpler and safer than Docker.

## Server-only deployment

For a headless server, treat PocketRemote as an app/API packaging exercise only; the current desktop backend expects a graphical session. A future server-management module should use least-privilege, provider-specific adapters and explicit confirmations rather than arbitrary command execution.

## Production checklist
- Set a strong unique PIN and protect `.env`.
- Use a VPN or authenticated HTTPS reverse proxy.
- Back up configuration securely; don't bake secrets into images.
- Update the image regularly and review dependency advisories.
- Keep the web port private; don't forward it directly from the router.
