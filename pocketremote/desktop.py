import io
from typing import Any
from PIL import Image
import mss
from pynput.mouse import Button, Controller as MouseController
from pynput.keyboard import Controller as KeyboardController, Key


class DesktopController:
    def __init__(self, max_width: int, jpeg_quality: int):
        self.max_width = max_width
        self.jpeg_quality = jpeg_quality
        self.mouse = MouseController()
        self.keyboard = KeyboardController()

    def capture_jpeg(self) -> tuple[bytes, int, int]:
        with mss.mss() as capture:
            monitor = capture.monitors[1] if len(capture.monitors) > 1 else capture.monitors[0]
            shot = capture.grab(monitor)
            image = Image.frombytes("RGB", shot.size, shot.rgb)
        width, height = image.size
        if width > self.max_width:
            image = image.resize((self.max_width, max(1, round(height * self.max_width / width))), Image.Resampling.LANCZOS)
        output = io.BytesIO()
        image.save(output, "JPEG", quality=self.jpeg_quality, optimize=True)
        return output.getvalue(), width, height

    def pointer(self, event: dict[str, Any], screen_w: int, screen_h: int) -> None:
        kind = event.get("kind")
        if kind == "move":
            self.mouse.position = (_coord(event.get("x"), screen_w), _coord(event.get("y"), screen_h))
        elif kind == "button":
            button = {"left": Button.left, "right": Button.right, "middle": Button.middle}.get(event.get("button", "left"))
            if button is not None:
                (self.mouse.press if event.get("pressed", True) else self.mouse.release)(button)
        elif kind == "scroll":
            dx = max(-4, min(4, int(event.get("dx", 0))))
            dy = max(-6, min(6, int(event.get("dy", 0))))
            self.mouse.scroll(dx, dy)

    def shortcut(self, name: str) -> None:
        # Explicit allowlist: no arbitrary command execution.
        combos = {
            "ALT_TAB": (Key.alt, Key.tab),
            "SUPER_D": (Key.cmd, "d"),
            "CTRL_L": (Key.ctrl, "l"),
        }
        combo = combos.get(name)
        if not combo:
            return
        pressed = []
        try:
            for key in combo:
                resolved = key if isinstance(key, Key) else key
                self.keyboard.press(resolved)
                pressed.append(resolved)
        finally:
            for key in reversed(pressed):
                self.keyboard.release(key)

    def key(self, event: dict[str, Any]) -> None:
        value = event.get("key")
        if not isinstance(value, str) or len(value) > 40:
            return
        key = _key_from_name(value)
        if key is not None:
            (self.keyboard.press if event.get("pressed", True) else self.keyboard.release)(key)


def _coord(value: Any, limit: int) -> int:
    try:
        number = float(value)
    except (TypeError, ValueError):
        return 0
    return int(max(0.0, min(1.0, number)) * max(0, limit - 1))


def _key_from_name(value: str):
    aliases = {
        "CTRL": Key.ctrl, "ALT": Key.alt, "SHIFT": Key.shift, "META": Key.cmd,
        "ENTER": Key.enter, "TAB": Key.tab, "ESC": Key.esc, "BACKSPACE": Key.backspace,
        "DELETE": Key.delete, "SPACE": Key.space, "UP": Key.up, "DOWN": Key.down,
        "LEFT": Key.left, "RIGHT": Key.right, "HOME": Key.home, "END": Key.end,
        "PAGEUP": Key.page_up, "PAGEDOWN": Key.page_down,
        "F1": Key.f1, "F2": Key.f2, "F3": Key.f3, "F4": Key.f4, "F5": Key.f5,
        "F6": Key.f6, "F7": Key.f7, "F8": Key.f8, "F9": Key.f9, "F10": Key.f10,
        "F11": Key.f11, "F12": Key.f12,
    }
    return aliases.get(value.upper(), value if len(value) == 1 else None)
