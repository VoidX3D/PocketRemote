#!/usr/bin/env python3
"""Read-only PocketRemote setup doctor. Does not install packages or change networking."""
import os
import shutil
import socket
import sys


def check(label: str, ok: bool, detail: str) -> None:
    print(f"{'[OK]' if ok else '[!!]'} {label}: {detail}")


def main() -> int:
    print("PocketRemote setup doctor (read-only)\n")
    check("Python", sys.version_info >= (3, 10), sys.version.split()[0])
    for module in ("aiohttp", "mss", "PIL", "pynput", "dotenv"):
        try:
            __import__(module)
            available = True
        except Exception:
            available = False
        check("Python module " + module, available, "available" if available else "missing; run pip install -r requirements.txt")
    for binary in ("tailscale", "docker", "systemctl", "ip"):
        path = shutil.which(binary)
        check(binary, bool(path), path or "not installed (optional)")
    try:
        host = socket.gethostname()
        addresses = sorted({item[4][0] for item in socket.getaddrinfo(host, None, family=socket.AF_INET) if not item[4][0].startswith("127.")})
    except OSError:
        addresses = []
    check("LAN address discovery", bool(addresses), ", ".join(addresses) if addresses else "could not determine; check OS network settings")
    check("PIN configured", len(os.getenv("POCKETREMOTE_PIN", "")) >= 12 and os.getenv("POCKETREMOTE_PIN") != "replace-this-with-a-long-random-secret", "configured" if len(os.getenv("POCKETREMOTE_PIN", "")) >= 12 and os.getenv("POCKETREMOTE_PIN") != "replace-this-with-a-long-random-secret" else "set a unique 12+ character POCKETREMOTE_PIN in .env")
    print("\nNo packages were installed and no network settings were changed.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
