from dataclasses import dataclass
import os
import secrets
import warnings


@dataclass(frozen=True)
class Settings:
    host: str
    port: int
    pin: str
    fps: int
    max_width: int
    jpeg_quality: int
    session_ttl: int

    @classmethod
    def from_env(cls, announce_pin: bool = True) -> "Settings":
        pin = os.getenv("POCKETREMOTE_PIN", "")
        if not pin or pin == "replace-this-with-a-long-random-secret":
            pin = secrets.token_urlsafe(24)
            warnings.warn("POCKETREMOTE_PIN unset: a temporary PIN was generated. Set a persistent PIN in .env.", RuntimeWarning)
            if announce_pin:
                print(f"Temporary PocketRemote PIN: {pin}")
        if len(pin) < 12:
            warnings.warn("POCKETREMOTE_PIN is shorter than 12 characters.", RuntimeWarning)
        return cls(
            host=os.getenv("POCKETREMOTE_HOST", "127.0.0.1"),
            port=_bounded_int("POCKETREMOTE_PORT", 8765, 1, 65535),
            pin=pin,
            fps=_bounded_int("POCKETREMOTE_FPS", 8, 1, 20),
            max_width=_bounded_int("POCKETREMOTE_MAX_WIDTH", 1440, 480, 2560),
            jpeg_quality=_bounded_int("POCKETREMOTE_JPEG_QUALITY", 65, 20, 90),
            session_ttl=_bounded_int("POCKETREMOTE_SESSION_TTL", 3600, 60, 86400),
        )


def _bounded_int(name: str, default: int, low: int, high: int) -> int:
    try:
        value = int(os.getenv(name, str(default)))
    except ValueError:
        value = default
    return max(low, min(high, value))
