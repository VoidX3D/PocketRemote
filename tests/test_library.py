import pytest
from aiohttp import web
from pocketremote.library import safe_path


def test_safe_path(tmp_path):
    root = tmp_path.resolve()
    assert safe_path(root, "a/b.mp3") == root / "a/b.mp3"
    for bad in ("../x", ".env", "a/../../x"):
        with pytest.raises(web.HTTPForbidden):
            safe_path(root, bad)
