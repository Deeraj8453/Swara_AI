from pydantic_settings import BaseSettings, SettingsConfigDict
from pydantic import field_validator

class Settings(BaseSettings):
    PROJECT_NAME: str = "SWARA AI Backend"
    VERSION: str = "0.2.0"
    API_V1_STR: str = "/api/v1"

    # Environment
    ENVIRONMENT: str = "development"

    # Database
    DATABASE_URL: str = "postgresql+asyncpg://swara:swara@localhost:5432/swara"

    # Database connection pool tuning
    DB_POOL_SIZE: int = 10
    DB_MAX_OVERFLOW: int = 20
    DB_POOL_TIMEOUT: int = 30

    # Redis
    REDIS_URL: str = "redis://localhost:6379/0"

    # Security — NO fallback. App refuses to start without a real secret key.
    SECRET_KEY: str
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60 * 24  # 1 day
    REFRESH_TOKEN_EXPIRE_MINUTES: int = 60 * 24 * 30  # 30 days

    # AI — NO fallback. App refuses to start without a real API key.
    GEMINI_API_KEY: str
    GEMINI_MODEL: str = "gemini-1.5-flash"

    # Voice Identity — Configurable thresholds (no hardcoded values)
    VOICE_VERIFICATION_THRESHOLD_HIGH: float = 0.75
    VOICE_VERIFICATION_THRESHOLD_LOW: float = 0.50
    VOICE_ENROLLMENT_MIN_SAMPLES: int = 3
    VOICE_ENROLLMENT_MAX_SAMPLES: int = 5
    VOICE_ENROLLMENT_MIN_DURATION_MS: int = 2000
    VOICE_ENROLLMENT_MAX_DURATION_MS: int = 10000
    VOICE_ENROLLMENT_MIN_QUALITY_SCORE: float = 0.6
    VOICE_AUDIO_MIN_RMS: float = 100.0
    VOICE_AUDIO_MAX_RMS: float = 30000.0
    VOICE_AUDIO_SAMPLE_RATE: int = 16000
    VOICE_AUDIO_CHANNELS: int = 1
    VOICE_VERIFICATION_TIMEOUT_MS: int = 5000
    VOICE_VERIFICATION_MAX_RETRIES: int = 2
    VOICE_ENROLLMENT_SESSION_TTL_MINUTES: int = 10
    VOICE_DEFAULT_PROVIDER: str = "android_default"
    VOICE_SUPPORTED_PROVIDERS: str = "android_default,ecapa_tdnn"
    VOICE_EMBEDDING_ENCRYPTION_ENABLED: bool = True
    VOICE_STEP_UP_REQUIRED_FOR_SENSITIVE: bool = True
    VOICE_LIVENESS_DETECTION_ENABLED: bool = False

    @field_validator("SECRET_KEY")
    @classmethod
    def secret_key_must_be_strong(cls, v: str) -> str:
        if len(v) < 32:
            raise ValueError("SECRET_KEY must be at least 32 characters long")
        return v

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        case_sensitive=True
    )

settings = Settings()
