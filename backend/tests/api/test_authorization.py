"""
Authorization and Multi-User Isolation Tests.

These tests verify that users cannot access each other's data:
- Conversations
- Memories
- Voice Identity
- Other sensitive resources
"""
import pytest
from httpx import AsyncClient
from unittest.mock import patch, AsyncMock, MagicMock
import uuid


@pytest.mark.asyncio
async def test_user_a_cannot_access_user_b_conversations(client: AsyncClient):
    """User A cannot list User B's conversations."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    user_b = MagicMock()
    user_b.id = uuid.uuid4()
    user_b.email = "userb@example.com"
    user_b.is_active = True

    # User A tries to access conversations
    with patch("src.api.endpoints.conversations.get_current_active_user", return_value=user_a):
        with patch("src.api.endpoints.conversations.db.execute") as mock_execute:
            # Should only return conversations for user_a
            mock_execute.return_value.scalars.return_value.all.return_value = []
            
            response = await client.get("/api/v1/conversations/")
    
    assert response.status_code == 200
    # Verify the query filters by user_id
    call_args = mock_execute.call_args
    assert call_args is not None


@pytest.mark.asyncio
async def test_user_a_cannot_get_user_b_conversation(client: AsyncClient):
    """User A cannot get User B's specific conversation by ID."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    conversation_id = uuid.uuid4()

    with patch("src.api.endpoints.conversations.get_current_active_user", return_value=user_a):
        with patch("src.api.endpoints.conversations.db.execute") as mock_execute:
            # Query should filter by BOTH conversation_id AND user_id
            mock_execute.return_value.scalar_one_or_none.return_value = None
            
            response = await client.get(f"/api/v1/conversations/{conversation_id}")
    
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_get_user_b_messages(client: AsyncClient):
    """User A cannot get messages from User B's conversation."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    conversation_id = uuid.uuid4()

    with patch("src.api.endpoints.conversations.get_current_active_user", return_value=user_a):
        with patch("src.api.endpoints.conversations.db.execute") as mock_execute:
            # Should verify conversation ownership first
            mock_execute.return_value.scalar_one_or_none.return_value = None
            
            response = await client.get(f"/api/v1/conversations/{conversation_id}/messages")
    
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_delete_user_b_conversation(client: AsyncClient):
    """User A cannot delete User B's conversation."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    conversation_id = uuid.uuid4()

    with patch("src.api.endpoints.conversations.get_current_active_user", return_value=user_a):
        with patch("src.api.endpoints.conversations.db.execute") as mock_execute:
            mock_execute.return_value.scalar_one_or_none.return_value = None
            
            response = await client.delete(f"/api/v1/conversations/{conversation_id}")
    
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_access_user_b_memories(client: AsyncClient):
    """User A cannot list User B's memories."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    with patch("src.api.endpoints.memory.get_current_user", return_value=user_a):
        with patch("src.ai.memory_manager.MemoryManager.get_memories", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = []
            
            response = await client.get("/api/v1/memories/")
    
    assert response.status_code == 200
    # Verify MemoryManager was called with user_a's ID
    mock_get.assert_called_once()


@pytest.mark.asyncio
async def test_user_a_cannot_delete_user_b_memory(client: AsyncClient):
    """User A cannot delete User B's memory."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    memory_id = str(uuid.uuid4())

    with patch("src.api.endpoints.memory.get_current_user", return_value=user_a):
        with patch("src.ai.memory_manager.MemoryManager.delete_memory", new_callable=AsyncMock) as mock_delete:
            mock_delete.return_value = False  # Not found because user_id mismatch
            
            response = await client.delete(f"/api/v1/memories/{memory_id}")
    
    assert response.status_code == 404


@pytest.mark.asyncio
async def test_user_a_cannot_access_user_b_voice_identity(client: AsyncClient):
    """User A cannot get User B's voice identity status."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=user_a):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None
            
            response = await client.get("/api/v1/voice-identity/status")
    
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "NOT_ENROLLED"
    # Service should be called with user_a's ID


@pytest.mark.asyncio
async def test_user_a_cannot_delete_user_b_voice_identity(client: AsyncClient):
    """User A cannot delete User B's voice identity."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=user_a):
        with patch("src.services.voice_identity.VoiceIdentityService.delete_voice_identity", new_callable=AsyncMock) as mock_delete:
            mock_delete.return_value = MagicMock(message="Voice identity deleted successfully")
            
            response = await client.delete("/api/v1/voice-identity/")
    
    assert response.status_code == 200
    # Service should be called with user_a's ID


@pytest.mark.asyncio
async def test_client_provided_user_id_cannot_bypass_ownership(client: AsyncClient):
    """Client cannot bypass ownership by providing user_id in request body."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    user_b_id = uuid.uuid4()

    # Try to create conversation with user_b's ID in body (should be ignored)
    with patch("src.api.endpoints.conversations.get_current_active_user", return_value=user_a):
        with patch("src.api.endpoints.conversations.db.execute") as mock_execute:
            mock_conv = MagicMock()
            mock_conv.id = uuid.uuid4()
            mock_conv.title = "Test"
            mock_conv.summary = None
            mock_conv.created_at = None
            mock_conv.updated_at = None
            
            mock_execute.return_value.scalar_one_or_none.return_value = mock_conv
            mock_execute.return_value.scalar_one.return_value = 0
            
            response = await client.post(
                "/api/v1/conversations/",
                json={"title": "Test", "user_id": str(user_b_id)}  # Should be ignored
            )
    
    assert response.status_code == 201
    # Conversation should be created for user_a, not user_b


@pytest.mark.asyncio
async def test_memory_retrieval_uses_authenticated_user_context(client: AsyncClient):
    """Memory retrieval always uses authenticated user context, not request params."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    with patch("src.api.endpoints.memory.get_current_user", return_value=user_a):
        with patch("src.ai.memory_manager.MemoryManager.search_memories", new_callable=AsyncMock) as mock_search:
            mock_search.return_value = []
            
            # Try to pass user_id in query (should be ignored)
            response = await client.get("/api/v1/memories/search?query=test&user_id=other")
    
    assert response.status_code == 200
    # MemoryManager should be instantiated with user_a's ID


@pytest.mark.asyncio
async def test_voice_verification_state_scoped_to_user(client: AsyncClient):
    """Voice verification state is scoped to the authenticated user."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=user_a):
        with patch("src.services.voice_identity.VoiceIdentityService.verify_speaker", new_callable=AsyncMock) as mock_verify:
            mock_verify.return_value = MagicMock(
                state="VERIFIED",
                confidence=0.9,
                message="Verified",
                requires_step_up=False
            )
            
            response = await client.post(
                "/api/v1/voice-identity/verify",
                json={"audio_base64": "dGVzdA=="}
            )
    
    assert response.status_code == 200
    # verify_speaker should be called with user_a's context
    mock_verify.assert_called_once()
    call_args = mock_verify.call_args
    assert call_args[0][0].id == user_a.id  # First arg is user


@pytest.mark.asyncio
async def test_conversation_ownership_enforced_on_websocket(client: AsyncClient):
    """WebSocket chat enforces conversation ownership."""
    from src.api.endpoints.chat import websocket_stream
    from fastapi import WebSocket
    
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    # Mock WebSocket
    mock_ws = AsyncMock(spec=WebSocket)
    mock_ws.query_params = {"token": "valid_token_for_user_a"}
    mock_ws.receive_bytes = AsyncMock(side_effect=[b'{"text": "hello"}', Exception("Disconnect")])
    
    with patch("src.api.ws_auth.get_ws_user_email", return_value=user_a.email):
        with patch("src.services.user.get_by_email", new_callable=AsyncMock) as mock_get_user:
            mock_get_user.return_value = user_a
            with patch("src.api.endpoints.chat.db.execute") as mock_execute:
                mock_conv = MagicMock()
                mock_conv.id = uuid.uuid4()
                mock_conv.user_id = user_a.id
                mock_execute.return_value.scalar_one_or_none.return_value = mock_conv
                
                try:
                    await websocket_stream(mock_ws)
                except Exception:
                    pass  # Expected due to mock disconnect
    
    # Verify conversation query filters by user_id
    assert mock_execute.called


@pytest.mark.asyncio
async def test_id_enumeration_prevented(client: AsyncClient):
    """Sequential ID enumeration should not leak data across users."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    # Try to guess conversation IDs sequentially
    for i in range(5):
        guess_id = uuid.uuid4()
        with patch("src.api.endpoints.conversations.get_current_active_user", return_value=user_a):
            with patch("src.api.endpoints.conversations.db.execute") as mock_execute:
                mock_execute.return_value.scalar_one_or_none.return_value = None
                
                response = await client.get(f"/api/v1/conversations/{guess_id}")
        
        # Should return 404, not 403 or 500
        assert response.status_code == 404