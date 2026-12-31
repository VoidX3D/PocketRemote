import asyncio
from pathlib import Path

import pytest
from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer

from pocketremote.library import safe_path, setup_library


def test_safe_path_rejects_traversal_hidden_and_symlinks(tmp_path):
    root = tmp_path / "share"
    root.mkdir()
    (root / "inside.txt").write_text("ok")
    outside = tmp_path / "outside.txt"
    outside.write_text("secret")
    (root / "link.txt").symlink_to(outside)
    assert safe_path(root, "inside.txt") == root / "inside.txt"
    for value in ("../outside.txt", "folder/../../outside.txt", ".env", "folder/.secret", "/etc/passwd", "link.txt"):
        with pytest.raises(web.HTTPException):
            safe_path(root, value)


def test_library_upload_folder_rename_delete_and_large_stream(tmp_path, monkeypatch):
    async def exercise():
        root = tmp_path / "share"
        root.mkdir()
        monkeypatch.setenv("POCKETREMOTE_SHARE", str(root))
        monkeypatch.setenv("POCKETREMOTE_MAX_UPLOAD_MB", "2")
        app = web.Application()
        setup_library(app, lambda request: {"role": "controller", "admin": True})
        client = TestClient(TestServer(app))
        await client.start_server()
        try:
            folder = await client.post("/api/library/folder", json={"path": "notes"})
            assert folder.status == 201
            payload = b"x" * (256 * 1024)
            uploaded = await client.put("/api/library/file?path=notes%2Flarge.bin", data=payload)
            assert uploaded.status == 201
            assert (root / "notes" / "large.bin").read_bytes() == payload
            renamed = await client.post("/api/library/rename", json={"source": "notes/large.bin", "destination": "notes/renamed.bin"})
            assert renamed.status == 200
            assert (root / "notes" / "renamed.bin").exists()
            listing = await client.get("/api/library?path=notes")
            assert listing.status == 200
            body = await listing.json()
            assert body["count"] == 1 and body["items"][0]["name"] == "renamed.bin"
            deleted = await client.delete("/api/library/file?path=notes%2Frenamed.bin")
            assert deleted.status == 200
            assert not (root / "notes" / "renamed.bin").exists()
            duplicate = await client.post("/api/library/folder", json={"path": "notes"})
            assert duplicate.status == 409
            traversal = await client.put("/api/library/file?path=..%2Fescape.bin", data=b"no")
            assert traversal.status == 403
        finally:
            await client.close()
    asyncio.run(exercise())


def test_library_rejects_viewer_writes(tmp_path, monkeypatch):
    async def exercise():
        root = tmp_path / "share"
        root.mkdir()
        monkeypatch.setenv("POCKETREMOTE_SHARE", str(root))
        app = web.Application()
        setup_library(app, lambda request: {"role": "viewer", "admin": False})
        client = TestClient(TestServer(app))
        await client.start_server()
        try:
            response = await client.put("/api/library/file?path=blocked.txt", data=b"no")
            assert response.status == 403
            assert not (root / "blocked.txt").exists()
        finally:
            await client.close()
    asyncio.run(exercise())


def test_library_auth_range_and_upload_limit(tmp_path, monkeypatch):
    async def exercise():
        root = tmp_path / "share"
        root.mkdir()
        (root / "video.mp4").write_bytes(b"0123456789")
        monkeypatch.setenv("POCKETREMOTE_SHARE", str(root))
        monkeypatch.setenv("POCKETREMOTE_MAX_UPLOAD_MB", "1")
        app = web.Application()
        setup_library(app, lambda request: None if request.headers.get("X-Session-Token") != "ok" else {"role": "controller", "admin": True})
        client = TestClient(TestServer(app))
        await client.start_server()
        try:
            assert (await client.get("/api/library")).status == 401
            headers = {"X-Session-Token": "ok"}
            ticket_response = await client.post("/api/library/ticket?path=video.mp4", headers=headers)
            assert ticket_response.status == 200
            media_url = (await ticket_response.json())["url"]
            ranged = await client.get(media_url, headers={"Range": "bytes=2-5"})
            assert ranged.status == 206
            assert await ranged.read() == b"2345"
            too_big = await client.put("/api/library/file?path=large.bin", data=b"z" * (1024 * 1024 + 1), headers=headers)
            assert too_big.status == 413
            assert not (root / "large.bin").exists()
        finally:
            await client.close()
    asyncio.run(exercise())
