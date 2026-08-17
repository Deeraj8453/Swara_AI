import pytest
import uuid
from unittest.mock import AsyncMock, MagicMock
from httpx import AsyncClient, ASGITransport
from src.main import app
from src.api.deps import get_current_user, get_db
from src.models.user import User
from src.models.productivity import Note

async def mock_get_current_user():
    return User(id=str(uuid.uuid4()), email="test@example.com", hashed_password="xxx")

async def mock_get_db():
    mock_db = AsyncMock()
    # Mock for creating Note
    mock_db.add = MagicMock()
    mock_db.commit = AsyncMock()
    
    async def mock_refresh(instance):
        from datetime import datetime, timezone
        instance.created_at = datetime.now(timezone.utc)
        instance.updated_at = datetime.now(timezone.utc)
        
    mock_db.refresh = AsyncMock(side_effect=mock_refresh)
    
    # Mock for selecting Notes
    mock_result = MagicMock()
    from datetime import datetime, timezone
    mock_result.scalars.return_value.all.return_value = [
        Note(id="test_id", title="Test Note", content="This is a test note.", created_at=datetime.now(timezone.utc), updated_at=datetime.now(timezone.utc))
    ]
    mock_db.execute.return_value = mock_result
    
    yield mock_db

app.dependency_overrides[get_current_user] = mock_get_current_user
app.dependency_overrides[get_db] = mock_get_db

@pytest.mark.asyncio
async def test_create_and_read_note():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        # Create note
        response = await ac.post("/api/v1/productivity/notes", json={
            "title": "Test Note",
            "content": "This is a test note."
        })
        assert response.status_code == 200
        data = response.json()
        assert data["title"] == "Test Note"
        note_id = data["id"]
        
        # Read notes
        response = await ac.get("/api/v1/productivity/notes")
        assert response.status_code == 200
        notes = response.json()
        assert len(notes) >= 1
        assert any(n["title"] == "Test Note" for n in notes)

@pytest.mark.asyncio
async def test_meeting_summary():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        transcript = "Hello everyone, let's start the meeting. We need to ship Phase 6."
        response = await ac.post("/api/v1/meeting/summary", json={
            "transcript": transcript
        })
        assert response.status_code == 200
        data = response.json()
        assert "Meeting Summary:" in data["summary"]
        assert str(len(transcript)) in data["summary"]
