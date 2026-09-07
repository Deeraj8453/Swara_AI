from pydantic import BaseModel, Field
from typing import Optional, Literal
from datetime import datetime
import uuid


VoiceIdentityStatus = Literal["NOT_ENROLLED", "ENROLLING", "ENROLLED", "DISABLED", "ERROR"]
VerificationState = Literal["VERIFIED", "UNVERIFIED", "LOW_CONFIDENCE", "UNKNOWN_SPEAKER", "ENROLLMENT_REQUIRED", "ERROR"]


class VoiceIdentityBase(BaseModel):
    status: str
    provider: str
    model_version: str
    enrollment_version: int
    quality_score: Optional[float] = None
    sample_count: int
    last_verified_at: Optional[datetime] = None


class VoiceIdentityResponse(VoiceIdentityBase):
    id: uuid.UUID
    user_id: uuid.UUID
    created_at: Optional[datetime] = None
    updated_at: Optional[datetime] = None

    class Config:
        from_attributes = True


class EnrollmentStartRequest(BaseModel):
    provider: str = "android_default"


class EnrollmentStartResponse(BaseModel):
    session_id: uuid.UUID
    message: str


class EnrollmentSampleRequest(BaseModel):
    session_id: uuid.UUID
    audio_base64: str = Field(..., description="Base64 encoded audio sample (16kHz, 16-bit PCM, mono)")


class EnrollmentSampleResponse(BaseModel):
    sample_index: int
    quality_score: Optional[float] = None
    message: str


class EnrollmentCompleteRequest(BaseModel):
    session_id: uuid.UUID


class EnrollmentCompleteResponse(BaseModel):
    voice_identity: VoiceIdentityResponse
    message: str


class VerificationRequest(BaseModel):
    audio_base64: str = Field(..., description="Base64 encoded audio for verification (16kHz, 16-bit PCM, mono)")


class VerificationResponse(BaseModel):
    state: VerificationState
    confidence: Optional[float] = None
    message: str
    requires_step_up: bool = False


class VoiceIdentityDeleteResponse(BaseModel):
    message: str


class ReEnrollRequest(BaseModel):
    provider: str = "android_default"