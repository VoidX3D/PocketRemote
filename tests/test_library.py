import pytest
from aiohttp import web
from pocketremote.library import safe_path


def test_safe_path(tmp_path):
    root = tmp_path.resolve()
    assert safe_path(root, "a/b.mp3") == root / "a/b.mp3"
    for bad in ("../x", ".env", "a/../../x"):
        with pytest.raises(web.HTTPForbidden):
            safe_path(root, bad)


def test_library_lists_media_types_and_serves_video_inline(tmp_path, monkeypatch):
    import asyncio
    from aiohttp.test_utils import TestClient, TestServer
    from pocketremote.library import setup_library

    async def exercise():
        root = tmp_path / "share"
        root.mkdir()
        (root / "song.mp3").write_bytes(b"audio")
        (root / "clip.mp4").write_bytes(b"video")
        (root / "cover.jpg").write_bytes(b"image")
        (root / "notes.txt").write_text("hello")
        monkeypatch.setenv("POCKETREMOTE_SHARE", str(root))
        app = web.Application()
        setup_library(app, lambda request: {"role": "controller", "admin": True})
        client = TestClient(TestServer(app))
        await client.start_server()
        try:
            response = await client.get("/api/library")
            assert response.status == 200
            items = {item["name"]: item["kind"] for item in (await response.json())["items"]}
            assert items == {"song.mp3": "audio", "clip.mp4": "video", "cover.jpg": "image", "notes.txt": "file"}
            ticket = await client.post("/api/library/ticket?path=clip.mp4")
            url = (await ticket.json())["url"]
            media = await client.get(url)
            assert media.status == 200
            assert media.headers["Content-Type"].startswith("video/mp4")
            assert media.headers["Content-Disposition"].startswith("inline;")
        finally:
            await client.close()

    asyncio.run(exercise())
