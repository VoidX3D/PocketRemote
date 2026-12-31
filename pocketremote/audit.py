"""Small privacy-conscious JSONL audit log for security-relevant events."""
import json
import os
import time
from pathlib import Path


def audit_path() -> Path:
    state_home = Path(os.getenv("XDG_STATE_HOME", str(Path.home() / ".local" / "state")))
    return state_home / "pocketremote" / "audit.jsonl"


def record(event: str, *, device_id: str | None = None, detail: str | None = None) -> None:
    """Append a bounded event. Never pass secrets, raw request bodies, or media data."""
    path = audit_path()
    try:
        path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
        row = {"ts": int(time.time()), "event": event[:48]}
        if device_id:
            row["device_id"] = device_id[:32]
        if detail:
            row["detail"] = detail[:120]
        fd = os.open(path, os.O_APPEND | os.O_CREAT | os.O_WRONLY, 0o600)
        with os.fdopen(fd, "a", encoding="utf-8") as stream:
            stream.write(json.dumps(row, separators=(",", ":")) + "\n")
    except OSError:
        # Logging failure must not crash remote control, but is visible in server logs.
        import logging
        logging.getLogger("pocketremote.audit").exception("Could not write audit log")


def recent_events(limit: int = 100) -> list[dict]:
    path = audit_path()
    try:
        lines = path.read_text(encoding="utf-8").splitlines()[-max(1, min(200, limit)):]
    except OSError:
        return []
    events = []
    for line in lines:
        try:
            item = json.loads(line)
            if isinstance(item, dict):
                events.append(item)
        except json.JSONDecodeError:
            continue
    return events
