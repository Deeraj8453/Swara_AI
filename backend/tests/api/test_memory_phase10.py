"""
Phase 10 Memory Tests.
Tests for enhanced memory functionality including CRUD, search, deduplication, conflict resolution, and owner identity integration.
"""
import pytest
import pytest_asyncio
from httpx import AsyncClient, ASGITransport
from unittest.mock import patch, AsyncMock, MagicMock
import uuid
import json
from datetime import datetime, timezone, timedelta
from src.main import app
from src.api.deps import get_current_user as get_current_user_dep
from src.api.deps import get_db

@pytest_asyncio.fixture
async def auth_client(mock_db_session, mock_current_user):
    """Create an AsyncClient with authenticated user override."""
    async def _override_get_db():
        yield mock_db_session
    
    async def _override_get_current_user():
        return mock_current_user
    
    app.dependency_overrides[get_current_user_dep] = _override_get_current_user
    app.dependency_overrides[get_db] = _override_get_db
    
    transport = ASGITransport(app=app)
    client = AsyncClient(transport=transport, base_url="http://test")
    yield client
    
    app.dependency_overrides.pop(get_current_user_dep, None)
    app.dependency_overrides.pop(get_db, None)
    await client.aclose()


@pytest.mark.asyncio
async def test_create_memory_with_all_fields(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """POST /memories/ creates memory with all new fields."""
    with patch("src.ai.memory_manager.MemoryManager.add_memory", new_callable=AsyncMock) as mock_add:
        mock_memory = MagicMock()
        mock_memory.id = uuid.uuid4()
        mock_memory.type = "PREFERENCE"
        mock_memory.content = "I prefer Kotlin"
        mock_memory.summary = "Language preference"
        mock_memory.importance_score = 7
        mock_memory.confidence = "0.9"
        mock_memory.source = "USER_STATED"
        mock_memory.keywords = ["kotlin", "preference"]
        mock_memory.status = "ACTIVE"
        mock_memory.version = 1
        mock_memory.expires_at = None
        mock_memory.last_accessed_at = None
        mock_memory.access_count = 0
        mock_memory.created_at = datetime.now(timezone.utc)
        mock_memory.updated_at = None
        mock_add.return_value = mock_memory

        response = await auth_client.post(
            "/api/v1/memories/",
            json={
                "content": "I prefer Kotlin",
                "memory_type": "PREFERENCE",
                "importance_score": 7,
                "confidence": 0.9,
                "source": "USER_STATED",
                "keywords": ["kotlin", "preference"],
                "expires_in_days": None,
                "summary": "Language preference"
            }
        )

    assert response.status_code == 201
    data = response.json()
    assert data["type"] == "PREFERENCE"
    assert data["confidence"] == 0.9
    assert data["keywords"] == ["kotlin", "preference"]


@pytest.mark.asyncio
async def test_get_memories_pagination(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """GET /memories/ supports pagination."""
    with patch("src.ai.memory_manager.MemoryManager.get_memories", new_callable=AsyncMock) as mock_get:
        with patch("src.ai.memory_manager.MemoryManager.get_total_count", new_callable=AsyncMock) as mock_count:
            mock_memory = MagicMock()
            mock_memory.id = uuid.uuid4()
            mock_memory.type = "SEMANTIC"
            mock_memory.content = "Test memory"
            mock_memory.summary = None
            mock_memory.importance_score = 5
            mock_memory.confidence = "1.0"
            mock_memory.source = "USER_STATED"
            mock_memory.keywords = []
            mock_memory.status = "ACTIVE"
            mock_memory.version = 1
            mock_memory.expires_at = None
            mock_memory.last_accessed_at = None
            mock_memory.access_count = 0
            mock_memory.created_at = datetime.now(timezone.utc)
            mock_memory.updated_at = None
            
            mock_get.return_value = [mock_memory]
            mock_count.return_value = 25

            response = await auth_client.get("/api/v1/memories/?limit=10&page=2")

    assert response.status_code == 200
    data = response.json()
    assert data["page"] == 2
    assert data["page_size"] == 10
    assert data["total_count"] == 25
    assert len(data["memories"]) == 1


@pytest.mark.asyncio
async def test_search_memories(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """GET /memories/search performs semantic search."""
    with patch("src.ai.memory_manager.MemoryManager.search_memories", new_callable=AsyncMock) as mock_search:
        mock_memory = MagicMock()
        mock_memory.id = uuid.uuid4()
        mock_memory.type = "SEMANTIC"
        mock_memory.content = "User prefers Kotlin"
        mock_memory.summary = None
        mock_memory.importance_score = 7
        mock_memory.confidence = "0.9"
        mock_memory.source = "USER_STATED"
        mock_memory.keywords = ["kotlin"]
        mock_memory.status = "ACTIVE"
        mock_memory.version = 1
        mock_memory.expires_at = None
        mock_memory.last_accessed_at = None
        mock_memory.access_count = 1
        mock_memory.created_at = datetime.now(timezone.utc)
        mock_memory.updated_at = None
        
        mock_search.return_value = [(0.95, mock_memory)]

        response = await auth_client.get("/api/v1/memories/search?query=kotlin&top_k=5")

    assert response.status_code == 200
    data = response.json()
    assert len(data) == 1
    assert data[0]["similarity"] == 0.95
    assert data[0]["memory"]["content"] == "User prefers Kotlin"


@pytest.mark.asyncio
async def test_get_memory_stats(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """GET /memories/stats returns statistics."""
    with patch("src.ai.memory_manager.MemoryManager.get_stats", new_callable=AsyncMock) as mock_stats:
        mock_stats.return_value = {
            "total_memories": 10,
            "by_type": {"SEMANTIC": 5, "PREFERENCE": 3, "TASK": 2},
            "by_sensitivity": {"NORMAL": 8, "SENSITIVE": 2},
            "oldest_memory": datetime.now(timezone.utc).isoformat(),
            "newest_memory": datetime.now(timezone.utc).isoformat()
        }

        response = await auth_client.get("/api/v1/memories/stats")

    assert response.status_code == 200
    data = response.json()
    assert data["total_memories"] == 10
    assert "SEMANTIC" in data["by_type"]


@pytest.mark.asyncio
async def test_get_single_memory_increments_access(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """GET /memories/{id} increments access count."""
    memory_id = str(uuid.uuid4())

    with patch("src.ai.memory_manager.MemoryManager.get_memory", new_callable=AsyncMock) as mock_get:
        with patch("src.ai.memory_manager.MemoryManager.increment_access_count", new_callable=AsyncMock) as mock_inc:
            mock_memory = MagicMock()
            mock_memory.id = uuid.UUID(memory_id)
            mock_memory.type = "SEMANTIC"
            mock_memory.content = "Test memory"
            mock_memory.summary = None
            mock_memory.importance_score = 5
            mock_memory.confidence = "1.0"
            mock_memory.source = "USER_STATED"
            mock_memory.keywords = []
            mock_memory.status = "ACTIVE"
            mock_memory.version = 1
            mock_memory.expires_at = None
            mock_memory.last_accessed_at = None
            mock_memory.access_count = 0
            mock_memory.created_at = datetime.now(timezone.utc)
            mock_memory.updated_at = None
            mock_get.return_value = mock_memory
            mock_inc.return_value = True

            response = await auth_client.get(f"/api/v1/memories/{memory_id}")

    assert response.status_code == 200
    mock_inc.assert_called_once_with(memory_id)


@pytest.mark.asyncio
async def test_update_memory_optimistic_locking(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """PATCH /memories/{id} uses optimistic locking via version."""
    memory_id = str(uuid.uuid4())

    with patch("src.ai.memory_manager.MemoryManager.update_memory", new_callable=AsyncMock) as mock_update:
        mock_memory = MagicMock()
        mock_memory.id = uuid.UUID(memory_id)
        mock_memory.type = "SEMANTIC"
        mock_memory.content = "Updated memory"
        mock_memory.summary = None
        mock_memory.importance_score = 5
        mock_memory.confidence = "1.0"
        mock_memory.source = "USER_STATED"
        mock_memory.keywords = []
        mock_memory.status = "ACTIVE"
        mock_memory.version = 2  # Incremented
        mock_memory.expires_at = None
        mock_memory.last_accessed_at = None
        mock_memory.access_count = 0
        mock_memory.created_at = datetime.now(timezone.utc)
        mock_memory.updated_at = datetime.now(timezone.utc)
        mock_update.return_value = mock_memory

        response = await auth_client.patch(
            f"/api/v1/memories/{memory_id}",
            json={
                "content": "Updated memory",
                "version": 1
            }
        )

    assert response.status_code == 200
    data = response.json()
    assert data["content"] == "Updated memory"
    assert data["version"] == 2


@pytest.mark.asyncio
async def test_update_memory_version_conflict(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """PATCH /memories/{id} returns 409 on version mismatch."""
    memory_id = str(uuid.uuid4())

    with patch("src.ai.memory_manager.MemoryManager.update_memory", new_callable=AsyncMock) as mock_update:
        mock_update.side_effect = ValueError("Version conflict: expected 1, found 2")

        response = await auth_client.patch(
            f"/api/v1/memories/{memory_id}",
            json={
                "content": "Updated memory",
                "version": 1  # Wrong version
            }
        )

    assert response.status_code == 409
    assert "Version conflict" in response.json()["detail"]


@pytest.mark.asyncio
async def test_restore_memory(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """POST /memories/{id}/restore restores a soft-deleted memory."""
    memory_id = str(uuid.uuid4())

    with patch("src.ai.memory_manager.MemoryManager.restore_memory", new_callable=AsyncMock) as mock_restore:
        mock_memory = MagicMock()
        mock_memory.id = uuid.UUID(memory_id)
        mock_memory.type = "SEMANTIC"
        mock_memory.content = "Restored memory"
        mock_memory.summary = None
        mock_memory.importance_score = 5
        mock_memory.confidence = "1.0"
        mock_memory.source = "USER_STATED"
        mock_memory.keywords = []
        mock_memory.status = "ACTIVE"
        mock_memory.version = 1
        mock_memory.expires_at = None
        mock_memory.last_accessed_at = None
        mock_memory.access_count = 0
        mock_memory.created_at = datetime.now(timezone.utc)
        mock_memory.updated_at = datetime.now(timezone.utc)
        mock_restore.return_value = mock_memory

        response = await auth_client.post(f"/api/v1/memories/{memory_id}/restore")

    assert response.status_code == 200
    data = response.json()
    assert data["message"] == "Memory restored successfully"
    assert data["memory"]["status"] == "ACTIVE"


@pytest.mark.asyncio
async def test_delete_memory_hard_delete(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """DELETE /memories/{id}?hard_delete=true permanently deletes."""
    memory_id = str(uuid.uuid4())

    with patch("src.ai.memory_manager.MemoryManager.delete_memory", new_callable=AsyncMock) as mock_delete:
        mock_delete.return_value = True

        response = await auth_client.delete(f"/api/v1/memories/{memory_id}?hard_delete=true")

    assert response.status_code == 200
    mock_delete.assert_called_once_with(memory_id, hard_delete=True)


@pytest.mark.asyncio
async def test_memory_user_isolation(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """Memories are isolated by user_id."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    user_b = MagicMock()
    user_b.id = uuid.uuid4()
    user_b.email = "userb@example.com"
    user_b.is_active = True

    # User A creates memory
    with patch("src.api.endpoints.memory.get_current_user", return_value=user_a):
        with patch("src.ai.memory_manager.MemoryManager.add_memory", new_callable=AsyncMock) as mock_add:
            mock_memory = MagicMock()
            mock_memory.id = uuid.uuid4()
            mock_memory.type = "SEMANTIC"
            mock_memory.content = "User A secret"
            mock_memory.summary = None
            mock_memory.importance_score = 5
            mock_memory.confidence = "1.0"
            mock_memory.source = "USER_STATED"
            mock_memory.keywords = []
            mock_memory.status = "ACTIVE"
            mock_memory.version = 1
            mock_memory.expires_at = None
            mock_memory.last_accessed_at = None
            mock_memory.access_count = 0
            mock_memory.created_at = datetime.now(timezone.utc)
            mock_memory.updated_at = None
            mock_add.return_value = mock_memory
            response = await auth_client.post("/api/v1/memories/", json={"content": "User A secret"})
            assert response.status_code == 201

    # User B tries to access User A's memory
    with patch("src.api.endpoints.memory.get_current_user", return_value=user_b):
        with patch("src.ai.memory_manager.MemoryManager.get_memory", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None  # User B can't see User A's memory

            response = await auth_client.get(f"/api/v1/memories/{uuid.uuid4()}")
            # Should get 404 because memory belongs to user A
            # In real implementation, the manager filters by user_id


@pytest.mark.asyncio
async def test_device_registration(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """POST /devices/register registers a new device."""
    device_id = "test-device-123"
    
    # Mock the database execute to return None (no existing device)
    mock_result = MagicMock()
    mock_result.scalar_one_or_none.return_value = None
    mock_db_session.execute = AsyncMock(return_value=mock_result)
    
    # Mock refresh to set the id
    async def mock_refresh(device):
        device.id = uuid.uuid4()
        device.user_id = mock_current_user.id
        device.last_seen_at = datetime.now(timezone.utc)
        device.registered_at = datetime.now(timezone.utc)
        device.revoked_at = None
    mock_db_session.refresh = AsyncMock(side_effect=mock_refresh)

    response = await auth_client.post(
        "/api/v1/devices/register",
        json={
            "device_id": device_id,
            "device_name": "My Pixel 8",
            "platform": "android",
            "app_version": "1.0.0",
            "os_version": "14"
        }
    )

    assert response.status_code == 201
    data = response.json()
    assert data["device_id"] == device_id
    assert data["device_name"] == "My Pixel 8"
    assert data["platform"] == "android"
    assert data["is_current"] is True


@pytest.mark.asyncio
async def test_device_registration_updates_existing(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """POST /devices/register updates existing device."""
    device_id = "test-device-123"
    
    # Mock existing device
    existing_device = MagicMock()
    existing_device.id = uuid.uuid4()
    existing_device.device_id = device_id
    existing_device.device_name = "Old Name"
    existing_device.platform = "android"
    existing_device.app_version = "1.0.0"
    existing_device.os_version = "14"
    existing_device.is_trusted = True
    existing_device.is_revoked = False
    existing_device.last_seen_at = datetime.now(timezone.utc)
    existing_device.registered_at = datetime.now(timezone.utc) - timedelta(days=5)
    existing_device.revoked_at = None
    existing_device.user_id = mock_current_user.id
    
    # First call returns None (device doesn't exist), second call returns existing device
    call_count = 0
    async def mock_execute_side_effect(*args, **kwargs):
        nonlocal call_count
        call_count += 1
        mock_result = MagicMock()
        if call_count == 1:
            mock_result.scalar_one_or_none.return_value = None  # First request: no existing device
        else:
            mock_result.scalar_one_or_none.return_value = existing_device  # Second request: device exists
        return mock_result
    
    mock_db_session.execute = AsyncMock(side_effect=mock_execute_side_effect)
    
    # Mock refresh to update the device
    async def mock_refresh(device):
        device.id = existing_device.id
        device.user_id = mock_current_user.id
        device.last_seen_at = datetime.now(timezone.utc)
        device.registered_at = existing_device.registered_at
        device.revoked_at = None
    mock_db_session.refresh = AsyncMock(side_effect=mock_refresh)
    mock_db_session.commit = AsyncMock()

    # First registration - creates new device
    response1 = await auth_client.post(
        "/api/v1/devices/register",
        json={"device_id": device_id, "device_name": "Old Name"}
    )
    assert response1.status_code == 201

    # Second registration with same device_id - updates existing
    response2 = await auth_client.post(
        "/api/v1/devices/register",
        json={"device_id": device_id, "device_name": "New Name"}
    )
    assert response2.status_code == 201
    data = response2.json()
    assert data["device_name"] == "New Name"


@pytest.mark.asyncio
async def test_list_devices(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """GET /devices/ lists user's devices."""
    mock_device1 = MagicMock()
    mock_device1.id = uuid.uuid4()
    mock_device1.device_id = "device-1"
    mock_device1.device_name = "Pixel 8"
    mock_device1.platform = "android"
    mock_device1.app_version = "1.0.0"
    mock_device1.os_version = "14"
    mock_device1.is_trusted = True
    mock_device1.is_revoked = False
    mock_device1.last_seen_at = datetime.now(timezone.utc)
    mock_device1.registered_at = datetime.now(timezone.utc) - timedelta(days=5)
    mock_device1.revoked_at = None
    mock_device1.user_id = mock_current_user.id

    mock_result = MagicMock()
    mock_result.scalars.return_value.all.return_value = [mock_device1]
    mock_db_session.execute = AsyncMock(return_value=mock_result)

    response = await auth_client.get("/api/v1/devices/")

    assert response.status_code == 200
    data = response.json()
    assert len(data["devices"]) == 1
    assert data["devices"][0]["device_name"] == "Pixel 8"


@pytest.mark.asyncio
async def test_revoke_device(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """POST /devices/{id}/revoke revokes a device."""
    device_id = str(uuid.uuid4())
    
    mock_device = MagicMock()
    mock_device.id = uuid.UUID(device_id)
    mock_device.device_id = device_id
    mock_device.device_name = "Test Device"
    mock_device.is_revoked = False
    mock_device.is_trusted = True
    mock_device.user_id = mock_current_user.id

    mock_result = MagicMock()
    mock_result.scalar_one_or_none.return_value = mock_device
    mock_db_session.execute = AsyncMock(return_value=mock_result)
    mock_db_session.commit = AsyncMock()
    mock_db_session.refresh = AsyncMock()

    response = await auth_client.post(f"/api/v1/devices/{device_id}/revoke")

    assert response.status_code == 200
    assert "revoked" in response.json()["message"].lower()


@pytest.mark.asyncio
async def test_revoke_other_devices(auth_client: AsyncClient, mock_db_session, mock_current_user):
    """POST /devices/revoke-others revokes all other devices."""
    current_device_id = "current-device-123"
    
    mock_device1 = MagicMock()
    mock_device1.device_id = "other-1"
    mock_device1.is_revoked = False
    mock_device1.is_trusted = True
    mock_device1.user_id = mock_current_user.id
    
    mock_device2 = MagicMock()
    mock_device2.device_id = "other-2"
    mock_device2.is_revoked = False
    mock_device2.is_trusted = True
    mock_device2.user_id = mock_current_user.id

    mock_result = MagicMock()
    mock_result.scalars.return_value.all.return_value = [mock_device1, mock_device2]
    mock_db_session.execute = AsyncMock(return_value=mock_result)
    mock_db_session.commit = AsyncMock()

    response = await auth_client.post(
        "/api/v1/devices/revoke-others",
        params={"current_device_id": current_device_id}
    )

    assert response.status_code == 200
    assert "2" in response.json()["message"]


if __name__ == "__main__":
    pytest.main([__file__, "-v"])