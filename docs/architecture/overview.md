# Architecture overview

```text
Phone / laptop browser or Android wrapper
                 | HTTP login + authenticated WebSocket
                 v
          aiohttp application
          | session / pairing store (memory)
          | host-only settings API
          v
       DesktopController
       | mss screenshot capture
       | Pillow JPEG encoding
       | pynput pointer / keyboard input
          v
     Logged-in Linux desktop (X11)
```

## Trust boundaries
- The laptop process is the authority. A remote client must authenticate before the WebSocket starts streaming or accepting input.
- Pairing codes are single-use and short-lived. Sessions are in memory, so restart clears them.
- The current device/session store is not a durable device-management database. Do not assume a device list survives restart.
- The controller has the permissions of the desktop user. Remote desktop control is powerful even though the app exposes no arbitrary shell API.
- HTTP and WebSocket are not encrypted by themselves. Use a trusted LAN for initial tests and a VPN or correctly configured HTTPS proxy for remote access.

## Extension guidelines
- Add persistent device storage only with hashed/revocable credentials, schema migrations, and explicit retention rules.
- For media, use a separate WebRTC path with browser/OS permissions and clear camera/microphone indicators.
- For file access, use an opt-in root directory, path normalization, size limits, and read/write permission separation. Do not expose the host filesystem root.
- For server provisioning, use reviewed templates and explicit host-side deployment tools. Do not turn a remote web endpoint into a generic shell, Docker socket, or hypervisor API.
