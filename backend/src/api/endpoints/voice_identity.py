from typing import Any
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
import uuid

from src.api.deps import get_current_active_user, get_db
from src.models.user import User
from src.schemas.voice_identity import (
    VoiceIdentityResponse,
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
from src.services.voice_identity import VoiceIdentityService

router = APIRouter()


@router.get("/status", response_model=VoiceIdentityResponse)
async def get_voice_identity_status(
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Get voice identity status for the current user.
    Returns NOT_ENROLLED if no voice identity exists.
    """
    service = VoiceIdentityService(db)
    profile = await service.get_voice_identity(current_user.id)
    
    if not profile:
        # Return default NOT_ENROLLED response
        return VoiceIdentityResponse(
            id=uuid.uuid4(),  # placeholder
            user_id=current_user.id,
            status="NOT_ENROLLED",
            provider="",
            model_version="",
            enrollment_version=0,
            quality_score=None,
            sample_count=0,
            last_verified_at=None,
            created_at=None,
            updated_at=None,
        )
    
    return await service._profile_to_response(profile)


@router.post("/enroll/start", response_model=EnrollmentStartResponse)
async def start_voice_enrollment(
    request: EnrollmentStartRequest,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Start a new voice enrollment session.
    User must be authenticated. Returns a session ID for submitting samples.
    """
    service = VoiceIdentityService(db)
    try:
        return await service.start_enrollment(current_user, request)
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))


@router.post("/enroll/sample", response_model=EnrollmentSampleResponse)
async def submit_enrollment_sample(
    request: EnrollmentSampleRequest,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Submit a voice sample for enrollment.
    Audio must be base64-encoded 16kHz 16-bit PCM mono.
    """
    service = VoiceIdentityService(db)
    try:
        return await service.submit_enrollment_sample(current_user, request)
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))


@router.post("/enroll/complete", response_model=EnrollmentCompleteResponse)
async def complete_enrollment(
    request: EnrollmentCompleteRequest,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Complete enrollment and generate speaker embedding.
    Requires minimum number of samples to have been submitted.
    """
    service = VoiceIdentityService(db)
    try:
        return await service.complete_enrollment(current_user, request)
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))


@router.post("/enroll/cancel", response_model=VoiceIdentityDeleteResponse)
async def cancel_enrollment(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """Cancel an active enrollment session."""
    service = VoiceIdentityService(db)
    try:
        return await service.cancel_enrollment(current_user, session_id)
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))


@router.post("/verify", response_model=VerificationResponse)
async def verify_speaker(
    request: VerificationRequest,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Verify the current speaker against enrolled voice identity.
    Returns verification state and confidence score.
    """
    service = VoiceIdentityService(db)
    return await service.verify_speaker(current_user, request)


@router.delete("/", response_model=VoiceIdentityDeleteResponse)
async def delete_voice_identity(
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Delete voice identity for the current user.
    Disables voice verification for this account.
    """
    service = VoiceIdentityService(db)
    return await service.delete_voice_identity(current_user)


@router.post("/re-enroll", response_model=EnrollmentStartResponse)
async def re_enroll_voice_identity(
    request: ReEnrollRequest,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Re-enroll voice identity (deletes existing and starts fresh).
    """
    service = VoiceIdentityService(db)
    try:
        return await service.re_enroll(current_user, request)
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))