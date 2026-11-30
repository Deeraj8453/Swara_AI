import secrets
from typing import Literal
from pydantic_settings import BaseSettings, SettingsConfigDict
from pydantic import field_validator, model_validator

_PLACEHOLDER_MARKERS = (
    "replace_with",
    "your_gemini_api_key_here",
    "changeme",
    "placeholder",
)


def _is_placeholder(value: str) -> bool:
    v = (value or "").strip().lower()
    if not v:
        return True
    return any(marker in v for marker in _PLACEHOLDER_MARKERS)


class Settings(BaseSettings):
    PROJECT_NAME: str = "SWARA AI Backend"
    VERSION: str = "0.3.0"
    API_V1_STR: str = "/api/v1"

    # Mode & Environment: SWARA_MODE=demo | production
    SWARA_MODE: Literal["demo", "production"] = "demo"
    ENVIRONMENT: str = "development"

    # Database
    DATABASE_URL: str = "postgresql+asyncpg://swara:swara@localhost:5432/swara"

    # Database connection pool tuning
    DB_POOL_SIZE: int = 10
    DB_MAX_OVERFLOW: int = 20
    DB_POOL_TIMEOUT: int = 30

    # Redis
    REDIS_URL: str = "redis://localhost:6379/0"

    # Security — Required in production; generated per-process in demo mode if omitted.
    SECRET_KEY: str = ""
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60 * 24  # 1 day
    REFRESH_TOKEN_EXPIRE_MINUTES: int = 60 * 24 * 30  # 30 days

    # CORS & Request Limits
    CORS_ORIGINS: str = "http://localhost,http://localhost:8080,http://10.0.2.2"
    MAX_REQUEST_BYTES: int = 1_048_576  # 1 MB

    # AI Provider — Optional in demo mode, required in production mode.
    GEMINI_API_KEY: str = ""
    GEMINI_MODEL: str = "gemini-1.5-flash"
    AI_TIMEOUT_SECONDS: float = 20.0
    AI_MAX_RETRIES: int = 2

    # Payments (Future Feature — disabled unless real gateway credentials exist)
    PAYMENT_PROVIDER: str = "none"
    PAYMENT_PROVIDER_CONFIGURED: bool = False

    # Voice Identity — Configurable thresholds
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

    @field_validator("SWARA_MODE", mode="before")
    @classmethod
    def normalize_mode(cls, v: str) -> str:
        mode = (v or "demo").strip().lower()
        if mode not in ("demo", "production"):
            raise ValueError("SWARA_MODE must be 'demo' or 'production'")
        return mode

    @model_validator(mode="after")
    def validate_mode_security(self) -> "Settings":
        if self.SWARA_MODE == "production":
            if len(self.SECRET_KEY.strip()) < 32 or _is_placeholder(self.SECRET_KEY):
                raise ValueError(
                    "In production mode, SECRET_KEY must be set to a strong non-placeholder value >= 32 chars"
                )
            if _is_placeholder(self.GEMINI_API_KEY):
                raise ValueError(
                    "In production mode, GEMINI_API_KEY must be set to a valid API key"
                )
        else:
            # Demo mode: generate a fresh ephemeral secret if omitted or placeholder
            if len(self.SECRET_KEY.strip()) < 32 or _is_placeholder(self.SECRET_KEY):
                self.SECRET_KEY = secrets.token_hex(32)
            if _is_placeholder(self.GEMINI_API_KEY):
                self.GEMINI_API_KEY = ""
        return self

    @property
    def is_demo_mode(self) -> bool:
        return self.SWARA_MODE == "demo"

    @property
    def is_ai_configured(self) -> bool:
        return not _is_placeholder(self.GEMINI_API_KEY)

    @property
    def cors_origins_list(self) -> list[str]:
        return [o.strip() for o in self.CORS_ORIGINS.split(",") if o.strip()]

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        case_sensitive=True,
        extra="ignore",
    )


settings = Settings()
