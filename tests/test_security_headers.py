import asyncio
from types import SimpleNamespace
from aiohttp import web
from pocketremote.http_security import security_headers


def test_security_headers_and_api_no_store():
    async def run():
        request = SimpleNamespace(path="/api/health")
        async def handler(_):
            return web.Response(text="ok")
        response = await security_headers(request, handler)
        assert response.headers["X-Content-Type-Options"] == "nosniff"
        assert response.headers["Referrer-Policy"] == "no-referrer"
        assert response.headers["X-Frame-Options"] == "DENY"
        assert response.headers["Permissions-Policy"] == "camera=(), microphone=(), geolocation=()"
        assert response.headers["Cache-Control"] == "no-store"
    asyncio.run(run())
