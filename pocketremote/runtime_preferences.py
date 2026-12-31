"""Persistent, validated preferences for the PocketRemote host UI."""
from __future__ import annotations

import json
import os
import tempfile
from pathlib import Path
from typing import Any


def preferences_path() -> Path:
    base = Path(os.environ.get("XDG_CONFIG_HOME", Path.home() / ".config"))
    return base / "pocketremote" / "runtime.json"


def defaults(fps: int, jpeg_quality: int) -> dict[str, Any]:
    return {"fps": fps, "jpeg_quality": jpeg_quality, "control_mode": "single-controller"}


def load_preferences(fallback: dict[str, Any], path: Path | None = None) -> dict[str, Any]:
    """Load only known, bounded values; corrupted files safely fall back to defaults."""
    target = path or preferences_path()
    result = dict(fallback)
    try:
        value = json.loads(target.read_text(encoding="utf-8"))
        if not isinstance(value, dict):
            return result
        mode = value.get("control_mode")
        if mode in ("view-only", "single-controller"):
            result["control_mode"] = mode
        for key, low, high in (("fps", 1, 20), ("jpeg_quality", 20, 90)):
            raw = value.get(key)
            if isinstance(raw, int) and not isinstance(raw, bool):
                result[key] = max(low, min(high, raw))
    except (OSError, ValueError, TypeError):
        pass
    return result


def save_preferences(value: dict[str, Any], path: Path | None = None) -> None:
    """Atomically save the validated runtime preferences with owner-only permissions."""
    target = path or preferences_path()
    clean = {
        "fps": max(1, min(20, int(value["fps"]))),
        "jpeg_quality": max(20, min(90, int(value["jpeg_quality"]))),
        "control_mode": value["control_mode"] if value["control_mode"] in ("view-only", "single-controller") else "single-controller",
    }
    target.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    fd, temporary = tempfile.mkstemp(prefix=".runtime-", dir=target.parent)
    try:
        os.fchmod(fd, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            json.dump(clean, handle, indent=2)
            handle.write("\n")
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary, target)
    finally:
        try:
            os.unlink(temporary)
        except FileNotFoundError:
            pass
