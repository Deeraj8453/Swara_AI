"""
Voice Identity API tests.
Tests enrollment, verification, and multi-user isolation.
"""
import pytest
from httpx import AsyncClient
from unittest.mock import patch, AsyncMock, MagicMock
import uuid
import base64
from src.api.deps import get_db
from sqlalchemy.ext.asyncio import AsyncSession


@pytest.mark.asyncio
async def test_get_voice_identity_status_not_enrolled(client: AsyncClient):
    """GET /voice-identity/status returns NOT_ENROLLED for new user."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None
            
            response = await client.get("/api/v1/voice-identity/status")
    
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "NOT_ENROLLED"


@pytest.mark.asyncio
async def test_start_voice_enrollment(client: AsyncClient):
    """POST /voice-identity/enroll/start creates enrollment session."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/start",
                json={"provider": "android_default"}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert "session_id" in data
    assert "Enrollment started" in data["message"]


@pytest.mark.asyncio
async def test_submit_enrollment_sample(client: AsyncClient):
    """POST /voice-identity/enroll/sample accepts valid audio sample."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    session_id = uuid.uuid4()
    # Create a dummy audio sample (16kHz, 16-bit PCM, 2 seconds = 64000 bytes)
    dummy_audio = b"\x00\x00" * 32000  # silence
    audio_b64 = base64.b64encode(dummy_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        # Mock the service method directly
        with patch("src.services.voice_identity.VoiceIdentityService.submit_enrollment_sample", new_callable=AsyncMock) as mock_submit:
            from src.schemas.voice_identity import EnrollmentSampleResponse
            mock_submit.return_value = EnrollmentSampleResponse(
                accepted=True,
                sample_index=1,
                quality_score=0.5,
                message="Sample 1 accepted. 2 more needed."
            )
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/sample",
                json={"session_id": str(session_id), "audio_base64": audio_b64}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert data["sample_index"] == 1
    assert data["quality_score"] == 0.5


@pytest.mark.asyncio
async def test_complete_enrollment(client: AsyncClient):
    """POST /voice-identity/enroll/complete finalizes enrollment."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    session_id = uuid.uuid4()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.complete_enrollment", new_callable=AsyncMock) as mock_complete:
            mock_profile = MagicMock()
            mock_profile.id = uuid.uuid4()
            mock_profile.user_id = mock_user.id
            mock_profile.status = "ENROLLED"
            mock_profile.provider = "android_default"
            mock_profile.model_version = "1.0"
            mock_profile.enrollment_version = 1
            mock_profile.quality_score = 0.8
            mock_profile.sample_count = 3
            mock_profile.last_verified_at = None
            mock_profile.created_at = None
            mock_profile.updated_at = None
            
            mock_complete.return_value = MagicMock(
                voice_identity=mock_profile,
                message="Voice identity enrolled successfully"
            )
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/complete",
                json={"session_id": str(session_id)}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert data["voice_identity"]["status"] == "ENROLLED"


@pytest.mark.asyncio
async def test_verify_speaker_verified(client: AsyncClient):
    """POST /voice-identity/verify returns VERIFIED for matching speaker."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    dummy_audio = b"\x00\x00" * 32000
    audio_b64 = base64.b64encode(dummy_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.verify_speaker", new_callable=AsyncMock) as mock_verify:
            mock_verify.return_value = MagicMock(
                state="VERIFIED",
                confidence=0.85,
                message="Verification verified",
                requires_step_up=False
            )
            
            response = await client.post(
                "/api/v1/voice-identity/verify",
                json={"audio_base64": audio_b64}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert data["state"] == "VERIFIED"
    assert data["confidence"] == 0.85
    assert data["requires_step_up"] is False


@pytest.mark.asyncio
async def test_verify_speaker_unknown_speaker(client: AsyncClient):
    """POST /voice-identity/verify returns UNKNOWN_SPEAKER for non-matching speaker."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    dummy_audio = b"\x00\x00" * 32000
    audio_b64 = base64.b64encode(dummy_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.verify_speaker", new_callable=AsyncMock) as mock_verify:
            mock_verify.return_value = MagicMock(
                state="UNKNOWN_SPEAKER",
                confidence=0.3,
                message="Verification unknown_speaker",
                requires_step_up=True
            )
            
            response = await client.post(
                "/api/v1/voice-identity/verify",
                json={"audio_base64": audio_b64}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert data["state"] == "UNKNOWN_SPEAKER"
    assert data["confidence"] == 0.3
    assert data["requires_step_up"] is True


@pytest.mark.asyncio
async def test_delete_voice_identity(client: AsyncClient):
    """DELETE /voice-identity/ removes voice identity."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.delete_voice_identity", new_callable=AsyncMock) as mock_delete:
            mock_delete.return_value = MagicMock(message="Voice identity deleted successfully")
            
            response = await client.delete("/api/v1/voice-identity/")
    
    assert response.status_code == 200
    data = response.json()
    assert "deleted successfully" in data["message"]


@pytest.mark.asyncio
async def test_re_enroll_voice_identity(client: AsyncClient):
    """POST /voice-identity/re-enroll starts re-enrollment."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.re_enroll", new_callable=AsyncMock) as mock_reenroll:
            mock_reenroll.return_value = MagicMock(
                session_id=uuid.uuid4(),
                message="Re-enrollment started"
            )
            
            response = await client.post(
                "/api/v1/voice-identity/re-enroll",
                json={"provider": "android_default"}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert "session_id" in data


@pytest.mark.asyncio
async def test_step_up_auth_challenge_required(client: AsyncClient):
    """POST /step-up-auth/challenge returns session_id when step-up required."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.step_up_auth.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.check_sensitive_action_access", new_callable=AsyncMock) as mock_check:
            mock_check.return_value = (False, "Action requires step-up", uuid.uuid4())
            
            response = await client.post(
                "/api/v1/step-up-auth/challenge",
                params={"action": "view_memories", "verification_state": "LOW_CONFIDENCE"}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert data["requires_step_up"] is True
    assert data["session_id"] is not None


@pytest.mark.asyncio
async def test_step_up_auth_challenge_not_required(client: AsyncClient):
    """POST /step-up-auth/challenge allows action when voice verified."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.step_up_auth.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.check_sensitive_action_access", new_callable=AsyncMock) as mock_check:
            mock_check.return_value = (True, "", None)
            
            response = await client.post(
                "/api/v1/step-up-auth/challenge",
                params={"action": "view_memories", "verification_state": "VERIFIED"}
            )
    
    assert response.status_code == 200
    data = response.json()
    assert data["requires_step_up"] is False
    assert data["session_id"] is None


@pytest.mark.asyncio
async def test_verify_step_up_auth_success(client: AsyncClient, db_session, mock_current_user):
    """POST /step-up-auth/verify marks session as verified."""
    session_id = uuid.uuid4()
    user_id = mock_current_user.id  # Use the fixed user ID from the fixture
    
    # Add a step-up session to the test database
    from src.services.step_up_auth import StepUpAuthSession
    from datetime import datetime, timezone, timedelta
    
    session = StepUpAuthSession(
        id=session_id,
        user_id=user_id,
        action="view_memories",
        verified=True,
        expires_at=datetime.now(timezone.utc) + timedelta(minutes=5)
    )
    db_session.add(session)
    await db_session.commit()

    with patch("src.services.step_up_auth.StepUpAuthManager.verify_step_up_session", new_callable=AsyncMock) as mock_verify:
        mock_verify.return_value = True
        
        response = await client.post(
            "/api/v1/step-up-auth/verify",
            json={"session_id": str(session_id), "biometric_verified": True}
        )
    
    assert response.status_code == 200
    data = response.json()
    assert data["success"] is True
    assert data["action"] == "view_memories"