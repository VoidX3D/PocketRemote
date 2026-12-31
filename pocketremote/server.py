import asyncio
import hashlib
import hmac
import os
import time
from pathlib import Path
from aiohttp import web, WSMsgType
from .config import Settings
from .desktop import DesktopController
from .sessions import SessionStore, _safe_label
from .audit import record as audit_record, recent_events
from .network_info import get_network_info
from .library import setup_library
from .runtime_preferences import (
    defaults as default_preferences,
    load_preferences,
    save_preferences,
)
from .http_security import security_headers

ROOT = Path(__file__).resolve().parent.parent
WEB_DIR = ROOT / "web"
MAX_WS_MESSAGE = 16_384


def _session(request: web.Request) -> dict | None:
    token = request.headers.get("X-Session-Token", "")
    store: SessionStore = request.app["sessions"]
    return store.sessions.get(token) if store.valid(token) else None


async def index(request: web.Request) -> web.StreamResponse:
    return web.FileResponse(WEB_DIR / "index.html")


async def login(request: web.Request) -> web.Response:
    store: SessionStore = request.app["sessions"]
    ip = request.remote or "unknown"
    if not store.allow_login(ip):
        raise web.HTTPTooManyRequests(
            text="Too many attempts. Wait a minute and try again."
        )
    try:
        data = await request.json()
    except Exception:
        raise web.HTTPBadRequest(text="Expected JSON.")
    supplied = data.get("pin", "") if isinstance(data, dict) else ""
    device = (
        _safe_label(data.get("device", "Browser"))
        if isinstance(data, dict)
        else "Browser"
    )
    settings: Settings = request.app["settings"]
    if not isinstance(supplied, str) or not hmac.compare_digest(
        hashlib.sha256(supplied.encode()).digest(),
        hashlib.sha256(settings.pin.encode()).digest(),
    ):
        audit_record("login_failed")
        raise web.HTTPUnauthorized(text="Incorrect PIN.")
    token = store.issue(device, "controller", admin=True)
    audit_record(
        "login_succeeded", device_id=store.sessions[token]["id"], detail="host-admin"
    )
    return web.json_response(
        {"token": token, "expires_in": settings.session_ttl, "role": "controller"}
    )


async def create_pair_code(request: web.Request) -> web.Response:
    session = _session(request)
    if not session or not session.get("admin"):
        raise web.HTTPUnauthorized(text="Host administrator session required.")
    try:
        data = await request.json()
    except Exception:
        data = {}
    role = data.get("role", "viewer") if isinstance(data, dict) else "viewer"
    if role not in ("viewer", "controller"):
        raise web.HTTPBadRequest(text="Role must be viewer or controller.")
    result = request.app["sessions"].pair_code(role)
    audit_record("pair_code_created", detail=role)
    return web.json_response(result)


async def pair_device(request: web.Request) -> web.Response:
    store: SessionStore = request.app["sessions"]
    ip = request.remote or "unknown"
    if not store.allow_login(ip):
        raise web.HTTPTooManyRequests(
            text="Too many attempts. Wait a minute and try again."
        )
    try:
        data = await request.json()
    except Exception:
        raise web.HTTPBadRequest(text="Expected JSON.")
    code = str(data.get("code", "")) if isinstance(data, dict) else ""
    device = (
        _safe_label(data.get("device", "Phone")) if isinstance(data, dict) else "Phone"
    )
    token = store.redeem(code, device) if len(code) == 6 and code.isdigit() else None
    if not token:
        audit_record("pair_failed")
        raise web.HTTPUnauthorized(text="Pairing code is invalid or expired.")
    audit_record(
        "device_paired",
        device_id=store.sessions[token]["id"],
        detail=store.sessions[token]["role"],
    )
    return web.json_response(
        {"token": token, "expires_in": store.ttl, "role": store.sessions[token]["role"]}
    )


async def list_devices(request: web.Request) -> web.Response:
    session = _session(request)
    if not session or not session.get("admin"):
        raise web.HTTPUnauthorized(text="Host administrator session required.")
    return web.json_response({"devices": request.app["sessions"].devices()})


async def revoke_device(request: web.Request) -> web.Response:
    session = _session(request)
    if not session or not session.get("admin"):
        raise web.HTTPUnauthorized(text="Host administrator session required.")
    device_id = request.match_info.get("device_id", "")
    if not request.app["sessions"].revoke(device_id):
        raise web.HTTPNotFound(text="Paired device not found or cannot be revoked.")
    audit_record("device_revoked", device_id=device_id)
    return web.json_response({"ok": True})


async def settings_api(request: web.Request) -> web.Response:
    session = _session(request)
    if not session or not session.get("admin"):
        raise web.HTTPUnauthorized(text="Host administrator session required.")
    settings = request.app["runtime_settings"]
    if request.method == "GET":
        return web.json_response(settings)
    try:
        data = await request.json()
    except Exception:
        raise web.HTTPBadRequest(text="Expected JSON.")
    if not isinstance(data, dict):
        raise web.HTTPBadRequest(text="Expected settings object.")
    if "control_mode" in data:
        if data["control_mode"] not in ("view-only", "single-controller"):
            raise web.HTTPBadRequest(text="Unsupported control mode.")
        settings["control_mode"] = data["control_mode"]
    if "fps" in data:
        try:
            settings["fps"] = max(1, min(20, int(data["fps"])))
        except (TypeError, ValueError):
            raise web.HTTPBadRequest(text="FPS must be a number.")
    if "jpeg_quality" in data:
        try:
            settings["jpeg_quality"] = max(20, min(90, int(data["jpeg_quality"])))
        except (TypeError, ValueError):
            raise web.HTTPBadRequest(text="Quality must be a number.")
    request.app["desktop"].jpeg_quality = settings["jpeg_quality"]
    try:
        save_preferences(settings)
    except OSError:
        raise web.HTTPInternalServerError(
            text="Settings changed for this run but could not be saved."
        )
    return web.json_response(settings)


async def audit_api(request: web.Request) -> web.Response:
    session = _session(request)
    if not session or not session.get("admin"):
        raise web.HTTPUnauthorized(text="Host administrator session required.")
    try:
        limit = int(request.query.get("limit", "100"))
    except ValueError:
        limit = 100
    return web.json_response({"events": recent_events(limit)})


async def network_api(request: web.Request) -> web.Response:
    session = _session(request)
    if not session or not session.get("admin"):
        raise web.HTTPUnauthorized(text="Host administrator session required.")
    return web.json_response(await asyncio.to_thread(get_network_info))


async def health(request: web.Request) -> web.Response:
    return web.json_response(
        {"ok": True, "service": "PocketRemote", "version": "0.4.0"}
    )


async def desktop_ws(request: web.Request) -> web.StreamResponse:
    ws = web.WebSocketResponse(max_msg_size=MAX_WS_MESSAGE, heartbeat=25)
    await ws.prepare(request)
    store: SessionStore = request.app["sessions"]
    settings: Settings = request.app["settings"]
    controller: DesktopController = request.app["desktop"]
    try:
        first = await asyncio.wait_for(ws.receive(), timeout=5)
    except asyncio.TimeoutError:
        await ws.close(code=4001, message=b"Authentication timeout")
        return ws
    try:
        auth = first.json() if first.type == WSMsgType.TEXT else {}
    except Exception:
        auth = {}
    token = str(auth.get("token", "")) if isinstance(auth, dict) else ""
    if (
        not isinstance(auth, dict)
        or auth.get("type") != "auth"
        or not store.valid(token)
    ):
        await ws.send_json({"type": "auth_error", "message": "Login required."})
        await ws.close(code=4003, message=b"Unauthorized")
        return ws
    session = store.sessions[token]
    audit_record("websocket_connected", device_id=session["id"], detail=session["role"])
    runtime = request.app["runtime_settings"]
    role = session["role"]
    if runtime["control_mode"] == "view-only":
        role = "viewer"
    # Only one remote controller is active at a time. The laptop remains the host/authority.
    active = request.app["active_controller"]
    if role == "controller" and active is None:
        request.app["active_controller"] = token
        owns_control = True
    else:
        owns_control = False
        role = "viewer"
    await ws.send_json(
        {
            "type": "hello",
            "fps": runtime["fps"],
            "max_width": settings.max_width,
            "role": role,
            "control_mode": runtime["control_mode"],
        }
    )
    stream_options = {"fps": runtime["fps"]}
    capture_task = asyncio.create_task(
        _stream_screen(ws, controller, settings, stream_options, store, token)
    )
    try:
        async for message in ws:
            if not store.valid(token):
                await ws.close(code=4003, message=b"Session revoked or expired")
                break
            if message.type == WSMsgType.TEXT:
                try:
                    payload = message.json()
                except Exception:
                    continue
                if not isinstance(payload, dict):
                    continue
                try:
                    if (
                        payload.get("type") == "pointer"
                        and owns_control
                        and runtime["control_mode"] != "view-only"
                    ):
                        controller.pointer(
                            payload,
                            int(payload.get("screen_w", 1920)),
                            int(payload.get("screen_h", 1080)),
                        )
                    elif (
                        payload.get("type") == "key"
                        and owns_control
                        and runtime["control_mode"] != "view-only"
                    ):
                        controller.key(payload)
                    elif (
                        payload.get("type") == "shortcut"
                        and owns_control
                        and runtime["control_mode"] != "view-only"
                    ):
                        controller.shortcut(str(payload.get("name", "")))
                    elif payload.get("type") == "quality":
                        stream_options["fps"] = max(
                            1, min(20, int(payload.get("fps", runtime["fps"])))
                        )
                        await ws.send_json(
                            {"type": "quality_set", "fps": stream_options["fps"]}
                        )
                    elif payload.get("type") == "ping":
                        await ws.send_json(
                            {"type": "pong", "sent_at": payload.get("sent_at")}
                        )
                    elif payload.get("type") == "status":
                        await ws.send_json(
                            {
                                "type": "status",
                                "role": role,
                                "control_mode": runtime["control_mode"],
                            }
                        )
                except Exception as exc:
                    await ws.send_json(
                        {"type": "input_error", "message": str(exc)[:180]}
                    )
            elif message.type in (WSMsgType.ERROR, WSMsgType.CLOSE, WSMsgType.CLOSED):
                break
    finally:
        capture_task.cancel()
        try:
            await capture_task
        except (asyncio.CancelledError, Exception):
            pass
        audit_record("websocket_disconnected", device_id=session["id"])
        if owns_control and request.app["active_controller"] == token:
            request.app["active_controller"] = None
    return ws


async def _stream_screen(
    ws: web.WebSocketResponse,
    controller: DesktopController,
    settings: Settings,
    options: dict,
    store: SessionStore,
    token: str,
) -> None:
    while not ws.closed:
        # Revocation/expiry must stop screen delivery even if the client is idle.
        if not store.valid(token):
            await ws.close(code=4003, message=b"Session revoked or expired")
            return
        started = time.monotonic()
        interval = 1 / max(1, min(20, int(options.get("fps", settings.fps))))
        try:
            jpeg, width, height = await asyncio.to_thread(controller.capture_jpeg)
            await ws.send_bytes(jpeg)
            await ws.send_json(
                {
                    "type": "screen_meta",
                    "width": width,
                    "height": height,
                    "sent_at": time.time(),
                }
            )
        except asyncio.CancelledError:
            raise
        except Exception as exc:
            await ws.send_json({"type": "capture_error", "message": str(exc)[:180]})
            await asyncio.sleep(1)
        await asyncio.sleep(max(0.01, interval - (time.monotonic() - started)))


async def _cleanup_sessions(app: web.Application) -> None:
    while True:
        app["sessions"].prune()
        await asyncio.sleep(30)


async def on_startup(app: web.Application) -> None:
    app["cleanup_task"] = asyncio.create_task(_cleanup_sessions(app))


async def on_cleanup(app: web.Application) -> None:
    task = app.get("cleanup_task")
    if task:
        task.cancel()
        try:
            await task
        except asyncio.CancelledError:
            pass


def create_app(settings: Settings) -> web.Application:
    try:
        upload_limit = (
            max(1, min(10240, int(os.getenv("POCKETREMOTE_MAX_UPLOAD_MB", "2048"))))
            * 1024
            * 1024
        )
    except ValueError:
        upload_limit = 2048 * 1024 * 1024
    app = web.Application(client_max_size=upload_limit, middlewares=[security_headers])
    app["settings"] = settings
    app["runtime_settings"] = load_preferences(
        default_preferences(settings.fps, settings.jpeg_quality)
    )
    app["sessions"] = SessionStore(settings.session_ttl)
    app["desktop"] = DesktopController(settings.max_width, settings.jpeg_quality)
    app["active_controller"] = None
    app.router.add_get("/", index)
    app.router.add_post("/api/login", login)
    app.router.add_post("/api/pair-code", create_pair_code)
    app.router.add_post("/api/pair", pair_device)
    app.router.add_get("/api/devices", list_devices)
    app.router.add_delete("/api/devices/{device_id}", revoke_device)
    app.router.add_get("/api/settings", settings_api)
    app.router.add_post("/api/settings", settings_api)
    app.router.add_get("/api/health", health)
    app.router.add_get("/api/audit", audit_api)
    app.router.add_get("/api/network", network_api)
    app.router.add_get("/ws", desktop_ws)
    setup_library(app, _session)
    for filename in (
        "styles.css",
        "app.js",
        "manifest.webmanifest",
        "icon.svg",
        "library.css",
        "library.js",
        "library-ui.js",
    ):
        app.router.add_get(
            f"/{filename}",
            lambda request, name=filename: web.FileResponse(WEB_DIR / name),
        )
    app.on_startup.append(on_startup)
    app.on_cleanup.append(on_cleanup)
    return app


def run(settings: Settings) -> None:
    print(f"PocketRemote listening on http://{settings.host}:{settings.port}")
    if settings.host == "127.0.0.1":
        print(
            "Loopback-only mode. Set POCKETREMOTE_HOST=0.0.0.0 for trusted LAN access."
        )
    web.run_app(
        create_app(settings), host=settings.host, port=settings.port, print=None
    )
