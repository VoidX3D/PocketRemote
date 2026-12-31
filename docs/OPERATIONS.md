# Operations checklist

## Before first use

- [ ] Use a trusted computer and user account.
- [ ] Set a long unique `POCKETREMOTE_PIN` in an untracked `.env` file.
- [ ] Keep the service loopback-only unless LAN access is required.
- [ ] Test from the laptop before pairing a phone.
- [ ] Confirm the stop procedure works.

## Routine maintenance

- Review paired devices and revoke anything unrecognized.
- Update dependencies deliberately and run tests before deploying.
- Review service logs after unexpected restarts.
- Keep a copy of configuration, but do not back up active session tokens.
- Back up server data and Docker named volumes before upgrading workloads.
- Keep a recovery route that does not depend on PocketRemote (local keyboard/display or SSH over a private network).

## Verification before deployment

```bash
bash scripts/verify.sh
```

This runs the Python reference tests and bytecode compilation, CLI smoke checks, JavaScript syntax checks, and Rust unit tests when Node and Cargo are available. The Rust release build and Android assembly are separate checks in CI.

## Stop and disable

Foreground process: press `Ctrl+C` in its terminal.

Systemd user service:

```bash
systemctl --user disable --now pocketremote.service
systemctl --user status pocketremote.service
```

## Recovery

If remote access is misconfigured, use the laptop locally to edit `.env`, stop the service, revoke paired devices, and restart. If a server-lab provider is added in the future, its emergency stop must remain independent of the web UI.

## Persistent runtime preferences

The host UI's FPS, JPEG quality, and control mode are saved atomically to
`$XDG_CONFIG_HOME/pocketremote/runtime.json` (or `~/.config/pocketremote/runtime.json`).
The file is created with owner-only permissions. Invalid or unknown values are ignored,
and corrupted files fall back to defaults. Sessions and pairing codes remain in memory
and are invalidated on restart.

## Domain / HTTPS portal

For personal remote access, use a private VPN such as Tailscale. If you deliberately
publish a domain, terminate HTTPS at a reverse proxy and add an identity-aware access
gateway before it. The optional Caddy example is under
`deploy/compose-templates/caddy-domain/`; do not forward port 8765 directly to the internet.
