import uuid
import base64
import hashlib
import secrets
from datetime import datetime, timedelta, timezone
from typing import Optional, List, Tuple
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import delete

from src.models.voice_identity import VoiceIdentityProfile
from src.models.user import User
from src.schemas.voice_identity import (
    VoiceIdentityStatus,
    VerificationState,
    EnrollmentStartRequest,
    EnrollmentStartResponse,
    EnrollmentSampleRequest,
    EnrollmentSampleResponse,
    EnrollmentCompleteRequest,
    EnrollmentCompleteResponse,
    VerificationRequest,
    VerificationResponse,
    VoiceIdentityDeleteResponse,
    ReEnrollRequest,
)
from src.core.voice_policy import voice_policy, get_verification_state, validate_audio_quality
from src.core.security import get_password_hash
from src.services.step_up_auth import StepUpAuthManager


class EnrollmentSession:
    """In-memory enrollment session (use Redis in production for multi-instance)."""
    def __init__(self, user_id: uuid.UUID, provider: str):
        self.session_id = uuid.uuid4()
        self.user_id = user_id
        self.provider = provider
        self.samples: List[bytes] = []
        self.created_at = datetime.now(timezone.utc)
        self.expires_at = self.created_at + timedelta(minutes=voice_policy.ENROLLMENT_SESSION_TTL_MINUTES)

    def is_expired(self) -> bool:
        return datetime.now(timezone.utc) > self.expires_at

    def can_accept_sample(self) -> bool:
        return len(self.samples) < voice_policy.ENROLLMENT_MAX_SAMPLES and not self.is_expired()

    def is_complete(self) -> bool:
        return len(self.samples) >= voice_policy.ENROLLMENT_MIN_SAMPLES


# In-memory session store (replace with Redis in production)
_enrollment_sessions: dict[uuid.UUID, EnrollmentSession] = {}


def _cleanup_expired_sessions() -> None:
    global _enrollment_sessions
    now = datetime.now(timezone.utc)
    _enrollment_sessions = {
        k: v for k, v in _enrollment_sessions.items()
        if v.expires_at > now
    }


class VoiceIdentityService:
    """
    Service for managing voice identity enrollment, verification, and lifecycle.
    
    Separates speaker verification (identity) from speech recognition (content).
    All sensitive operations require authenticated user context.
    """

    def __init__(self, db: AsyncSession):
        self.db = db
        self.step_up_auth = StepUpAuthManager(db)

    # ─── Enrollment ────────────────────────────────────────────────────────────

    async def start_enrollment(self, user: User, request: EnrollmentStartRequest) -> EnrollmentStartResponse:
        """Start a new voice enrollment session for the authenticated user."""
        # Check if user already has voice identity
        existing = await self.get_voice_identity(user.id)
        if existing and existing.status == VoiceIdentityStatus.ENROLLED:
            raise ValueError("Voice identity already enrolled. Use re-enroll to replace.")

        # Validate provider
        if request.provider not in voice_policy.SUPPORTED_PROVIDERS:
            raise ValueError(f"Unsupported provider: {request.provider}. Supported: {voice_policy.SUPPORTED_PROVIDERS}")

        # Create enrollment session
        session = EnrollmentSession(user.id, request.provider)
        _cleanup_expired_sessions()
        _enrollment_sessions[session.session_id] = session

        return EnrollmentStartResponse(
            session_id=session.session_id,
            message=f"Enrollment started. Provide {voice_policy.ENROLLMENT_MIN_SAMPLES}-{voice_policy.ENROLLMENT_MAX_SAMPLES} voice samples."
        )

    async def submit_enrollment_sample(
        self,
        user: User,
        request: EnrollmentSampleRequest
    ) -> EnrollmentSampleResponse:
        """Submit a voice sample for enrollment."""
        _cleanup_expired_sessions()
        
        session = _enrollment_sessions.get(request.session_id)
        if not session:
            raise ValueError("Enrollment session not found or expired")
        if session.user_id != user.id:
            raise ValueError("Session does not belong to current user")
        if not session.can_accept_sample():
            raise ValueError("Cannot accept more samples (max reached or session expired)")

        # Decode and validate audio
        try:
            audio_data = base64.b64decode(request.audio_base64)
        except Exception:
            raise ValueError("Invalid base64 audio data")

        # Validate audio quality
        duration_ms = len(audio_data) / (voice_policy.AUDIO_SAMPLE_RATE * 2) * 1000  # 16-bit = 2 bytes
        rms = self._calculate_rms(audio_data)
        
        is_valid, error = validate_audio_quality(rms, int(duration_ms))
        if not is_valid:
            raise ValueError(error)

        # Store sample
        session.samples.append(audio_data)
        sample_index = len(session.samples)

        # Calculate provisional quality score
        quality_score = min(1.0, rms / 5000.0)  # Simplified quality metric

        return EnrollmentSampleResponse(
            sample_index=sample_index,
            quality_score=quality_score,
            message=f"Sample {sample_index} accepted. {voice_policy.ENROLLMENT_MIN_SAMPLES - sample_index} more needed." if sample_index < voice_policy.ENROLLMENT_MIN_SAMPLES else "Minimum samples reached. You can complete enrollment."
        )

    async def complete_enrollment(
        self,
        user: User,
        request: EnrollmentCompleteRequest
    ) -> EnrollmentCompleteResponse:
        """Complete enrollment and generate speaker embedding."""
        _cleanup_expired_sessions()
        
        session = _enrollment_sessions.get(request.session_id)
        if not session:
            raise ValueError("Enrollment session not found or expired")
        if session.user_id != user.id:
            raise ValueError("Session does not belong to current user")
        if not session.is_complete():
            raise ValueError(f"Need at least {voice_policy.ENROLLMENT_MIN_SAMPLES} samples")

        # Generate speaker embedding from samples
        embedding = self._generate_embedding(session.samples)
        quality_score = self._calculate_overall_quality(session.samples)

        # Encrypt embedding if enabled
        if voice_policy.EMBEDDING_ENCRYPTION_ENABLED:
            embedding = self._encrypt_embedding(embedding, user.id)

        # Create or update voice identity profile
        profile = await self.get_voice_identity(user.id)
        if profile:
            profile.status = VoiceIdentityStatus.ENROLLED
            provider = session.provider
            model_version = "1.0"
            enrollment_version = profile.enrollment_version + 1
            profile.provider = provider
            profile.model_version = model_version
            profile.enrollment_version = enrollment_version
            profile.embedding = embedding
            profile.quality_score = quality_score
            profile.sample_count = len(session.samples)
            profile.updated_at = datetime.now(timezone.utc)
        else:
            profile = VoiceIdentityProfile(
                user_id=user.id,
                status=VoiceIdentityStatus.ENROLLED,
                provider=session.provider,
                model_version="1.0",
                enrollment_version=1,
                embedding=embedding,
                quality_score=quality_score,
                sample_count=len(session.samples),
            )
            self.db.add(profile)

        await self.db.commit()
        await self.db.refresh(profile)

        # Clean up session
        del _enrollment_sessions[request.session_id]

        return EnrollmentCompleteResponse(
            voice_identity=await self._profile_to_response(profile),
            message="Voice identity enrolled successfully"
        )

    async def cancel_enrollment(self, user: User, session_id: uuid.UUID) -> VoiceIdentityDeleteResponse:
        """Cancel an enrollment session."""
        _cleanup_expired_sessions()
        session = _enrollment_sessions.get(session_id)
        if not session or session.user_id != user.id:
            raise ValueError("Session not found")
        del _enrollment_sessions[session_id]
        return VoiceIdentityDeleteResponse(message="Enrollment cancelled")

    # ─── Verification ──────────────────────────────────────────────────────────

    async def verify_speaker(self, user: User, request: VerificationRequest) -> VerificationResponse:
        """Verify speaker against enrolled voice identity."""
        profile = await self.get_voice_identity(user.id)
        if not profile or profile.status != VoiceIdentityStatus.ENROLLED:
            return VerificationResponse(
                state=VerificationState.ENROLLMENT_REQUIRED,
                message="Voice identity not enrolled",
                requires_step_up=True
            )

        # Decode audio
        try:
            audio_data = base64.b64decode(request.audio_base64)
        except Exception:
            return VerificationResponse(
                state=VerificationState.ERROR,
                message="Invalid audio data",
                requires_step_up=True
            )

        # Validate audio quality
        duration_ms = len(audio_data) / (voice_policy.AUDIO_SAMPLE_RATE * 2) * 1000
        rms = self._calculate_rms(audio_data)
        is_valid, error = validate_audio_quality(rms, int(duration_ms))
        if not is_valid:
            return VerificationResponse(
                state=VerificationState.ERROR,
                message=error,
                requires_step_up=True
            )

        # Generate embedding from verification audio
        test_embedding = self._generate_embedding([audio_data])

        # Compare with stored embedding
        stored_embedding = profile.embedding
        if voice_policy.EMBEDDING_ENCRYPTION_ENABLED:
            stored_embedding = self._decrypt_embedding(stored_embedding, user.id)

        if not stored_embedding:
            return VerificationResponse(
                state=VerificationState.ERROR,
                message="No reference embedding available",
                requires_step_up=True
            )

        confidence = self._compare_embeddings(test_embedding, stored_embedding)
        state, requires_step_up = get_verification_state(confidence)

        # Update last verified timestamp on success
        if state == "VERIFIED":
            profile.last_verified_at = datetime.now(timezone.utc)
            await self.db.commit()

        return VerificationResponse(
            state=state,  # type: ignore
            confidence=confidence,
            message=f"Verification {state.lower()}",
            requires_step_up=requires_step_up
        )

    # ─── Management ────────────────────────────────────────────────────────────

    async def get_voice_identity(self, user_id: uuid.UUID) -> Optional[VoiceIdentityProfile]:
        """Get voice identity profile for user."""
        result = await self.db.execute(
            select(VoiceIdentityProfile).where(VoiceIdentityProfile.user_id == user_id)
        )
        return result.scalar_one_or_none()

    async def delete_voice_identity(self, user: User) -> VoiceIdentityDeleteResponse:
        """Delete voice identity (disable)."""
        profile = await self.get_voice_identity(user.id)
        if not profile:
            return VoiceIdentityDeleteResponse(message="No voice identity to delete")

        await self.db.delete(profile)
        await self.db.commit()
        return VoiceIdentityDeleteResponse(message="Voice identity deleted successfully")

    async def re_enroll(self, user: User, request: ReEnrollRequest) -> EnrollmentStartResponse:
        """Start re-enrollment (deletes existing profile)."""
        # Delete existing
        await self.delete_voice_identity(user)
        # Start fresh
        return await self.start_enrollment(user, EnrollmentStartRequest(provider=request.provider))

    async def check_sensitive_action_access(
        self,
        user: User,
        action: str,
        verification_state: str
    ) -> tuple[bool, str, Optional[uuid.UUID]]:
        """
        Check if user can perform a sensitive action based on voice verification state.
        
        Returns:
            tuple: (allowed, reason, step_up_session_id)
            - allowed: True if action can proceed
            - reason: Explanation if not allowed
            - step_up_session_id: Session ID if step-up authentication is required
        """
        # Check if action is sensitive
        if action not in self.step_up_auth.SENSITIVE_ACTIONS:
            return True, "", None
        
        # Voice verified with high confidence - allow
        if verification_state == "VERIFIED":
            return True, "", None
        
        # Voice not verified or low confidence - require step-up
        voice_verified = verification_state == "VERIFIED"
        requires_step_up, reason = await self.step_up_auth.requires_step_up(
            user.id, action, voice_verified
        )
        
        if not requires_step_up:
            return True, "", None
        
        # Create step-up session
        session_id = await self.step_up_auth.create_step_up_session(user.id, action)
        return False, reason, session_id

    # ─── Internal Helpers ──────────────────────────────────────────────────────

    def _calculate_rms(self, audio_data: bytes) -> float:
        """Calculate RMS energy of audio data (16-bit PCM)."""
        if not audio_data:
            return 0.0
        import struct
        samples = struct.unpack(f"<{len(audio_data)//2}h", audio_data)
        sum_squares = sum(s * s for s in samples)
        return (sum_squares / len(samples)) ** 0.5

    def _generate_embedding(self, samples: List[bytes]) -> bytes:
        """
        Generate speaker embedding from audio samples.
        
        This is a PLACEHOLDER implementation using deterministic hashing.
        In production, replace with a proper speaker embedding model (ECAPA-TDNN, etc.)
        """
        # Combine all samples
        combined = b"".join(samples)
        # Create deterministic embedding from hash
        hash_bytes = hashlib.sha256(combined).digest()
        # Pad to 192 bytes (typical embedding size for ECAPA-TDNN)
        embedding = hash_bytes + hash_bytes[:64]
        return embedding

    def _calculate_overall_quality(self, samples: List[bytes]) -> float:
        """Calculate overall quality score from samples."""
        if not samples:
            return 0.0
        total_rms = sum(self._calculate_rms(s) for s in samples)
        avg_rms = total_rms / len(samples)
        return min(1.0, avg_rms / 5000.0)

    def _encrypt_embedding(self, embedding: bytes, user_id: uuid.UUID) -> bytes:
        """
        Encrypt embedding for storage.
        
        PLACEHOLDER: In production, use proper encryption (e.g., Fernet with user-specific key
        derived from master key + user_id, or hardware-backed keystore).
        """
        # Simple XOR with user-specific key (NOT SECURE - replace with real encryption)
        key = hashlib.sha256(str(user_id).encode() + b"swara_embedding_key").digest()
        encrypted = bytes(a ^ b for a, b in zip(embedding, key * (len(embedding) // len(key) + 1)))
        return encrypted

    def _decrypt_embedding(self, encrypted: bytes, user_id: uuid.UUID) -> bytes:
        """Decrypt embedding (XOR is symmetric)."""
        return self._encrypt_embedding(encrypted, user_id)

    def _compare_embeddings(self, emb1: bytes, emb2: bytes) -> float:
        """
        Compare two embeddings using cosine similarity.
        
        PLACEHOLDER: In production, use proper cosine similarity on float vectors.
        """
        if len(emb1) != len(emb2):
            return 0.0
        # Simple byte-level similarity (placeholder)
        matches = sum(1 for a, b in zip(emb1, emb2) if a == b)
        return matches / len(emb1)

    async def _profile_to_response(self, profile: VoiceIdentityProfile):
        """Convert profile to response schema."""
        from src.schemas.voice_identity import VoiceIdentityResponse
        return VoiceIdentityResponse(
            id=profile.id,
            user_id=profile.user_id,
            status=profile.status,
            provider=profile.provider,
            model_version=profile.model_version,
            enrollment_version=profile.enrollment_version,
            quality_score=profile.quality_score,
            sample_count=profile.sample_count,
            last_verified_at=profile.last_verified_at,
            created_at=profile.created_at,
            updated_at=profile.updated_at,
        )