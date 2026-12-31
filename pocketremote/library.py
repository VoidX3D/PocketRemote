"""Authenticated, root-confined shared-folder and media delivery endpoints."""
from __future__ import annotations

import mimetypes
import os
import secrets
import time
from pathlib import Path
from urllib.parse import quote

from aiohttp import web

WEB = Path(__file__).resolve().parent.parent / "web"
AUDIO = {".mp3", ".m4a", ".ogg", ".opus", ".flac", ".wav", ".aac", ".aiff", ".wma"}
VIDEO = {".mp4", ".m4v", ".mov", ".webm", ".mkv", ".avi", ".mpeg", ".mpg", ".3gp"}
IMAGE = {".jpg", ".jpeg", ".png", ".gif", ".webp", ".avif", ".bmp", ".heic", ".svg"}


def _share_root() -> Path:
    return Path(os.getenv("POCKETREMOTE_SHARE", "~/PocketShare")).expanduser().resolve()


def _upload_limit() -> int:
    try:
        value = int(os.getenv("POCKETREMOTE_MAX_UPLOAD_MB", "2048"))
    except ValueError:
        value = 2048
    return max(1, min(value, 10240)) * 1024 * 1024


def safe_path(root: Path, rel: str) -> Path:
    """Resolve a relative path below root, rejecting traversal and symlinks."""
    root = root.resolve()
    if not isinstance(rel, str) or "\x00" in rel:
        raise web.HTTPBadRequest(text="Invalid path.")
    # Do not silently normalize traversal or absolute paths into valid targets.
    candidate = Path(rel)
    if candidate.is_absolute() or any(part in (".", "..") or part.startswith(".") for part in candidate.parts if part not in ("",)):
        if rel in ("", "/"):
            candidate = Path()
        else:
            raise web.HTTPForbidden(text="Hidden paths and path traversal are not allowed.")
    current = root
    for part in candidate.parts:
        if part in ("", "."):
            continue
        current = current / part
        if current.is_symlink():
            raise web.HTTPForbidden(text="Symbolic links are not allowed in the shared library.")
    resolved = current.resolve(strict=False)
    if not resolved.is_relative_to(root):
        raise web.HTTPForbidden(text="Path is outside the shared folder.")
    return resolved


def _kind(path: Path) -> str:
    if path.is_dir():
        return "dir"
    suffix = path.suffix.lower()
    if suffix in AUDIO:
        return "audio"
    if suffix in VIDEO:
        return "video"
    if suffix in IMAGE:
        return "image"
    return "file"


def setup_library(app: web.Application, get_session) -> None:
    tickets: dict[str, tuple[Path, float]] = {}

    def need(request: web.Request, write: bool = False) -> dict:
        session = get_session(request)
        if not session:
            raise web.HTTPUnauthorized(text="Sign in first.")
        if write and session.get("role") != "controller" and not session.get("admin"):
            raise web.HTTPForbidden(text="This device is view-only.")
        return session

    async def listing(request: web.Request) -> web.Response:
        need(request)
        root = _share_root()
        folder = safe_path(root, request.query.get("path", ""))
        if not folder.is_dir():
            raise web.HTTPNotFound(text="Folder not found. Check POCKETREMOTE_SHARE.")
        items = []
        try:
            entries = list(folder.iterdir())
        except OSError as exc:
            raise web.HTTPForbidden(text=f"Cannot read this folder: {exc.strerror or 'permission denied'}")
        for entry in entries:
            try:
                real = safe_path(root, entry.relative_to(root).as_posix())
                stat = real.stat(follow_symlinks=False)
                if not (real.is_dir() or real.is_file()):
                    continue
                items.append({"name": real.name, "kind": _kind(real), "size": 0 if real.is_dir() else stat.st_size,
                              "modified": int(stat.st_mtime)})
            except (OSError, web.HTTPException):
                continue
        items.sort(key=lambda item: (item["kind"] != "dir", item["name"].casefold()))
        return web.json_response({"path": request.query.get("path", ""), "items": items, "count": len(items)})

    async def ticket(request: web.Request) -> web.Response:
        need(request)
        path = safe_path(_share_root(), request.query.get("path", ""))
        if not path.is_file():
            raise web.HTTPNotFound(text="File not found.")
        now = time.monotonic()
        for key in [key for key, value in tickets.items() if value[1] < now]:
            tickets.pop(key, None)
        key = secrets.token_urlsafe(24)
        tickets[key] = (path, now + 300)
        return web.json_response({"url": f"/media/{key}", "expires_in": 300})

    async def media(request: web.Request) -> web.StreamResponse:
        path, expires = tickets.get(request.match_info["key"], (None, 0))
        if path is None or expires < time.monotonic() or not path.is_file():
            tickets.pop(request.match_info["key"], None)
            raise web.HTTPNotFound(text="Media link expired or file is unavailable.")
        suffix = path.suffix.lower()
        inline = suffix in AUDIO or suffix in VIDEO or suffix in IMAGE
        content_type = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
        disposition = "inline" if inline else "attachment"
        headers = {"X-Content-Type-Options": "nosniff", "Content-Type": content_type,
                   "Content-Disposition": f"{disposition}; filename*=UTF-8''{quote(path.name)}",
                   "Cache-Control": "private, no-store"}
        return web.FileResponse(path, headers=headers)

    async def upload(request: web.Request) -> web.Response:
        need(request, write=True)
        root = _share_root()
        target = safe_path(root, request.query.get("path", ""))
        limit = _upload_limit()
        if target.exists() or not target.parent.is_dir():
            raise web.HTTPConflict(text="File already exists or destination folder is missing.")
        if target == root or not target.name:
            raise web.HTTPBadRequest(text="A filename is required.")
        temporary = target.parent / f".pocketremote-upload-{secrets.token_hex(12)}.part"
        size = 0
        try:
            with temporary.open("xb") as output:
                async for chunk in request.content.iter_chunked(1024 * 1024):
                    size += len(chunk)
                    if size > limit:
                        raise web.HTTPRequestEntityTooLarge(max_size=limit, actual_size=size)
                    output.write(chunk)
                output.flush()
                os.fsync(output.fileno())
            # Hard-link creation is atomic and fails if another client created the name.
            # Both paths are in the same directory/filesystem.
            try:
                os.link(temporary, target, follow_symlinks=False)
            except FileExistsError:
                raise web.HTTPConflict(text="A file with that name was created during upload.")
        except web.HTTPException:
            raise
        except OSError as exc:
            raise web.HTTPInternalServerError(text=f"Upload failed: {exc.strerror or 'filesystem error'}")
        finally:
            temporary.unlink(missing_ok=True)
        return web.json_response({"ok": True, "name": target.name, "size": size}, status=201)

    async def create_folder(request: web.Request) -> web.Response:
        need(request, write=True)
        try:
            data = await request.json()
        except Exception:
            raise web.HTTPBadRequest(text="Expected JSON with a folder path.")
        rel = data.get("path") if isinstance(data, dict) else None
        if not isinstance(rel, str) or not rel.strip():
            raise web.HTTPBadRequest(text="Folder path is required.")
        folder = safe_path(_share_root(), rel)
        try:
            folder.mkdir(parents=False, exist_ok=False, mode=0o700)
        except FileExistsError:
            raise web.HTTPConflict(text="A file or folder with that name already exists.")
        except FileNotFoundError:
            raise web.HTTPNotFound(text="Parent folder does not exist.")
        except OSError as exc:
            raise web.HTTPForbidden(text=f"Cannot create folder: {exc.strerror or 'permission denied'}")
        return web.json_response({"ok": True, "path": rel}, status=201)

    async def delete_file(request: web.Request) -> web.Response:
        need(request, write=True)
        path = safe_path(_share_root(), request.query.get("path", ""))
        if not path.exists():
            raise web.HTTPNotFound(text="File not found.")
        if path.is_dir():
            raise web.HTTPConflict(text="Deleting folders recursively is disabled. Remove files first.")
        try:
            path.unlink()
        except OSError as exc:
            raise web.HTTPForbidden(text=f"Cannot delete file: {exc.strerror or 'permission denied'}")
        for key, (ticket_path, _) in list(tickets.items()):
            if ticket_path == path:
                tickets.pop(key, None)
        return web.json_response({"ok": True})

    async def rename(request: web.Request) -> web.Response:
        need(request, write=True)
        try:
            data = await request.json()
        except Exception:
            raise web.HTTPBadRequest(text="Expected JSON with source and destination paths.")
        if not isinstance(data, dict) or not all(isinstance(data.get(key), str) and data[key] for key in ("source", "destination")):
            raise web.HTTPBadRequest(text="Source and destination paths are required.")
        root = _share_root()
        source = safe_path(root, data["source"])
        destination = safe_path(root, data["destination"])
        if source == root or destination == root:
            raise web.HTTPBadRequest(text="Cannot rename the shared root.")
        if not source.exists():
            raise web.HTTPNotFound(text="Source does not exist.")
        if destination.exists():
            raise web.HTTPConflict(text="Destination already exists.")
        if source.is_dir() and destination.is_relative_to(source):
            raise web.HTTPBadRequest(text="A folder cannot be moved inside itself.")
        if not destination.parent.is_dir():
            raise web.HTTPNotFound(text="Destination parent folder does not exist.")
        try:
            source.rename(destination)
        except OSError as exc:
            raise web.HTTPForbidden(text=f"Cannot rename item: {exc.strerror or 'filesystem error'}")
        return web.json_response({"ok": True, "path": data["destination"]})

    async def page(request: web.Request) -> web.StreamResponse:
        return web.FileResponse(WEB / "library.html")

    app.router.add_get("/library", page)
    app.router.add_get("/api/library", listing)
    app.router.add_post("/api/library/ticket", ticket)
    app.router.add_put("/api/library/file", upload)
    app.router.add_post("/api/library/folder", create_folder)
    app.router.add_delete("/api/library/file", delete_file)
    app.router.add_post("/api/library/rename", rename)
    app.router.add_get("/media/{key}", media)
