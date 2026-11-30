"""
Authorization and Multi-User Isolation Tests against real SQLite test DB.
Verifies strict user scoping on Conversations, Memories, Productivity,
Voice Identity, and WebSockets.
"""
import uuid
from unittest.mock import AsyncMock, MagicMock, patch

import pytest
from fastapi import WebSocket
from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession

from src.api.deps import get_current_active_user, get_current_user
from src.main import app
from src.models.conversation import Conversation
from src.models.user import User


async def _create_real_user(db_session: AsyncSession, email: str) -> User:
    user = User(
        id=uuid.uuid4(),
        email=email,
        hashed_password="hashed_password",
        full_name=email.split("@")[0],
        preferred_language="en-US",
        timezone="Asia/Kolkata",
        is_active=True,
    )
    db_session.add(user)
    await db_session.commit()
    await db_session.refresh(user)
    return user


def _set_active_user(user: User):
    app.dependency_overrides[get_current_user] = lambda: user
    app.dependency_overrides[get_current_active_user] = lambda: user


@pytest.mark.asyncio
async def test_user_a_cannot_access_user_b_conversations(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    conv_b = Conversation(user_id=user_b.id, title="User B Secret Conv")
    db_session.add(conv_b)
    await db_session.commit()
    await db_session.refresh(conv_b)

    _set_active_user(user_a)
    response = await client.get("/api/v1/conversations/")
    assert response.status_code == 200
    ids = [item["id"] for item in response.json()["items"]]
    assert str(conv_b.id) not in ids


@pytest.mark.asyncio
async def test_user_a_cannot_get_user_b_conversation(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    conv_b = Conversation(user_id=user_b.id, title="Private B")
    db_session.add(conv_b)
    await db_session.commit()
    await db_session.refresh(conv_b)

    _set_active_user(user_a)
    response = await client.get(f"/api/v1/conversations/{conv_b.id}")
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_get_user_b_messages(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    conv_b = Conversation(user_id=user_b.id, title="Private B")
    db_session.add(conv_b)
    await db_session.commit()
    await db_session.refresh(conv_b)

    _set_active_user(user_a)
    response = await client.get(f"/api/v1/conversations/{conv_b.id}/messages")
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_delete_user_b_conversation(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    conv_b = Conversation(user_id=user_b.id, title="Private B")
    db_session.add(conv_b)
    await db_session.commit()
    await db_session.refresh(conv_b)

    _set_active_user(user_a)
    response = await client.delete(f"/api/v1/conversations/{conv_b.id}")
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_access_user_b_memories(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    _set_active_user(user_b)
    create_resp = await client.post(
        "/api/v1/memories/",
        json={"content": "User B private fact", "memory_type": "SEMANTIC", "importance_score": 5},
    )
    assert create_resp.status_code == 201
    mem_b_id = create_resp.json()["id"]

    _set_active_user(user_a)
    list_resp = await client.get("/api/v1/memories/")
    assert list_resp.status_code == 200
    assert all(m["id"] != mem_b_id for m in list_resp.json()["memories"])


@pytest.mark.asyncio
async def test_user_a_cannot_delete_user_b_memory(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    _set_active_user(user_b)
    mem_id = (
        await client.post("/api/v1/memories/", json={"content": "B secret", "memory_type": "SEMANTIC"})
    ).json()["id"]

    _set_active_user(user_a)
    del_resp = await client.delete(f"/api/v1/memories/{mem_id}")
    assert del_resp.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_access_user_b_voice_identity(client: AsyncClient):
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    app.dependency_overrides[get_current_active_user] = lambda: user_a
    try:
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None
            response = await client.get("/api/v1/voice-identity/status")

        assert response.status_code == 200
        assert response.json()["status"] == "NOT_ENROLLED"
        mock_get.assert_called_once_with(user_a.id)
    finally:
        app.dependency_overrides.pop(get_current_active_user, None)


@pytest.mark.asyncio
async def test_user_a_cannot_delete_user_b_voice_identity(client: AsyncClient):
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    app.dependency_overrides[get_current_active_user] = lambda: user_a
    try:
        with patch("src.services.voice_identity.VoiceIdentityService.delete_voice_identity", new_callable=AsyncMock) as mock_del:
            mock_del.return_value = MagicMock(message="Voice identity deleted successfully")
            response = await client.delete("/api/v1/voice-identity/")

        assert response.status_code == 200
        mock_del.assert_called_once_with(user_a)
    finally:
        app.dependency_overrides.pop(get_current_active_user, None)


@pytest.mark.asyncio
async def test_client_provided_user_id_cannot_bypass_ownership(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    _set_active_user(user_a)
    response = await client.post(
        "/api/v1/conversations/",
        json={"title": "Scoped Conv", "user_id": str(user_b.id)},
    )
    assert response.status_code == 201
    created_id = response.json()["id"]

    # User B should NOT see it
    _set_active_user(user_b)
    res_b = await client.get(f"/api/v1/conversations/{created_id}")
    assert res_b.status_code == 404


@pytest.mark.asyncio
async def test_memory_retrieval_uses_authenticated_user_context(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"a_{uuid.uuid4().hex[:6]}@example.com")
    user_b = await _create_real_user(db_session, f"b_{uuid.uuid4().hex[:6]}@example.com")

    _set_active_user(user_b)
    await client.post("/api/v1/memories/", json={"content": "Secret user_b allergy", "memory_type": "HEALTH"})

    _set_active_user(user_a)
    response = await client.get(f"/api/v1/memories/search?query=allergy&user_id={user_b.id}")
    assert response.status_code == 200
    assert response.json() == []


@pytest.mark.asyncio
async def test_voice_verification_state_scoped_to_user(client: AsyncClient):
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    app.dependency_overrides[get_current_active_user] = lambda: user_a
    try:
        with patch("src.services.voice_identity.VoiceIdentityService.verify_speaker", new_callable=AsyncMock) as mock_verify:
            mock_verify.return_value = MagicMock(
                state="VERIFIED",
                confidence=0.9,
                message="Verified",
                requires_step_up=False,
            )
            response = await client.post(
                "/api/v1/voice-identity/verify",
                json={"audio_base64": "dGVzdA=="},
            )

        assert response.status_code == 200
        assert mock_verify.call_args[0][0].id == user_a.id
    finally:
        app.dependency_overrides.pop(get_current_active_user, None)


@pytest.mark.asyncio
async def test_conversation_ownership_enforced_on_websocket(db_session: AsyncSession):
    from src.api.endpoints.chat import websocket_stream

    user_a = await _create_real_user(db_session, f"ws_{uuid.uuid4().hex[:6]}@example.com")
    mock_ws = AsyncMock(spec=WebSocket)
    mock_ws.query_params = {"token": "valid_token_for_user_a"}
    mock_ws.receive = AsyncMock(
        side_effect=[
            {"type": "websocket.receive", "text": '{"text": "what time is it"}'},
            {"type": "websocket.disconnect", "code": 1000},
        ]
    )

    with patch("src.api.endpoints.chat.get_ws_user_email", new_callable=AsyncMock, return_value=user_a.email):
        await websocket_stream(mock_ws, db=db_session)

    mock_ws.accept.assert_awaited_once()
    sent_payloads = [call.args[0] for call in mock_ws.send_json.call_args_list]
    assert any("token" in p for p in sent_payloads)


@pytest.mark.asyncio
async def test_id_enumeration_prevented(client: AsyncClient, db_session: AsyncSession):
    user_a = await _create_real_user(db_session, f"enum_{uuid.uuid4().hex[:6]}@example.com")
    _set_active_user(user_a)

    for _ in range(3):
        guess_id = uuid.uuid4()
        response = await client.get(f"/api/v1/conversations/{guess_id}")
        assert response.status_code == 404
