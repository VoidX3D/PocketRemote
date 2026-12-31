#!/usr/bin/env python3
"""Read-only PocketRemote setup doctor. Does not install packages or change networking."""

import os
import shutil
import socket
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def check(label: str, ok: bool, detail: str) -> None:
    print(f"{'[OK]' if ok else '[!!]'} {label}: {detail}")


def read_env() -> dict[str, str]:
    values: dict[str, str] = {}
    path = ROOT / ".env"
    if not path.is_file():
        return values
    for line in path.read_text().splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip().strip('"').strip("'")
    return values


def main() -> int:
    print("PocketRemote setup doctor (read-only)\n")
    print(f"Project root: {ROOT}")
    cargo = shutil.which("cargo")
    if cargo:
        version = subprocess.run(
            [cargo, "--version"], capture_output=True, text=True
        ).stdout.strip()
        check("Rust toolchain", True, version or cargo)
    else:
        check(
            "Rust toolchain",
            False,
            "missing; install stable Rust from https://rustup.rs",
        )
    binary = ROOT / "rust" / "target" / "release" / "pocketremote"
    check(
        "Rust server binary",
        binary.is_file(),
        str(binary) if binary.is_file() else "missing; run bash scripts/bootstrap.sh",
    )
    env_file = ROOT / ".env"
    check(
        "Environment file",
        env_file.is_file(),
        str(env_file)
        if env_file.is_file()
        else "missing; run bash scripts/bootstrap.sh",
    )
    env = read_env()
    pin = env.get("POCKETREMOTE_PIN") or os.getenv("POCKETREMOTE_PIN", "")
    pin_ok = len(pin) >= 12 and pin != "replace-this-with-a-long-random-secret"
    check(
        "PIN configured",
        pin_ok,
        "configured"
        if pin_ok
        else "set a unique 12+ character POCKETREMOTE_PIN in .env",
    )
    for binary_name in ("tailscale", "docker", "systemctl", "ip", "cargo"):
        path = shutil.which(binary_name)
        check(binary_name, bool(path), path or "not installed (optional)")
    try:
        host = socket.gethostname()
        addresses = sorted(
            {
                item[4][0]
                for item in socket.getaddrinfo(host, None, family=socket.AF_INET)
                if not item[4][0].startswith("127.")
            }
        )
    except OSError:
        addresses = []
    check(
        "LAN address discovery",
        bool(addresses),
        ", ".join(addresses)
        if addresses
        else "could not determine; check OS network settings",
    )
    display = os.getenv("DISPLAY", "")
    check(
        "X11 display",
        bool(display),
        display or "DISPLAY is not set; start from an interactive desktop session",
    )
    if env_file.is_file() and env.get("POCKETREMOTE_PIN"):
        print("\nThe server loads .env automatically; do not commit it.")
    print("No packages were installed and no network settings were changed.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
