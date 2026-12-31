from pocketremote.config import _bounded_int


def test_bounded_int_clamps(monkeypatch):
    monkeypatch.setenv("POCKETREMOTE_PORT", "70000")
    assert _bounded_int("POCKETREMOTE_PORT", 8765, 1, 65535) == 65535


def test_bounded_int_falls_back(monkeypatch):
    monkeypatch.setenv("POCKETREMOTE_PORT", "invalid")
    assert _bounded_int("POCKETREMOTE_PORT", 8765, 1, 65535) == 8765
