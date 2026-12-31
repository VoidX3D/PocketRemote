import json
from pathlib import Path
from pocketremote.runtime_preferences import load_preferences, save_preferences


def test_load_bounds_and_ignores_unknown(tmp_path: Path):
    path = tmp_path / "runtime.json"
    path.write_text(json.dumps({"fps": 100, "jpeg_quality": 1, "control_mode": "view-only", "secret": "ignore"}))
    result = load_preferences({"fps": 8, "jpeg_quality": 65, "control_mode": "single-controller"}, path)
    assert result == {"fps": 20, "jpeg_quality": 20, "control_mode": "view-only"}


def test_save_is_readable_and_reloads(tmp_path: Path):
    path = tmp_path / "prefs" / "runtime.json"
    expected = {"fps": 12, "jpeg_quality": 70, "control_mode": "view-only"}
    save_preferences(expected, path)
    assert load_preferences({}, path) == expected
    assert path.stat().st_mode & 0o077 == 0


def test_corrupt_file_uses_fallback(tmp_path: Path):
    path = tmp_path / "runtime.json"
    path.write_text("{")
    fallback = {"fps": 8, "jpeg_quality": 65, "control_mode": "single-controller"}
    assert load_preferences(fallback, path) == fallback
