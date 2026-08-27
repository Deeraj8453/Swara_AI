import pytest
from httpx import AsyncClient
from unittest.mock import MagicMock
import uuid
from src.main import app
from src.api.deps import get_current_active_user, get_db
from src.models.conversation import Conversation, Message
from src.models.user import User

# Setup mock user
mock_user = MagicMock()
mock_user.id = uuid.uuid4()
mock_user.email = "test@example.com"
mock_user.is_active = True

async def override_get_current_active_user():
    return mock_user

@pytest.fixture(autouse=True)
def override_user_dependency():
    app.dependency_overrides[get_current_active_user] = override_get_current_active_user
    yield
    app.dependency_overrides.pop(get_current_active_user, None)

@pytest.mark.asyncio
async def test_create_conversation(client: AsyncClient, db_session):
    """POST /api/v1/conversations/ creates a new conversation."""
    response = await client.post("/api/v1/conversations/", json={
        "title": "Test Conversation"
    })

    assert response.status_code == 201, response.text
    data = response.json()
    assert data["title"] == "Test Conversation"
    assert "id" in data

@pytest.mark.asyncio
async def test_list_conversations(client: AsyncClient, db_session):
    """GET /api/v1/conversations/ returns a paginated list of conversations."""
    # Create conversation directly in DB
    conv = Conversation(
        id=uuid.uuid4(),
        user_id=mock_user.id,
        title="List Test"
    )
    db_session.add(conv)
    await db_session.commit()

    response = await client.get("/api/v1/conversations/?page=1&page_size=20")

    assert response.status_code == 200, response.text
    data = response.json()
    assert "items" in data
    # Might contain conversations from other tests running sequentially
    titles = [item["title"] for item in data["items"]]
    assert "List Test" in titles

@pytest.mark.asyncio
async def test_get_conversation_messages(client: AsyncClient, db_session):
    """GET /api/v1/conversations/{id}/messages returns paginated messages."""
    conv_id = uuid.uuid4()
    
    # Create conversation in DB
    conv = Conversation(
        id=conv_id,
        user_id=mock_user.id,
        title="Messages Test"
    )
    db_session.add(conv)
    
    msg = Message(
        id=uuid.uuid4(),
        conversation_id=conv_id,
        role="user",
        content="Hello Swara!"
    )
    db_session.add(msg)
    await db_session.commit()

    response = await client.get(f"/api/v1/conversations/{conv_id}/messages?limit=50")

    assert response.status_code == 200, response.text
    data = response.json()
    assert "items" in data
    assert len(data["items"]) == 1
    assert data["items"][0]["role"] == "user"
    assert data["items"][0]["content"] == "Hello Swara!"

@pytest.mark.asyncio
async def test_delete_conversation(client: AsyncClient, db_session):
    """DELETE /api/v1/conversations/{id} deletes the conversation."""
    conv_id = uuid.uuid4()
    
    conv = Conversation(
        id=conv_id,
        user_id=mock_user.id,
        title="Delete Test"
    )
    db_session.add(conv)
    await db_session.commit()

    # Delete via API
    response = await client.delete(f"/api/v1/conversations/{conv_id}")
    assert response.status_code == 204

    # Verify it's gone
    response_get = await client.get(f"/api/v1/conversations/{conv_id}/messages")
    assert response_get.status_code == 404
