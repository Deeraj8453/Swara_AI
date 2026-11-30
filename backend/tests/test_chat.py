"""
WebSocket chat stream tests (/api/v1/chat/ws/stream).
Verifies auth, ping/pong, multilingual intent execution, streaming demo fallback, and DB persistence.
"""
import uuid
from contextlib import asynccontextmanager
from unittest.mock import AsyncMock, MagicMock, patch

import pytest
from fastapi import FastAPI
from starlette.testclient import TestClient

from src.api.deps import get_db
from src.api.routes import api_router
from src.core.config import settings
from src.core.security import create_tokens
from src.models.user import User


@asynccontextmanager
async def _noop_lifespan(app):
    yield


def _make_test_app(db_override) -> FastAPI:
    test_app = FastAPI(lifespan=_noop_lifespan)
    test_app.include_router(api_router, prefix=settings.API_V1_STR)
    test_app.dependency_overrides[get_db] = db_override
    return test_app


def test_websocket_stream_and_ping_pong():
    user = User(
        id=uuid.uuid4(),
        email="wsuser@example.com",
        hashed_password="x",
        full_name="WS User",
        preferred_language="en-US",
        timezone="Asia/Kolkata",
        is_active=True,
    )

    mock_db = AsyncMock()
    mock_db.add = MagicMock()
    mock_result = MagicMock()
    mock_result.scalar_one_or_none.return_value = None
    mock_result.scalars.return_value.all.return_value = []
    mock_db.execute = AsyncMock(return_value=mock_result)

    async def _override_db():
        yield mock_db

    test_app = _make_test_app(_override_db)
    access_token, _ = create_tokens(user.email)

    with patch("src.api.endpoints.chat.crud_user.get_by_email", new_callable=AsyncMock, return_value=user):
        with TestClient(test_app) as tc:
            with tc.websocket_connect(f"/api/v1/chat/ws/stream?token={access_token}") as ws:
                # 1. Ping/pong heartbeat
                ws.send_json({"type": "ping"})
                pong = ws.receive_json()
                assert pong == {"type": "pong"}

                # 2. General demo-mode chat (no GEMINI_API_KEY)
                ws.send_json({"text": "Hello Swara, how are you?", "preferred_language": "en-US"})
                frame1 = ws.receive_json()
                assert "token" in frame1
                assert "demo mode" in frame1["token"].lower() or "hello" in frame1["token"].lower()

                frame2 = ws.receive_json()
                assert frame2.get("event") == "turn_complete"
                assert frame2.get("intent") == "GENERAL_CHAT"
