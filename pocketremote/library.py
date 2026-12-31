"""Share one folder (local disk, NAS mount or rclone mount) with paired devices."""
import os, secrets, time, mimetypes
from pathlib import Path
from urllib.parse import quote
from aiohttp import web

WEB = Path(__file__).resolve().parent.parent / "web"
AUDIO = {".mp3", ".m4a", ".ogg", ".opus", ".flac", ".wav", ".aac", ".aiff", ".wma"}
VIDEO = {".mp4", ".m4v", ".mov", ".webm", ".mkv", ".avi", ".mpeg", ".mpg", ".3gp"}
IMAGE = {".jpg", ".jpeg", ".png", ".gif", ".webp", ".avif", ".bmp", ".heic", ".svg"}


def safe_path(root: Path, rel: str) -> Path:
    """Resolve rel inside root; reject escapes (including symlinks) and hidden names."""
    path = (root / rel.lstrip("/")).resolve()
    if not path.is_relative_to(root) or any(p.startswith(".") for p in path.relative_to(root).parts):
        raise web.HTTPForbidden(text="Path is outside the shared folder.")
    return path


def setup_library(app: web.Application, get_session) -> None:
    root = Path(os.getenv("POCKETREMOTE_SHARE", "~/PocketShare")).expanduser().resolve()
    limit = int(os.getenv("POCKETREMOTE_MAX_UPLOAD_MB", "2048")) * 1024 * 1024
    tickets: dict[str, tuple[Path, float]] = {}

    def need(request, write=False):
        session = get_session(request)
        if not session:
            raise web.HTTPUnauthorized(text="Sign in first.")
        if write and session["role"] != "controller":
            raise web.HTTPForbidden(text="This device is view-only.")

    async def listing(request):
        need(request)
        folder = safe_path(root, request.query.get("path", ""))
        if not folder.is_dir():
            raise web.HTTPNotFound(text="Folder not found. Set POCKETREMOTE_SHARE to an existing folder.")
        items = []
        for p in folder.iterdir():
            try:
                real = safe_path(root, str(p.relative_to(root)))
                kind = "dir" if real.is_dir() else "audio" if p.suffix.lower() in AUDIO else "video" if p.suffix.lower() in VIDEO else "image" if p.suffix.lower() in IMAGE else "file"
                items.append({"name": p.name, "kind": kind, "size": real.stat().st_size})
            except (OSError, web.HTTPForbidden):
                continue
        items.sort(key=lambda i: (i["kind"] != "dir", i["name"].lower()))
        return web.json_response({"items": items})

    async def ticket(request):
        need(request)
        path = safe_path(root, request.query.get("path", ""))
        if not path.is_file():
            raise web.HTTPNotFound(text="File not found.")
        now = time.monotonic()
        for key in [k for k, v in tickets.items() if v[1] < now]:
            del tickets[key]
        key = secrets.token_urlsafe(24)
        tickets[key] = (path, now + 3600)
        return web.json_response({"url": f"/media/{key}"})

    async def media(request):
        path, expires = tickets.get(request.match_info["key"], (None, 0))
        if path is None or expires < time.monotonic():
            raise web.HTTPNotFound(text="Link expired.")
        suffix = path.suffix.lower()
        inline = suffix in AUDIO or suffix in VIDEO or suffix in IMAGE
        content_type = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
        headers = {"X-Content-Type-Options": "nosniff", "Content-Type": content_type}
        disposition = "inline" if inline else "attachment"
        headers["Content-Disposition"] = f"{disposition}; filename*=UTF-8''{quote(path.name)}"
        return web.FileResponse(path, headers=headers)  # supports Range, so seeking works

    async def upload(request):
        need(request, write=True)
        target = safe_path(root, request.query.get("path", ""))
        if target.exists() or not target.parent.is_dir():
            raise web.HTTPConflict(text="That file already exists or the folder is missing.")
        part = target.parent / f".upload-{secrets.token_hex(8)}"
        size = 0
        try:
            with part.open("wb") as out:
                async for chunk in request.content.iter_chunked(1 << 20):
                    size += len(chunk)
                    if size > limit:
                        raise web.HTTPRequestEntityTooLarge(max_size=limit, actual_size=size)
                    out.write(chunk)
            part.rename(target)
        finally:
            part.unlink(missing_ok=True)
        return web.json_response({"ok": True})

    async def page(request):
        return web.FileResponse(WEB / "library.html")

    app.router.add_get("/library", page)
    app.router.add_get("/api/library", listing)
    app.router.add_post("/api/library/ticket", ticket)
    app.router.add_put("/api/library/file", upload)
    app.router.add_get("/media/{key}", media)
