import secrets
import time
from collections import defaultdict, deque


class SessionStore:
    """Short-lived sessions and one-time, short-lived device pairing codes."""
    def __init__(self, ttl: int):
        self.ttl = ttl
        self.sessions: dict[str, dict] = {}
        self.pair_codes: dict[str, dict] = {}
        self.attempts: dict[str, deque[float]] = defaultdict(deque)

    def allow_login(self, ip: str) -> bool:
        now = time.monotonic()
        bucket = self.attempts[ip]
        while bucket and now - bucket[0] > 60:
            bucket.popleft()
        if len(bucket) >= 8:
            return False
        bucket.append(now)
        return True

    def issue(self, device: str = "Browser", role: str = "controller", admin: bool = False) -> str:
        token = secrets.token_urlsafe(32)
        now_mono, now_wall = time.monotonic(), time.time()
        self.sessions[token] = {"id": secrets.token_hex(4), "expires": now_mono + self.ttl,
                                "hard_expires": now_mono + 86400,
                                "device": _safe_label(device), "role": role,
                                "created": now_wall, "last_seen": now_wall, "admin": admin}
        return token

    def valid(self, token: str) -> bool:
        session = self.sessions.get(token)
        now = time.monotonic()
        if not session or session["expires"] < now or session.get("hard_expires", session["expires"]) < now:
            self.sessions.pop(token, None)
            return False
        # Sliding idle timeout keeps an actively used session alive, with a strict 24-hour cap.
        session["expires"] = min(now + self.ttl, session.get("hard_expires", now + self.ttl))
        session["last_seen"] = time.time()
        return True

    def pair_code(self, role: str = "viewer") -> dict:
        self.prune()
        code = f"{secrets.randbelow(1_000_000):06d}"
        while code in self.pair_codes:
            code = f"{secrets.randbelow(1_000_000):06d}"
        expires = time.monotonic() + 120
        self.pair_codes[code] = {"expires": expires, "role": role}
        return {"code": code, "expires_in": 120}

    def redeem(self, code: str, device: str) -> str | None:
        item = self.pair_codes.pop(code, None)
        if not item or item["expires"] < time.monotonic():
            return None
        return self.issue(device, item["role"], admin=False)

    def devices(self) -> list[dict]:
        self.prune()
        return [{"id": s["id"], "device": s["device"], "role": s["role"],
                 "admin": s["admin"], "created": int(s["created"]), "last_seen": int(s["last_seen"])}
                for s in self.sessions.values()]

    def revoke(self, device_id: str) -> bool:
        for token, session in list(self.sessions.items()):
            if session["id"] == device_id and not session["admin"]:
                self.sessions.pop(token, None)
                return True
        return False

    def prune(self) -> None:
        now = time.monotonic()
        for token, session in list(self.sessions.items()):
            if session["expires"] < now:
                self.sessions.pop(token, None)
        for code, item in list(self.pair_codes.items()):
            if item["expires"] < now:
                self.pair_codes.pop(code, None)


def _safe_label(value) -> str:
    if not isinstance(value, str):
        return "Browser"
    value = " ".join(value.split())[:40]
    return value or "Browser"
