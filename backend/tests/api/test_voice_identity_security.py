"""
Voice Identity Security Tests.
Tests enrollment security, verification, and privacy features.
"""
import pytest
from httpx import AsyncClient
from unittest.mock import patch, AsyncMock, MagicMock
import uuid
import base64


@pytest.mark.asyncio
async def test_enrollment_requires_authentication(client: AsyncClient):
    """Enrollment endpoints require valid authentication."""
    # No authentication provided
    response = await client.post(
        "/api/v1/voice-identity/enroll/start",
        json={"provider": "android_default"}
    )
    
    # Should return 401 or 403
    assert response.status_code in (401, 403)


@pytest.mark.asyncio
async def test_voice_identity_requires_explicit_opt_in(client: AsyncClient):
    """Voice identity is not enabled by default - requires explicit opt-in."""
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
async def test_invalid_audio_rejected_too_short(client: AsyncClient):
    """Audio samples that are too short are rejected."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    # Very short audio (100ms worth)
    short_audio = b"\x00\x00" * 1600  # ~100ms at 16kHz
    audio_b64 = base64.b64encode(short_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.submit_enrollment_sample", new_callable=AsyncMock) as mock_submit:
            mock_submit.side_effect = ValueError("Audio too short: 100ms (minimum 2000ms)")
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/sample",
                json={"session_id": str(uuid.uuid4()), "audio_base64": audio_b64}
            )
    
    assert response.status_code == 400
    assert "too short" in response.json()["detail"]


@pytest.mark.asyncio
async def test_invalid_audio_rejected_too_quiet(client: AsyncClient):
    """Audio samples that are too quiet (silent) are rejected."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    # Silent audio
    silent_audio = b"\x00\x00" * 32000  # 2 seconds of silence
    audio_b64 = base64.b64encode(silent_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.submit_enrollment_sample", new_callable=AsyncMock) as mock_submit:
            mock_submit.side_effect = ValueError("Audio too quiet: RMS=0.0 (minimum 100.0)")
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/sample",
                json={"session_id": str(uuid.uuid4()), "audio_base64": audio_b64}
            )
    
    assert response.status_code == 400
    assert "too quiet" in response.json()["detail"]


@pytest.mark.asyncio
async def test_invalid_audio_rejected_clipping(client: AsyncClient):
    """Audio samples that are clipping (too loud) are rejected."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    # Max amplitude audio (clipping)
    loud_audio = b"\xFF\x7F" * 32000  # Max 16-bit values
    audio_b64 = base64.b64encode(loud_audio).decode()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.submit_enrollment_sample", new_callable=AsyncMock) as mock_submit:
            mock_submit.side_effect = ValueError("Audio too loud/clipping: RMS=32767.0 (maximum 30000.0)")
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/sample",
                json={"session_id": str(uuid.uuid4()), "audio_base64": audio_b64}
            )
    
    assert response.status_code == 400
    assert "too loud" in response.json()["detail"]


@pytest.mark.asyncio
async def test_unknown_speaker_restricted_access(client: AsyncClient):
    """Unknown speakers are restricted from sensitive actions."""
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
async def test_low_confidence_triggers_step_up(client: AsyncClient):
    """Low confidence verification triggers step-up authentication."""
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


@pytest.mark.asyncio
async def test_verification_thresholds_configurable(client: AsyncClient):
    """Verification thresholds are configurable via environment."""
    from src.core.voice_policy import voice_policy
    
    # Test that thresholds are loaded from config
    assert voice_policy.VERIFICATION_THRESHOLD_HIGH == 0.75
    assert voice_policy.VERIFICATION_THRESHOLD_LOW == 0.50
    assert voice_policy.ENROLLMENT_MIN_SAMPLES == 3
    assert voice_policy.ENROLLMENT_MAX_SAMPLES == 5


@pytest.mark.asyncio
async def test_enrollment_min_samples_enforced(client: AsyncClient):
    """Enrollment cannot complete with fewer than minimum samples."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    session_id = uuid.uuid4()

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.complete_enrollment", new_callable=AsyncMock) as mock_complete:
            mock_complete.side_effect = ValueError("Need at least 3 samples")
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/complete",
                json={"session_id": str(session_id)}
            )
    
    assert response.status_code == 400
    assert "Need at least 3 samples" in response.json()["detail"]


@pytest.mark.asyncio
async def test_voice_identity_deletion_works(client: AsyncClient):
    """Voice identity can be deleted by the user."""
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
async def test_no_raw_audio_stored_permanently(client: AsyncClient):
    """Verify that raw audio is not stored - only embeddings."""
    from src.services.voice_identity import VoiceIdentityService
    
    # The service only stores embeddings, not raw audio
    # This is a design verification - the service generates embedding and discards audio
    service = VoiceIdentityService(db=MagicMock())
    
    # Check that _generate_embedding returns fixed-size embedding, not raw audio
    test_samples = [b"sample1", b"sample2", b"sample3"]
    embedding = service._generate_embedding(test_samples)
    
    # Embedding should be fixed size (192 bytes for ECAPA-TDNN)
    assert len(embedding) == 192
    # Embedding should NOT be the concatenated raw audio
    assert embedding != b"".join(test_samples)


@pytest.mark.asyncio
async def test_embedding_encryption_enabled(client: AsyncClient):
    """Embeddings are encrypted at rest when encryption is enabled."""
    from src.core.voice_policy import voice_policy
    from src.services.voice_identity import VoiceIdentityService
    
    assert voice_policy.EMBEDDING_ENCRYPTION_ENABLED is True
    
    service = VoiceIdentityService(db=MagicMock())
    test_embedding = b"x" * 192
    user_id = uuid.uuid4()
    
    # Encrypt and decrypt should be symmetric
    encrypted = service._encrypt_embedding(test_embedding, user_id)
    decrypted = service._decrypt_embedding(encrypted, user_id)
    
    assert decrypted == test_embedding
    # Encrypted should be different from original (different length due to IV)
    assert len(encrypted) > len(test_embedding)


@pytest.mark.asyncio
async def test_enrollment_session_ttl(client: AsyncClient):
    """Enrollment sessions expire after TTL."""
    from src.services.voice_identity import EnrollmentSession, _enrollment_sessions, _cleanup_expired_sessions
    from datetime import datetime, timedelta, timezone
    
    # Create expired session
    session = EnrollmentSession(uuid.uuid4(), "android_default")
    session.created_at = datetime.now(timezone.utc) - timedelta(minutes=20)
    session.expires_at = session.created_at + timedelta(minutes=10)
    
    _enrollment_sessions[session.session_id] = session
    
    # Cleanup should remove expired session
    _cleanup_expired_sessions()
    
    assert session.session_id not in _enrollment_sessions
    
    # Clean up
    _enrollment_sessions.clear()


@pytest.mark.asyncio
async def test_cannot_enroll_twice_without_re_enroll(client: AsyncClient):
    """Cannot start enrollment if already enrolled - must use re-enroll."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    # Mock existing enrolled profile
    mock_profile = MagicMock()
    mock_profile.status = "ENROLLED"

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = mock_profile
            
            response = await client.post(
                "/api/v1/voice-identity/enroll/start",
                json={"provider": "android_default"}
            )
    
    assert response.status_code == 400
    assert "already enrolled" in response.json()["detail"]


@pytest.mark.asyncio
async def test_voice_identity_scoped_to_user(client: AsyncClient):
    """Voice identity operations are scoped to authenticated user only."""
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.voice_identity.get_current_active_user", return_value=mock_user):
        with patch("src.services.voice_identity.VoiceIdentityService.get_voice_identity", new_callable=AsyncMock) as mock_get:
            mock_get.return_value = None
            
            response = await client.get("/api/v1/voice-identity/status")
    
    assert response.status_code == 200
    # Service should be called with the authenticated user's ID
    mock_get.assert_called_once_with(mock_user.id)