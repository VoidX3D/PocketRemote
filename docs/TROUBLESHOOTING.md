# Troubleshooting

## Page opens on laptop but not phone

- Confirm both devices are on the same trusted Wi-Fi and not isolated guest networks.
- Set `POCKETREMOTE_HOST=0.0.0.0` only if LAN access is intended, then restart the service.
- Find the laptop LAN address with your OS network settings; use `http://LAN_IP:8765` on the phone.
- Check the host firewall and allow only the trusted local subnet if a firewall rule is needed.
- Do not expose port 8765 through router port forwarding.

## Screen is blank or capture fails

- The current adapter expects a working interactive Linux graphical session, primarily X11.
- Wayland/compositor support is not guaranteed.
- Start PocketRemote from the logged-in graphical session and check that the process has access to the display.
- A generic Docker container will not automatically see the host desktop.

## Mouse or keyboard input does not work

- Check whether the desktop session and input libraries are supported.
- Ensure the OS has not denied input permissions.
- Try a local browser first before testing across the network.
- Stop other remote-control sessions and check controller ownership.

## Connection keeps reconnecting

- Confirm the server process is still running and the URL/port is correct.
- Verify VPN/tunnel connectivity if connecting from outside the LAN.
- Reload the page and authenticate again; sessions expire and are invalidated on restart.
- Check service logs with `journalctl --user -u pocketremote.service -f` when using systemd.

## Python dependency issues

Create a fresh virtual environment and install `requirements.txt`. Avoid mixing system Python packages and the project environment. Use `python -m pytest -q` to run tests.

## Docker example does not start

Run `docker compose config` to validate YAML and `docker compose logs --tail=100` to inspect startup output. Check whether port 8088 is already in use. Stop with `docker compose down`.
