"""
Multilingual Voice Assistant Integration Tests (Kannada, Hindi, English),
Timezone Date/Time Parsing, Health/Readiness, and User Preferences.
"""
import uuid
from datetime import datetime, timezone

import pytest
from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession

from src.ai.intent_engine import parse_reminder_datetime
from src.ai.language.detector import LanguageDetector
from src.api.deps import get_current_active_user
from src.main import app
from src.models.user import User


async def _seed_user(db_session: AsyncSession, lang: str = "en-US", tz: str = "Asia/Kolkata") -> User:
    user = User(
        id=uuid.uuid4(),
        email=f"multi_{uuid.uuid4().hex[:6]}@example.com",
        hashed_password="hashed_password",
        full_name="Multilingual User",
        preferred_language=lang,
        timezone=tz,
        is_active=True,
    )
    db_session.add(user)
    await db_session.commit()
    await db_session.refresh(user)
    return user


def test_language_detector_indic_scripts():
    assert LanguageDetector.detect_language("ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನನಗೆ ನೆನಪಿಸು.") == "kn"
    assert LanguageDetector.detect_language("मुझे कल सुबह सात बजे याद दिलाना।") == "hi"
    assert LanguageDetector.detect_language("Remind me tomorrow at 7 AM.") == "en"

    iso, name = LanguageDetector.resolve_target_language("hello", preferred_language="kn-IN", auto_detect=False)
    assert iso == "kn"
    assert name == "Kannada"


def test_parse_reminder_datetime_multilingual_ist():
    fixed_now = datetime(2026, 6, 1, 4, 0, tzinfo=timezone.utc)  # 09:30 AM IST

    kn_dt = parse_reminder_datetime("ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನನಗೆ ನೆನಪಿಸು.", tz_name="Asia/Kolkata", now=fixed_now)
    assert kn_dt is not None
    kn_ist = kn_dt.astimezone(timezone.utc)
    # June 2, 07:00 IST == June 2, 01:30 UTC
    assert (kn_ist.day, kn_ist.hour, kn_ist.minute) == (2, 1, 30)

    hi_dt = parse_reminder_datetime("मुझे कल सुबह सात बजे याद दिलाना।", tz_name="Asia/Kolkata", now=fixed_now)
    assert hi_dt is not None
    assert hi_dt == kn_dt

    en_dt = parse_reminder_datetime("Remind me tomorrow at 7 AM", tz_name="Asia/Kolkata", now=fixed_now)
    assert en_dt == kn_dt

    rel_dt = parse_reminder_datetime("Remind me in 15 minutes", tz_name="Asia/Kolkata", now=fixed_now)
    assert rel_dt is not None
    assert int((rel_dt - fixed_now).total_seconds()) == 900

    assert parse_reminder_datetime("Remind me to call mom", tz_name="Asia/Kolkata", now=fixed_now) is None


@pytest.mark.asyncio
async def test_health_and_user_profile_patch(client: AsyncClient, db_session: AsyncSession):
    root_health = await client.get("/health")
    assert root_health.status_code == 200
    assert root_health.json()["mode"] in ("demo", "production")

    v1_health = await client.get("/api/v1/health")
    assert v1_health.status_code == 200
    assert "ai_provider_configured" in v1_health.json()

    user = await _seed_user(db_session)
    app.dependency_overrides[get_current_active_user] = lambda: user
    try:
        patch_resp = await client.patch(
            "/api/v1/users/me",
            json={"preferred_language": "kn-IN", "timezone": "Asia/Kolkata"},
        )
        assert patch_resp.status_code == 200
        assert patch_resp.json()["preferred_language"] == "kn-IN"
    finally:
        app.dependency_overrides.pop(get_current_active_user, None)


@pytest.mark.asyncio
async def test_multilingual_chat_intents_end_to_end(client: AsyncClient, db_session: AsyncSession):
    user = await _seed_user(db_session)
    app.dependency_overrides[get_current_active_user] = lambda: user
    try:
        # 1. Kannada reminder -> creates reminder and returns action_result payload
        r_kn = await client.post(
            "/api/v1/chat/message",
            json={"text": "ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನನಗೆ ನೆನಪಿಸು.", "preferred_language": "kn-IN"},
        )
        assert r_kn.status_code == 200
        d_kn = r_kn.json()
        assert d_kn["intent"] == "CREATE_REMINDER"
        assert d_kn["language"] == "kn-IN"
        assert d_kn["action"]["type"] == "reminder_created"

        # 2. Hindi note + read notes
        r_hi_note = await client.post(
            "/api/v1/chat/message",
            json={"text": "कल की मीटिंग के बारे में नोट सेव करो", "preferred_language": "hi-IN"},
        )
        assert r_hi_note.status_code == 200
        assert r_hi_note.json()["intent"] == "CREATE_NOTE"
        assert r_hi_note.json()["language"] == "hi-IN"

        # 3. English task create & list pending tasks
        r_en_task = await client.post(
            "/api/v1/chat/message",
            json={"text": "Add task submit quarterly taxes", "preferred_language": "en-US"},
        )
        assert r_en_task.status_code == 200
        assert r_en_task.json()["intent"] == "CREATE_TASK"

        r_en_list = await client.post(
            "/api/v1/chat/message",
            json={"text": "Show my pending tasks", "preferred_language": "en-US"},
        )
        assert r_en_list.status_code == 200
        assert "submit quarterly taxes" in r_en_list.json()["reply"]

        # 4. Kannada task query ("ನನ್ನ ಇಂದಿನ ಕೆಲಸಗಳನ್ನು ಹೇಳು.")
        r_kn_tasks = await client.post(
            "/api/v1/chat/message",
            json={"text": "ನನ್ನ ಇಂದಿನ ಕೆಲಸಗಳನ್ನು ಹೇಳು.", "preferred_language": "kn-IN"},
        )
        assert r_kn_tasks.status_code == 200
        assert r_kn_tasks.json()["intent"] == "GET_TASKS"
        assert r_kn_tasks.json()["language"] == "kn-IN"

        # 5. Clarifying question when reminder time missing
        r_clarify = await client.post(
            "/api/v1/chat/message",
            json={"text": "Remind me to buy medicines", "preferred_language": "en-US"},
        )
        assert r_clarify.status_code == 200
        assert r_clarify.json()["intent"] == "CREATE_REMINDER_CLARIFY"

        # 6. Sensitive secret refused from memory
        r_secret = await client.post(
            "/api/v1/chat/message",
            json={"text": "Remember my ATM PIN is 4321", "preferred_language": "en-US"},
        )
        assert r_secret.status_code == 200
        assert r_secret.json()["intent"] == "SAVE_MEMORY_BLOCKED"
    finally:
        app.dependency_overrides.pop(get_current_active_user, None)


@pytest.mark.asyncio
async def test_round1_kanglish_followup_and_translation(client: AsyncClient, db_session: AsyncSession):
    """Verify Round 1 core voice scenarios: Kanglish code-switch, follow-up reschedule, and Tamil translation."""
    user = await _seed_user(db_session, lang="kn-IN", tz="Asia/Kolkata")

    app.dependency_overrides[get_current_active_user] = lambda: user
    try:
        # 1. Kanglish code-mixed reminder straight from Round 1 prompt
        r1 = await client.post(
            "/api/v1/chat/message",
            json={
                "text": "Naale 10 AM ge electricity bill pay maadoke remind maadu",
                "preferred_language": "kn-IN",
                "timezone": "Asia/Kolkata",
            },
        )
        assert r1.status_code == 200
        d1 = r1.json()
        assert d1["intent"] == "CREATE_REMINDER"
        assert d1["action"]["type"] == "reminder_created"
        assert "electricity bill" in d1["action"]["title"].lower()
        reminder_id = d1["action"]["id"]

        # 2. Follow-up list reminders
        r2 = await client.post(
            "/api/v1/chat/message",
            json={"text": "What are my reminders?", "preferred_language": "en-US", "timezone": "Asia/Kolkata"},
        )
        assert r2.status_code == 200
        assert r2.json()["intent"] == "GET_REMINDERS"
        assert "electricity bill" in r2.json()["reply"].lower()

        # 3. Follow-up update: "Change that reminder to 11 AM"
        r3 = await client.post(
            "/api/v1/chat/message",
            json={"text": "Change that reminder to 11 AM", "preferred_language": "en-US", "timezone": "Asia/Kolkata"},
        )
        assert r3.status_code == 200
        d3 = r3.json()
        assert d3["intent"] == "UPDATE_REMINDER"
        assert d3["action"]["type"] == "reminder_updated"
        assert d3["action"]["id"] == reminder_id
        # 11:00 AM IST == 05:30 UTC
        assert "05:30:00" in d3["action"]["trigger_at"]

        # 4. Multilingual translation from Round 1 prompt
        r4 = await client.post(
            "/api/v1/chat/message",
            json={"text": "Translate 'Good morning' into Tamil.", "preferred_language": "en-US"},
        )
        assert r4.status_code == 200
        d4 = r4.json()
        assert d4["intent"] == "TRANSLATE_TEXT"
        assert "காலை வணக்கம்" in d4["reply"]

        # 5. Open-ended AI QA without API key must report missing key cleanly
        r5 = await client.post(
            "/api/v1/chat/message",
            json={"text": "Explain artificial intelligence in simple Kannada.", "preferred_language": "kn-IN"},
        )
        assert r5.status_code == 200
        assert r5.json()["intent"] == "GENERAL_CHAT"
        assert "GEMINI_API_KEY" in r5.json()["reply"]

        # 6. Owner-only voice lock: unverified stranger blocked; verified owner allowed
        locked_resp = await client.post(
            "/api/v1/chat/message",
            json={
                "text": "ನಾಳೆ ಬೆಳಿಗ್ಗೆ 8 ಗಂಟೆಗೆ ನೆನಪಿಸು",
                "preferred_language": "kn-IN",
                "owner_only_lock": True,
                "speaker_verified": False,
            },
        )
        assert locked_resp.status_code == 200
        assert locked_resp.json()["intent"] == "OWNER_VOICE_LOCKED"
        assert locked_resp.json()["action"]["allowed"] is False

        unlocked_resp = await client.post(
            "/api/v1/chat/message",
            json={
                "text": "Remind me today at 9 PM.",
                "preferred_language": "en-US",
                "owner_only_lock": True,
                "speaker_verified": True,
            },
        )
        assert unlocked_resp.status_code == 200
        assert unlocked_resp.json()["intent"] == "CREATE_REMINDER"
    finally:
        app.dependency_overrides.pop(get_current_active_user, None)


@pytest.mark.asyncio
async def test_root_web_console_and_demo_session(client: AsyncClient):
    root_page = await client.get("/")
    assert root_page.status_code == 200
    assert "SWARA AI" in root_page.text
    assert "/static/demo.js" in root_page.text

    js_res = await client.get("/static/demo.js")
    assert js_res.status_code == 200
    assert "startDemoSession" in js_res.text

    css_res = await client.get("/static/demo.css")
    assert css_res.status_code == 200

    # Demo session works in demo mode with zero API keys
    demo_resp = await client.post("/api/v1/auth/demo-session")
    assert demo_resp.status_code == 200
    assert "access_token" in demo_resp.json()

    # Demo session is strictly blocked when SWARA_MODE=production
    from src.core.config import settings
    orig_mode = settings.SWARA_MODE
    try:
        settings.SWARA_MODE = "production"
        prod_resp = await client.post("/api/v1/auth/demo-session")
        assert prod_resp.status_code == 403
    finally:
        settings.SWARA_MODE = orig_mode
