from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import func
from pydantic import BaseModel
from typing import List, Dict, Any

from src.api.deps import get_current_superuser, get_db
from src.models.user import User
from src.models.conversation import Conversation, Message
from src.ai.prompt_manager import PromptManager
import logging

router = APIRouter()

class PromptUpdateRequest(BaseModel):
    feature: str
    version: str
    text: str

@router.get("/stats", response_model=Dict[str, Any])
async def get_stats(
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_superuser)
):
    """
    Get general admin statistics (active users, total conversations).
    """
    users_result = await db.execute(select(func.count(User.id)))
    active_users = users_result.scalar() or 0

    convs_result = await db.execute(select(func.count(Conversation.id)))
    total_conversations = convs_result.scalar() or 0
    
    # Mock error rate for MVP
    error_rate = 0.02

    return {
        "active_users": active_users,
        "total_conversations": total_conversations,
        "error_rate": error_rate
    }

@router.get("/users")
async def list_users(
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_superuser),
    skip: int = 0,
    limit: int = 50  # FIX: Added pagination — was unbounded select(User) which OOMs on large tables
):
    result = await db.execute(select(User).offset(skip).limit(limit))
    users = result.scalars().all()
    return [{"id": str(u.id), "email": u.email, "is_active": u.is_active, "tokens_used": u.tokens_used} for u in users]

@router.post("/users/{user_id}/suspend")
async def suspend_user(
    user_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_superuser)
):
    result = await db.execute(select(User).filter(User.id == user_id))
    user = result.scalar_one_or_none()
    if not user:
        raise HTTPException(status_code=404, detail="User not found")
        
    user.is_active = not user.is_active
    await db.commit()
    return {"message": "User status updated", "is_active": user.is_active}

@router.get("/prompts")
async def get_prompts(current_user: User = Depends(get_current_superuser)):
    return PromptManager.get_all_prompts()

@router.put("/prompts")
async def update_prompt(
    request: PromptUpdateRequest,
    current_user: User = Depends(get_current_superuser)
):
    PromptManager.update_prompt(request.feature, request.version, request.text)
    return {"message": "Prompt updated successfully"}

@router.post("/announcements")
async def broadcast_announcement(
    message: str,
    current_user: User = Depends(get_current_superuser)
):
    # MVP: Just log the announcement. In production, push to FCM/APNs.
    logging.getLogger("uvicorn.error").info(f"BROADCAST ANNOUNCEMENT: {message}")
    return {"message": "Announcement logged successfully"}
