# Security policy

PocketRemote is intended for computers and devices owned or administered by the operator.

- Keep the server on loopback unless trusted LAN access is needed.
- Use a private VPN or HTTPS-protected tunnel for remote access. Do not port-forward the server directly to the public internet.
- Use a long random host PIN. Pairing codes are six digits, one-use, expire after 120 seconds, and pairing attempts share the login rate limit.
- PIN-authenticated sessions are host-admin sessions. Paired sessions cannot create pairing codes or change host settings.
- Only one remote controller may own input at once; other sessions are view-only. The host laptop remains the authority and can switch to global view-only mode.
- Sessions are in memory and are invalidated when the server restarts.
- No arbitrary shell/terminal execution or unrestricted filesystem API is provided.
- Camera and microphone relay are not implemented. Future media access must use explicit browser/OS permission prompts, visible active indicators, and a secure media transport.
- The optional systemd user service is visible, user-managed, and can be stopped with `systemctl --user disable --now pocketremote.service`.

Report security issues privately to the repository maintainer before publishing exploit details.
