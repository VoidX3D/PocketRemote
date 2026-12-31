"""PocketRemote command-line entry point.

Examples:
  python -m pocketremote
  python -m pocketremote --host 0.0.0.0 --port 8765
  python -m pocketremote --doctor
  python -m pocketremote --generate-pin
"""
from __future__ import annotations

import argparse
import importlib.util
import logging
import os
import secrets
import socket
import sys
from dataclasses import replace
from pathlib import Path

from dotenv import load_dotenv

from . import __version__
from .config import Settings

LOG = logging.getLogger("pocketremote")


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="pocketremote",
        description="Self-hosted remote desktop and shared media library.",
        epilog="LAN access: use a trusted private network; never port-forward the HTTP server publicly.",
    )
    parser.add_argument("--host", help="Bind address (default: POCKETREMOTE_HOST or 127.0.0.1).")
    parser.add_argument("--port", type=int, help="TCP port (default: POCKETREMOTE_PORT or 8765).")
    parser.add_argument("--share-dir", type=Path, help="Shared media folder (default: POCKETREMOTE_SHARE or ~/PocketShare).")
    parser.add_argument("--doctor", action="store_true", help="Check dependencies, display session, share folder, and port availability, then exit.")
    parser.add_argument("--check-config", action="store_true", help="Validate configuration and print safe, non-secret settings.")
    parser.add_argument("--generate-pin", action="store_true", help="Print a cryptographically random PIN suitable for .env.")
    parser.add_argument("--version", action="version", version=f"PocketRemote {__version__}")
    return parser


def _doctor(settings: Settings, share_dir: Path) -> int:
    print("PocketRemote environment diagnostics")
    print(f"Python: {sys.version.split()[0]} ({sys.executable})")
    failed = False
    for module in ("aiohttp", "mss", "PIL", "pynput", "dotenv"):
        found = importlib.util.find_spec(module) is not None
        print(f"Dependency {module}: {'OK' if found else 'MISSING'}")
        failed |= not found

    display = os.environ.get("WAYLAND_DISPLAY") or os.environ.get("DISPLAY")
    print(f"Desktop session: {'detected' if display else 'not detected (screen capture/input may fail)'}")
    print(f"Display backend: {'Wayland' if os.environ.get('WAYLAND_DISPLAY') else 'X11' if os.environ.get('DISPLAY') else 'none'}")
    print(f"Shared folder: {share_dir} ({'available' if share_dir.is_dir() else 'not created yet'})")
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
            sock.bind((settings.host, settings.port))
        print(f"Listener {settings.host}:{settings.port}: available")
    except OSError as exc:
        print(f"Listener {settings.host}:{settings.port}: unavailable ({exc})")
        failed = True
    if settings.host not in ("127.0.0.1", "localhost", "::1"):
        print("Network exposure: non-loopback bind; restrict this to a trusted LAN/VPN and use HTTPS for untrusted networks.")
    return 1 if failed else 0


def main(argv: list[str] | None = None) -> int:
    load_dotenv()
    args = _parser().parse_args(argv)
    if args.generate_pin:
        print(secrets.token_urlsafe(24))
        return 0

    try:
        settings = Settings.from_env(announce_pin=not (args.check_config or args.doctor))
        if args.host:
            settings = replace(settings, host=args.host)
        if args.port is not None:
            if not 1 <= args.port <= 65535:
                print("error: --port must be between 1 and 65535", file=sys.stderr)
                return 2
            settings = replace(settings, port=args.port)
    except (ValueError, OSError) as exc:
        print(f"error: invalid configuration: {exc}", file=sys.stderr)
        return 2

    share_dir = (args.share_dir or Path(os.getenv("POCKETREMOTE_SHARE", "~/PocketShare"))).expanduser().resolve()
    if args.share_dir:
        os.environ["POCKETREMOTE_SHARE"] = str(share_dir)
    if args.check_config:
        print("Configuration valid")
        print(f"Bind: {settings.host}:{settings.port}")
        print(f"Frame rate: {settings.fps} FPS")
        print(f"Capture width: {settings.max_width}px")
        print(f"JPEG quality: {settings.jpeg_quality}")
        print(f"Session idle timeout: {settings.session_ttl}s (24-hour hard cap)")
        print(f"Shared folder: {share_dir}")
        print("PIN: configured" if os.getenv("POCKETREMOTE_PIN") else "PIN: temporary (set POCKETREMOTE_PIN in .env to keep it across restarts)")
        return 0
    if args.doctor:
        return _doctor(settings, share_dir)

    if not share_dir.exists():
        try:
            share_dir.mkdir(parents=True, mode=0o700)
            print(f"Created shared folder: {share_dir}")
        except OSError as exc:
            print(f"warning: could not create shared folder {share_dir}: {exc}", file=sys.stderr)

    try:
        from .server import run
        run(settings)
    except OSError as exc:
        if exc.errno in (98, 48, 10048):
            print(f"error: port {settings.port} is already in use on {settings.host}; choose another with --port or POCKETREMOTE_PORT", file=sys.stderr)
            return 1
        print(f"error: could not start PocketRemote: {exc}", file=sys.stderr)
        return 1
    except KeyboardInterrupt:
        print("PocketRemote stopped.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
