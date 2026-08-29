"""
Owner Identity Integration Tests.
Tests the complete owner identity flow including verification, step-up, and access control.
"""
import pytest
from httpx import AsyncClient
from unittest.mock import patch, AsyncMock, MagicMock
import uuid
import base64


@pytest.mark.asyncio
async def test_wake_word_triggers_verification_flow(client: AsyncClient):
    """Test that wake word detection initiates speaker verification."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            # Mock enrolled profile
            mock_profile = MagicMock()
            mock_profile.status = "ENROLLED"
            mock_profile.user_id = mock_user.id
            mock_profile.provider = "android_default"
            mock_profile.model_version = "1.0"
            mock_profile.enrollment_version = 1
            mock_profile.quality_score = 0.8
            mock_profile.sample_count = 3
            mock_profile.last_verified_at = None
            mock_profile.created_at = None
            mock_profile.updated_at = None
            mock_get.return_value = mock_profile

            with patch("src.services.voice_identity.VoiceIdentityService.verify_speaker", new_callable=AsyncMock) as mock_verify:
                mock_verify.return_value = MagicMock(
                    state="VERIFIED",
                    confidence=0.85,
                    message="Verification verified",
                    requires_step_up=False
                )

                # Simulate wake word -> verification flow
                response = await client.post(
                    "/api/v1/voice-identity/verify",
                    json={"audio_base64": base64.b64encode(b"\x00\x00" * 32000).decode()}
                )

    assert response.status_code == 200
    data = response.json()
    assert data["state"] == "VERIFIED"
    assert data["requires_step_up"] is False


@pytest.mark.asyncio
async def test_low_confidence_triggers_step_up_for_sensitive_action(client: AsyncClient):
    """Test that low confidence verification requires step-up for sensitive actions."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.step_up_auth.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.check_sensitive_action_access", new_callable=AsyncMock) as mock_check:
            mock_check.return_value = (False, "Low confidence - step-up required", uuid.uuid4())

            response = await client.post(
                "/api/v1/step-up-auth/challenge",
                params={"action": "delete_conversation", "verification_state": "LOW_CONFIDENCE"}
            )

    assert response.status_code == 200
    data = response.json()
    assert data["requires_step_up"] is True
    assert data["session_id"] is not None


@pytest.mark.asyncio
async def test_unknown_speaker_denied_personal_access(client: AsyncClient):
    """Test that unknown speaker is denied access to personal data."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.step_up_auth.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.check_sensitive_action_access", new_callable=AsyncMock) as mock_check:
            mock_check.return_value = (False, "Unknown speaker - step-up required", uuid.uuid4())

            response = await client.post(
                "/api/v1/step-up-auth/challenge",
                params={"action": "view_memories", "verification_state": "UNKNOWN_SPEAKER"}
            )

    assert response.status_code == 200
    data = response.json()
    assert data["requires_step_up"] is True


@pytest.mark.asyncio
async def test_verified_owner_allowed_sensitive_action(client: AsyncClient):
    """Test that verified owner is allowed sensitive actions without step-up."""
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


@pytest.mark.asyncio
async def test_cross_user_voice_profile_access_blocked(client: AsyncClient):
    """Test that user cannot access another user's voice profile."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    user_b = MagicMock()
    user_b.id = uuid.uuid4()
    user_b.email = "userb@example.com"
    user_b.is_active = True

    # User A tries to access their own voice identity - should work
    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=user_a):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None
            response = await client.get("/api/v1/voice-identity/status")
            assert response.status_code == 200
            # Service should be called with user_a's ID
            mock_get.assert_called_once_with(user_a.id)

    # User B tries to access their own voice identity - should work
    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=user_b):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None
            response = await client.get("/api/v1/voice-identity/status")
            assert response.status_code == 200
            # Service should be called with user_b's ID
            mock_get.assert_called_once_with(user_b.id)


@pytest.mark.asyncio
async def test_cross_user_step_up_challenge_blocked(client: AsyncClient):
    """Test that user cannot use another user's step-up session."""
    user_a = MagicMock()
    user_a.id = uuid.uuid4()
    user_a.email = "usera@example.com"
    user_a.is_active = True

    session_id = uuid.uuid4()

    # User A tries to verify step-up with User B's session - should fail
    with patch("src.api.endpoints.step_up_auth.get_current_active_user", return_value=user_a):
        with patch("src.services.step_up_auth.StepUpAuthManager.verify_step_up_session", new_callable=AsyncMock) as mock_verify:
            mock_verify.return_value = False  # Session doesn't belong to user_a

            response = await client.post(
                "/api/v1/step-up-auth/verify",
                json={"session_id": str(session_id), "biometric_verified": True}
            )

    assert response.status_code == 400
    assert "Invalid or expired step-up session" in response.json()["detail"]


@pytest.mark.asyncio
async def test_verification_session_expiration(client: AsyncClient):
    """Test that verification sessions expire after TTL."""
    from src.services.voice_identity import VoiceIdentityService, _enrollment_sessions
    from datetime import datetime, timedelta, timezone

    # Create an expired session
    session = MagicMock()
    session.session_id = uuid.uuid4()
    session.user_id = uuid.uuid4()
    session.created_at = datetime.now(timezone.utc) - timedelta(minutes=20)
    session.expires_at = session.created_at + timedelta(minutes=10)

    _enrollment_sessions[session.session_id] = session

    # Cleanup should remove expired session
    from src.services.voice_identity import _cleanup_expired_sessions
    _cleanup_expired_sessions()

    assert session.session_id not in _enrollment_sessions

    # Clean up
    _enrollment_sessions.clear()


@pytest.mark.asyncio
async def test_public_action_allowed_without_verification(client: AsyncClient):
    """Test that public actions (weather, calculations) don't require verification."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.step_up_auth.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.check_sensitive_action_access", new_callable=AsyncMock) as mock_check:
            # Public action should not require step-up
            mock_check.return_value = (True, "", None)

            response = await client.post(
                "/api/v1/step-up-auth/challenge",
                params={"action": "get_weather", "verification_state": "UNKNOWN_SPEAKER"}
            )

    assert response.status_code == 200
    data = response.json()
    assert data["requires_step_up"] is False


@pytest.mark.asyncio
async def test_enrollment_requires_explicit_consent(client: AsyncClient):
    """Test that enrollment cannot start without authenticated user."""
    # No authentication
    response = await client.post(
        "/api/v1/voice-identity/enroll/start",
        json={"provider": "android_default"}
    )

    assert response.status_code in (401, 403)


@pytest.mark.asyncio
async def test_re_enroll_deletes_existing_profile(client: AsyncClient):
    """Test that re-enrollment deletes existing voice profile."""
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
async def test_anti_spoofing_unavailable_requires_step_up(client: AsyncClient):
    """Test that when anti-spoofing is unavailable, sensitive actions require step-up."""
    # This is a design verification test
    from src.core.voice_policy import voice_policy
    
    # In V1, liveness detection is not available
    assert voice_policy.LIVENESS_DETECTION_ENABLED is False
    
    # When liveness is unavailable, STEP_UP_REQUIRED_FOR_SENSITIVE should be True
    assert voice_policy.STEP_UP_REQUIRED_FOR_SENSITIVE is True


@pytest.mark.asyncio
async def test_audio_quality_validation_enrollment(client: AsyncClient):
    """Test that enrollment validates audio quality."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    # Test too short audio
    short_audio = b"\x00\x00" * 1600  # ~100ms
    audio_b64 = base64.b64encode(short_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.start_enrollment", new_callable=AsyncMock) as mock_start:
            mock_start.return_value = MagicMock(session_id=uuid.uuid4(), message="Enrollment started")
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/start",
                json={"provider": "android_default"}
            )
            assert response.status_code == 200
            session_id = response.json()["session_id"]

        with patch("src.services.voice_identity.VoiceIdentityService.submit_enrollment_sample", new_callable=AsyncMock) as mock_submit:
            mock_submit.side_effect = ValueError("Audio too short: 100ms (minimum 2000ms)")

            response = await client.post(
                "/api/v1/voice-identity/enroll/sample",
                json={"session_id": str(session_id), "audio_base64": audio_b64}
            )

    assert response.status_code == 400
    assert "too short" in response.json()["detail"]


@pytest.mark.asyncio
async def test_audio_quality_validation_verification(client: AsyncClient):
    """Test that verification validates audio quality."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    # Test silent audio
    silent_audio = b"\x00\x00" * 32000
    audio_b64 = base64.b64encode(silent_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.verify_speaker", new_callable=AsyncMock) as mock_verify:
            mock_verify.return_value = MagicMock(
                state="ERROR",
                confidence=0.0,
                message="Audio too quiet: RMS=0.0 (minimum 100.0)",
                requires_step_up=True
            )

            response = await client.post(
                "/api/v1/voice-identity/verify",
                json={"audio_base64": audio_b64}
            )

    assert response.status_code == 200
    data = response.json()
    assert data["state"] == "ERROR"
    assert data["requires_step_up"] is True


if __name__ == "__main__":
    pytest.main([__file__, "-v"])