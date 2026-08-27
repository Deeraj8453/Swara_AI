from typing import Any, List
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from pydantic import BaseModel
import uuid
from datetime import datetime

from src.api.deps import get_current_user
from src.db.session import get_db
from src.models.user import User
from src.ai.memory_manager import MemoryManager

router = APIRouter()

class MemoryCreate(BaseModel):
    content: str
    memory_type: str = "SEMANTIC"
    importance_score: int = 1

class MemoryResponse(BaseModel):
    id: uuid.UUID
    type: str
    content: str
    summary: str | None = None
    importance_score: int
    created_at: datetime
    updated_at: datetime | None = None

    class Config:
        from_attributes = True

@router.post("/", response_model=MemoryResponse)
async def create_memory(
    *,
    db: AsyncSession = Depends(get_db),
    memory_in: MemoryCreate,
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Create new memory for the current user.
    """
    manager = MemoryManager(db, str(current_user.id))
    memory = await manager.add_memory(
        content=memory_in.content,
        memory_type=memory_in.memory_type,
        importance_score=memory_in.importance_score
    )
    return memory

@router.get("/", response_model=List[MemoryResponse])
async def get_memories(
    limit: int = 100,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Retrieve memories for current user.
    """
    manager = MemoryManager(db, str(current_user.id))
    memories = await manager.get_memories(limit=limit)
    return memories

@router.delete("/all")
async def delete_all_memories(
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Soft-delete all memories for current user.
    """
    manager = MemoryManager(db, str(current_user.id))
    count = await manager.delete_all_memories()
    return {"message": f"Successfully deleted {count} memories."}

@router.delete("/{memory_id}")
async def delete_memory(
    memory_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Soft-delete a specific memory for current user.
    """
    manager = MemoryManager(db, str(current_user.id))
    success = await manager.delete_memory(memory_id)
    if not success:
        raise HTTPException(status_code=404, detail="Memory not found")
    return {"message": "Memory deleted successfully"}
