# Troubleshooting

## Login works but no desktop image appears
- Confirm the server runs in the logged-in desktop session.
- Check that X11 is in use; Wayland is not guaranteed to work.
- Check `echo "$DISPLAY"` in the same session used to launch PocketRemote.
- Read server logs for capture errors and verify display access.

## Pointer/keyboard input does nothing
- Confirm the session has controller permission and host control mode is not view-only.
- Confirm another controller does not already own control.
- Check X11/input library permissions and desktop environment compatibility.

## Phone cannot connect
- Confirm both devices can reach the laptop over the same trusted network.
- Confirm `POCKETREMOTE_HOST=0.0.0.0` and port 8765 is allowed by the laptop firewall.
- Use the laptop's LAN IP, not `127.0.0.1`, on the phone.
- If using a tunnel/VPN, verify its access policy and DNS separately.

## Docker health check passes but desktop control fails
This is expected if the container has no host display/input access. Read the Docker guide; do not fix this by granting full privileged access without understanding the risk.

## Tests
```bash
source .venv/bin/activate
python -m pytest -q
python -m compileall -q pocketremote tests
node --check web/app.js
```
