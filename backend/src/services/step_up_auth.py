from datetime import datetime, timedelta, timezone
from typing import Optional, Literal
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import Column, String, DateTime, ForeignKey, Boolean, func
from sqlalchemy.dialects.postgresql import UUID
import uuid
from src.db.base_class import Base
from src.core.redis_client import redis_client
from src.db.session import get_db
from fastapi import Depends


class StepUpAuthSession(Base):
    """Temporary step-up authentication session for sensitive actions."""
    __tablename__ = "step_up_auth_sessions"

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4, index=True)
    user_id = Column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False, index=True)
    action = Column(String(100), nullable=False)  # e.g., "view_memories", "delete_conversation"
    verified = Column(Boolean, default=False)
    created_at = Column(DateTime(timezone=True), server_default=func.now())
    expires_at = Column(DateTime(timezone=True), nullable=False)


class StepUpAuthManager:
    """
    Manages step-up authentication for sensitive actions.
    
    When voice verification confidence is low or unknown speaker is detected,
    sensitive actions require additional authentication (biometric/PIN).
    """
    
    # Actions that require step-up authentication when voice is not verified
    SENSITIVE_ACTIONS = {
        "view_memories",
        "view_conversations", 
        "delete_memory",
        "delete_conversation",
        "delete_all_memories",
        "change_password",
        "change_email",
        "delete_account",
        "manage_connected_services",
        "view_private_notifications",
        "access_financial_info",
        "export_data",
        "manage_voice_identity",
    }
    
    # TTL for step-up auth sessions (5 minutes)
    SESSION_TTL_MINUTES = 5

    def __init__(self, db: AsyncSession):
        self.db = db

    async def requires_step_up(
        self,
        user_id: uuid.UUID,
        action: str,
        voice_verified: bool
    ) -> tuple[bool, str]:
        """
        Determine if an action requires step-up authentication.
        
        Returns:
            tuple: (requires_step_up, reason)
        """
        # If action is not sensitive, no step-up needed
        if action not in self.SENSITIVE_ACTIONS:
            return False, ""
        
        # If voice is verified with high confidence, no step-up needed
        if voice_verified:
            return False, ""
        
        return True, f"Action '{action}' requires step-up authentication when voice is not verified"

    async def create_step_up_session(
        self,
        user_id: uuid.UUID,
        action: str
    ) -> uuid.UUID:
        """Create a new step-up authentication session."""
        session_id = uuid.uuid4()
        expires_at = datetime.now(timezone.utc) + timedelta(minutes=self.SESSION_TTL_MINUTES)
        
        session = StepUpAuthSession(
            id=session_id,
            user_id=user_id,
            action=action,
            verified=False,
            expires_at=expires_at
        )
        self.db.add(session)
        await self.db.commit()
        
        # Also store in Redis for quick lookup
        await redis_client.setex(
            f"step_up:{session_id}",
            self.SESSION_TTL_MINUTES * 60,
            f"{user_id}:{action}"
        )
        
        return session_id

    async def verify_step_up_session(
        self,
        session_id: uuid.UUID,
        user_id: uuid.UUID
    ) -> bool:
        """Verify and mark step-up session as completed."""
        # Check Redis first
        redis_key = f"step_up:{session_id}"
        session_data = await redis_client.get(redis_key)
        if not session_data:
            return False
        
        # Verify session belongs to user
        expected = f"{user_id}:"
        if not session_data.startswith(str(user_id)):
            return False
        
        # Mark as verified in DB
        result = await self.db.execute(
            select(StepUpAuthSession).where(
                StepUpAuthSession.id == session_id,
                StepUpAuthSession.user_id == user_id
            )
        )
        session = result.scalar_one_or_none()
        if not session or session.expires_at < datetime.now(timezone.utc):
            return False
        
        session.verified = True
        await self.db.commit()
        
        # Update Redis
        await redis_client.setex(
            redis_key,
            self.SESSION_TTL_MINUTES * 60,
            f"{session_data}:verified"
        )
        
        return True

    async def check_step_up_verified(
        self,
        session_id: uuid.UUID,
        user_id: uuid.UUID
    ) -> bool:
        """Check if step-up session is verified."""
        redis_key = f"step_up:{session_id}"
        session_data = await redis_client.get(redis_key)
        if not session_data:
            return False
        
        return session_data.endswith(":verified")

    async def cleanup_expired_sessions(self) -> int:
        """Clean up expired step-up sessions."""
        result = await self.db.execute(
            select(StepUpAuthSession).where(
                StepUpAuthSession.expires_at < datetime.now(timezone.utc)
            )
        )
        sessions = result.scalars().all()
        count = len(sessions)
        for session in sessions:
            await self.db.delete(session)
            await redis_client.delete(f"step_up:{session.id}")
        if count > 0:
            await self.db.commit()
        return count


# Dependency for FastAPI
async def get_step_up_auth_manager(
    db: AsyncSession = Depends(get_db)
) -> StepUpAuthManager:
    return StepUpAuthManager(db)