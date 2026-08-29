from typing import Any, List, Optional
from fastapi import APIRouter, Depends, HTTPException, status, Query
from sqlalchemy.ext.asyncio import AsyncSession
from pydantic import BaseModel, Field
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
    importance_score: int = Field(default=5, ge=1, le=10)
    confidence: float = Field(default=1.0, ge=0.0, le=1.0)
    source: str = "USER_STATED"
    keywords: List[str] = []
    expires_in_days: Optional[int] = None
    summary: Optional[str] = None

class MemoryUpdate(BaseModel):
    content: Optional[str] = None
    summary: Optional[str] = None
    importance_score: Optional[int] = Field(default=None, ge=1, le=10)
    confidence: Optional[float] = Field(default=None, ge=0.0, le=1.0)
    keywords: Optional[List[str]] = None
    expires_in_days: Optional[int] = None
    version: int

class MemorySearchRequest(BaseModel):
    query: str
    top_k: int = Field(default=10, ge=1, le=50)
    memory_type: Optional[str] = None
    min_similarity: float = Field(default=0.0, ge=0.0, le=1.0)

class MemoryResponse(BaseModel):
    id: uuid.UUID
    type: str
    content: str
    summary: Optional[str] = None
    importance_score: int
    confidence: float
    source: str
    keywords: List[str] = []
    status: str
    version: int
    expires_at: Optional[datetime] = None
    last_accessed_at: Optional[datetime] = None
    access_count: int
    created_at: datetime
    updated_at: Optional[datetime] = None

    class Config:
        from_attributes = True

class MemorySearchResponse(BaseModel):
    memory: MemoryResponse
    similarity: float

class MemorySearchResult(BaseModel):
    memories: List[MemoryResponse]
    total_count: int
    page: int
    page_size: int

class MemoryStatsResponse(BaseModel):
    total_memories: int
    by_type: dict
    by_sensitivity: dict
    oldest_memory: Optional[str] = None
    newest_memory: Optional[str] = None

class MemoryRestoreResponse(BaseModel):
    message: str
    memory: MemoryResponse

class DeleteAllResponse(BaseModel):
    message: str
    count: int

def _memory_to_response(memory: Any) -> MemoryResponse:
    """Convert SQLAlchemy Memory to MemoryResponse."""
    return MemoryResponse(
        id=memory.id,
        type=memory.type,
        content=memory.content,
        summary=memory.summary,
        importance_score=memory.importance_score,
        confidence=float(memory.confidence) if memory.confidence else 1.0,
        source=memory.source,
        keywords=memory.keywords or [],
        status=memory.status,
        version=memory.version,
        expires_at=memory.expires_at,
        last_accessed_at=memory.last_accessed_at,
        access_count=memory.access_count,
        created_at=memory.created_at,
        updated_at=memory.updated_at
    )

@router.post("/", response_model=MemoryResponse, status_code=status.HTTP_201_CREATED)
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
    expires_at = None
    if memory_in.expires_in_days:
        from datetime import datetime, timedelta, timezone
        expires_at = datetime.now(timezone.utc) + timedelta(days=memory_in.expires_in_days)
    
    memory = await manager.add_memory(
        content=memory_in.content,
        memory_type=memory_in.memory_type,
        importance_score=memory_in.importance_score,
        confidence=memory_in.confidence,
        source=memory_in.source,
        keywords=memory_in.keywords,
        expires_at=expires_at,
        summary=memory_in.summary
    )
    return _memory_to_response(memory)

@router.get("/", response_model=MemorySearchResult)
async def get_memories(
    limit: int = Query(default=100, ge=1, le=500),
    page: int = Query(default=1, ge=1),
    type: Optional[str] = Query(default=None),
    status: Optional[str] = Query(default=None),
    sensitivity: Optional[str] = Query(default=None),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Retrieve memories for current user with pagination and filtering.
    """
    manager = MemoryManager(db, str(current_user.id))
    memories = await manager.get_memories(
        limit=limit,
        page=page,
        memory_type=type,
        status=status
    )
    total = await manager.get_total_count(memory_type=type, status=status)
    return MemorySearchResult(
        memories=[_memory_to_response(m) for m in memories],
        total_count=total,
        page=page,
        page_size=limit
    )

@router.get("/search", response_model=List[MemorySearchResponse])
async def search_memories(
    query: str = Query(..., min_length=1),
    top_k: int = Query(default=10, ge=1, le=50),
    memory_type: Optional[str] = Query(default=None),
    min_similarity: float = Query(default=0.0, ge=0.0, le=1.0),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Semantic search over user's memories.
    """
    manager = MemoryManager(db, str(current_user.id))
    results = await manager.search_memories(
        query=query,
        top_k=top_k,
        memory_type=memory_type,
        min_similarity=min_similarity
    )
    return [
        MemorySearchResponse(memory=_memory_to_response(mem), similarity=score)
        for score, mem in results
    ]

@router.get("/stats", response_model=MemoryStatsResponse)
async def get_memory_stats(
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Get memory statistics for current user.
    """
    manager = MemoryManager(db, str(current_user.id))
    return await manager.get_stats()

@router.get("/{memory_id}", response_model=MemoryResponse)
async def get_memory(
    memory_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Get a single memory by ID.
    """
    manager = MemoryManager(db, str(current_user.id))
    memory = await manager.get_memory(memory_id)
    if not memory:
        raise HTTPException(status_code=404, detail="Memory not found")
    await manager.increment_access_count(memory_id)
    return _memory_to_response(memory)

@router.patch("/{memory_id}", response_model=MemoryResponse)
async def update_memory(
    memory_id: str,
    memory_in: MemoryUpdate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Update a memory with optimistic locking.
    """
    manager = MemoryManager(db, str(current_user.id))
    expires_at = None
    if memory_in.expires_in_days is not None:
        if memory_in.expires_in_days > 0:
            from datetime import datetime, timedelta, timezone
            expires_at = datetime.now(timezone.utc) + timedelta(days=memory_in.expires_in_days)
        else:
            expires_at = None  # Remove expiration
    
    try:
        memory = await manager.update_memory(
            memory_id=memory_id,
            content=memory_in.content,
            summary=memory_in.summary,
            importance_score=memory_in.importance_score,
            confidence=memory_in.confidence,
            keywords=memory_in.keywords,
            expires_at=expires_at,
            expected_version=memory_in.version
        )
    except ValueError as e:
        raise HTTPException(status_code=409, detail=str(e))
    
    if not memory:
        raise HTTPException(status_code=404, detail="Memory not found or version mismatch")
    return _memory_to_response(memory)

@router.post("/{memory_id}/restore", response_model=MemoryRestoreResponse)
async def restore_memory(
    memory_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Restore a soft-deleted memory.
    """
    manager = MemoryManager(db, str(current_user.id))
    memory = await manager.restore_memory(memory_id)
    if not memory:
        raise HTTPException(status_code=404, detail="Memory not found or not deleted")
    return MemoryRestoreResponse(message="Memory restored successfully", memory=_memory_to_response(memory))

@router.delete("/all", response_model=DeleteAllResponse)
async def delete_all_memories(
    hard_delete: bool = Query(default=False),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Delete all memories for current user.
    """
    manager = MemoryManager(db, str(current_user.id))
    count = await manager.delete_all_memories(hard_delete=hard_delete)
    return DeleteAllResponse(message=f"Successfully deleted {count} memories.", count=count)

@router.delete("/{memory_id}")
async def delete_memory(
    memory_id: str,
    hard_delete: bool = Query(default=False),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
) -> Any:
    """
    Delete a specific memory for current user.
    """
    manager = MemoryManager(db, str(current_user.id))
    success = await manager.delete_memory(memory_id, hard_delete=hard_delete)
    if not success:
        raise HTTPException(status_code=404, detail="Memory not found")
    return {"message": "Memory deleted successfully"}
