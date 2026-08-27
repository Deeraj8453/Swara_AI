from typing import Any
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
import uuid
from pydantic import BaseModel

from src.api.deps import get_current_active_user, get_db
from src.models.user import User
from src.services.step_up_auth import StepUpAuthManager, StepUpAuthSession
from src.services.voice_identity import VoiceIdentityService
from src.schemas.voice_identity import VerificationState

router = APIRouter()


class StepUpAuthRequest(BaseModel):
    session_id: uuid.UUID
    biometric_verified: bool = True  # Set to true when Android biometric auth succeeds


class StepUpAuthResponse(BaseModel):
    success: bool
    message: str
    action: str | None = None


class StepUpChallengeResponse(BaseModel):
    requires_step_up: bool
    session_id: uuid.UUID | None = None
    message: str
    action: str


@router.post("/challenge", response_model=StepUpChallengeResponse)
async def check_step_up_required(
    action: str,
    verification_state: str,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Check if a sensitive action requires step-up authentication.
    Returns a session ID if step-up is required.
    """
    service = VoiceIdentityService(db)
    allowed, reason, session_id = await service.check_sensitive_action_access(
        current_user, action, verification_state
    )
    
    return StepUpChallengeResponse(
        requires_step_up=not allowed,
        session_id=session_id,
        message=reason if not allowed else "Action allowed",
        action=action
    )


@router.post("/verify", response_model=StepUpAuthResponse)
async def verify_step_up_auth(
    request: StepUpAuthRequest,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Verify step-up authentication (biometric/PIN).
    Call this after the user completes device biometric authentication.
    """
    step_up_manager = StepUpAuthManager(db)
    
    # Verify the step-up session
    verified = await step_up_manager.verify_step_up_session(
        request.session_id, current_user.id
    )
    
    if not verified:
        raise HTTPException(
            status_code=400,
            detail="Invalid or expired step-up session"
        )
    
    # Get the action from the session
    result = await db.execute(
        select(StepUpAuthSession).where(
            StepUpAuthSession.id == request.session_id,
            StepUpAuthSession.user_id == current_user.id
        )
    )
    session = result.scalar_one_or_none()
    
    if not session:
        raise HTTPException(status_code=404, detail="Step-up session not found")
    
    return StepUpAuthResponse(
        success=True,
        message="Step-up authentication successful",
        action=session.action
    )


@router.get("/status/{session_id}")
async def get_step_up_status(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """Check the status of a step-up authentication session."""
    step_up_manager = StepUpAuthManager(db)
    
    verified = await step_up_manager.check_step_up_verified(session_id, current_user.id)
    
    return {
        "session_id": session_id,
        "verified": verified
    }