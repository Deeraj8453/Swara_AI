import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession

from src.api.deps import get_current_user
from src.main import app
from src.models.user import User


async def _seed_user(db_session: AsyncSession) -> User:
    user = User(
        id=uuid.uuid4(),
        email=f"prod_{uuid.uuid4().hex[:6]}@example.com",
        hashed_password="hashed_password",
        full_name="Prod User",
        preferred_language="en-US",
        timezone="Asia/Kolkata",
        is_active=True,
    )
    db_session.add(user)
    await db_session.commit()
    await db_session.refresh(user)
    return user


@pytest.mark.asyncio
async def test_create_and_read_note(client: AsyncClient, db_session: AsyncSession):
    user = await _seed_user(db_session)
    app.dependency_overrides[get_current_user] = lambda: user

    create_resp = await client.post(
        "/api/v1/productivity/notes",
        json={"title": "Test Note", "content": "This is a test note.", "language": "en-US"},
    )
    assert create_resp.status_code == 200, create_resp.text
    note = create_resp.json()
    assert note["title"] == "Test Note"
    note_id = note["id"]

    read_resp = await client.get("/api/v1/productivity/notes")
    assert read_resp.status_code == 200
    assert any(n["id"] == note_id for n in read_resp.json())

    search_resp = await client.get("/api/v1/productivity/notes/search?query=Test")
    assert search_resp.status_code == 200
    assert len(search_resp.json()) >= 1

    patch_resp = await client.patch(
        f"/api/v1/productivity/notes/{note_id}",
        json={"is_pinned": True, "title": "Pinned Test Note"},
    )
    assert patch_resp.status_code == 200
    assert patch_resp.json()["is_pinned"] is True

    del_resp = await client.delete(f"/api/v1/productivity/notes/{note_id}")
    assert del_resp.status_code == 200


@pytest.mark.asyncio
async def test_todo_and_reminder_crud_with_idempotency(client: AsyncClient, db_session: AsyncSession):
    user = await _seed_user(db_session)
    app.dependency_overrides[get_current_user] = lambda: user

    todo_resp = await client.post(
        "/api/v1/productivity/todos",
        json={"task": "Buy milk", "priority": 2, "language": "en-US"},
    )
    assert todo_resp.status_code == 200
    todo_id = todo_resp.json()["id"]

    done_resp = await client.patch(
        f"/api/v1/productivity/todos/{todo_id}",
        json={"is_completed": True},
    )
    assert done_resp.status_code == 200
    assert done_resp.json()["is_completed"] is True

    trigger_at = (datetime.now(timezone.utc) + timedelta(hours=2)).isoformat()
    idem_key = f"idem-{uuid.uuid4().hex[:8]}"
    r1 = await client.post(
        "/api/v1/productivity/reminders",
        json={"title": "Call Mom", "trigger_at": trigger_at, "timezone": "Asia/Kolkata", "idempotency_key": idem_key},
    )
    r2 = await client.post(
        "/api/v1/productivity/reminders",
        json={"title": "Call Mom", "trigger_at": trigger_at, "timezone": "Asia/Kolkata", "idempotency_key": idem_key},
    )
    assert r1.status_code == 201
    assert r2.status_code == 201
    assert r1.json()["id"] == r2.json()["id"]

    list_rem = await client.get("/api/v1/productivity/reminders?status=PENDING")
    assert list_rem.status_code == 200
    assert any(r["id"] == r1.json()["id"] for r in list_rem.json())


@pytest.mark.asyncio
async def test_meeting_summary(client: AsyncClient):
    transcript = "Hello everyone, let's start the meeting. We need to ship Phase 6."
    response = await client.post("/api/v1/meeting/summary", json={"transcript": transcript})
    assert response.status_code == 200
    data = response.json()
    assert "Meeting Summary:" in data["summary"]
    assert str(len(transcript)) in data["summary"]
