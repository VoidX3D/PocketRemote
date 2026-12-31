# Ubuntu systemd user service

A user service is suitable when PocketRemote should restart after a crash but should still run under the desktop user's permissions. Ensure the service file's working directory and executable path match your checkout and that you have built the Rust release binary with `bash scripts/bootstrap.sh`.

```bash
mkdir -p ~/.config/systemd/user
cp systemd/pocketremote.service ~/.config/systemd/user/
# Edit the copied file if your checkout is not ~/PocketRemote
systemctl --user daemon-reload
systemctl --user enable --now pocketremote.service
systemctl --user status pocketremote.service
journalctl --user -u pocketremote.service -f
```

Disable and stop:

```bash
systemctl --user disable --now pocketremote.service
```

Do not enable lingering unless you intentionally want the user service to run without an interactive login. Screen capture/input generally require the active graphical session, and startup-at-boot does not itself create a desktop session.
