"""
WebSocket chat stream tests.
Mocks the AIRouter to avoid any real API calls or Redis connections.
Uses a minimal test_app with a no-op lifespan to bypass Redis/FastAPILimiter startup.
"""
import pytest
from contextlib import asynccontextmanager
from unittest.mock import patch, AsyncMock
from fastapi import FastAPI
from starlette.testclient import TestClient

from src.api.routes import api_router
from src.core.config import settings


@asynccontextmanager
async def _noop_lifespan(app):
    yield


def _make_test_app() -> FastAPI:
    """Create an isolated FastAPI app without Redis startup."""
    test_app = FastAPI(lifespan=_noop_lifespan)
    test_app.include_router(api_router, prefix=settings.API_V1_STR)
    return test_app

@pytest.mark.skip(reason="Requires full database mocking now")
def test_websocket_stream():
    """WebSocket /chat/ws/stream yields token frames and a turn_complete event."""

    async def mock_route_and_stream(self, system_prompt, history, user_input):
        yield "Hello"
        yield " world"

    def _mock_init(self):
        """Skip GeminiProvider construction — no API key needed in tests."""
        pass

    test_app = _make_test_app()

    with patch("src.ai.router.AIRouter.__init__", _mock_init), \
         patch("src.ai.router.AIRouter.route_and_stream", mock_route_and_stream):
        with TestClient(test_app) as tc:
            with tc.websocket_connect("/api/v1/chat/ws/stream") as ws:
                ws.send_json({"text": "Hello AI!"})

                frame1 = ws.receive_json()
                assert frame1.get("token") == "Hello", f"Unexpected frame1: {frame1}"

                frame2 = ws.receive_json()
                assert frame2.get("token") == " world", f"Unexpected frame2: {frame2}"

                frame3 = ws.receive_json()
                assert frame3.get("event") == "turn_complete", f"Unexpected frame3: {frame3}"
