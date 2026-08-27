from src.core.config import settings


class VoiceVerificationPolicy:
    """
    Centralized voice verification policy configuration.
    Reads thresholds from application settings (environment variables).
    All thresholds are configurable - no hardcoded values.
    """

    # Verification thresholds (cosine similarity 0.0 - 1.0)
    VERIFICATION_THRESHOLD_HIGH: float = settings.VOICE_VERIFICATION_THRESHOLD_HIGH
    VERIFICATION_THRESHOLD_LOW: float = settings.VOICE_VERIFICATION_THRESHOLD_LOW

    # Enrollment configuration
    ENROLLMENT_MIN_SAMPLES: int = settings.VOICE_ENROLLMENT_MIN_SAMPLES
    ENROLLMENT_MAX_SAMPLES: int = settings.VOICE_ENROLLMENT_MAX_SAMPLES
    ENROLLMENT_MIN_DURATION_MS: int = settings.VOICE_ENROLLMENT_MIN_DURATION_MS
    ENROLLMENT_MAX_DURATION_MS: int = settings.VOICE_ENROLLMENT_MAX_DURATION_MS
    ENROLLMENT_MIN_QUALITY_SCORE: float = settings.VOICE_ENROLLMENT_MIN_QUALITY_SCORE

    # Audio quality thresholds
    AUDIO_MIN_RMS: float = settings.VOICE_AUDIO_MIN_RMS
    AUDIO_MAX_RMS: float = settings.VOICE_AUDIO_MAX_RMS
    AUDIO_SAMPLE_RATE: int = settings.VOICE_AUDIO_SAMPLE_RATE
    AUDIO_CHANNELS: int = settings.VOICE_AUDIO_CHANNELS

    # Verification behavior
    VERIFICATION_TIMEOUT_MS: int = settings.VOICE_VERIFICATION_TIMEOUT_MS
    VERIFICATION_MAX_RETRIES: int = settings.VOICE_VERIFICATION_MAX_RETRIES

    # Session management
    ENROLLMENT_SESSION_TTL_MINUTES: int = settings.VOICE_ENROLLMENT_SESSION_TTL_MINUTES

    # Provider configuration
    DEFAULT_PROVIDER: str = settings.VOICE_DEFAULT_PROVIDER
    SUPPORTED_PROVIDERS: list[str] = settings.VOICE_SUPPORTED_PROVIDERS.split(",")

    # Encryption
    EMBEDDING_ENCRYPTION_ENABLED: bool = settings.VOICE_EMBEDDING_ENCRYPTION_ENABLED

    # Step-up authentication
    STEP_UP_REQUIRED_FOR_SENSITIVE: bool = settings.VOICE_STEP_UP_REQUIRED_FOR_SENSITIVE

    # Liveness detection (placeholder for future implementation)
    LIVENESS_DETECTION_ENABLED: bool = settings.VOICE_LIVENESS_DETECTION_ENABLED


# Global policy instance
voice_policy = VoiceVerificationPolicy()


def get_verification_state(confidence: float) -> tuple[str, bool]:
    """
    Determine verification state and step-up requirement from confidence score.

    Returns:
        tuple: (state, requires_step_up)
    """
    if confidence >= voice_policy.VERIFICATION_THRESHOLD_HIGH:
        return ("VERIFIED", False)
    elif confidence >= voice_policy.VERIFICATION_THRESHOLD_LOW:
        return ("LOW_CONFIDENCE", voice_policy.STEP_UP_REQUIRED_FOR_SENSITIVE)
    else:
        return ("UNKNOWN_SPEAKER", True)


def validate_audio_quality(rms: float, duration_ms: int) -> tuple[bool, str | None]:
    """
    Validate audio quality for enrollment/verification.

    Returns:
        tuple: (is_valid, error_message)
    """
    if duration_ms < voice_policy.ENROLLMENT_MIN_DURATION_MS:
        return False, f"Audio too short: {duration_ms}ms (minimum {voice_policy.ENROLLMENT_MIN_DURATION_MS}ms)"
    if duration_ms > voice_policy.ENROLLMENT_MAX_DURATION_MS:
        return False, f"Audio too long: {duration_ms}ms (maximum {voice_policy.ENROLLMENT_MAX_DURATION_MS}ms)"
    if rms < voice_policy.AUDIO_MIN_RMS:
        return False, f"Audio too quiet: RMS={rms:.1f} (minimum {voice_policy.AUDIO_MIN_RMS})"
    if rms > voice_policy.AUDIO_MAX_RMS:
        return False, f"Audio too loud/clipping: RMS={rms:.1f} (maximum {voice_policy.AUDIO_MAX_RMS})"
    return True, None