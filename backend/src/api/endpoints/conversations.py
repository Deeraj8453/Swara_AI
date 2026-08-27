"""
Conversation REST endpoints.

Provides CRUD operations for conversations and message history retrieval.
All endpoints require authentication via Bearer token.
"""
import logging
from typing import Any, List, Optional
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query, status
from pydantic import BaseModel, ConfigDict
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import func, delete
from datetime import datetime

from src.api.deps import get_current_active_user, get_db
from src.models.conversation import Conversation, Message
from src.models.user import User

router = APIRouter()
logger = logging.getLogger("swara.api.conversations")


# ── Schemas ───────────────────────────────────────────────────────────────────

class MessageOut(BaseModel):
    id: UUID
    role: str
    content: str
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


class ConversationOut(BaseModel):
    id: UUID
    title: Optional[str]
    summary: Optional[str]
    created_at: datetime
    updated_at: Optional[datetime]
    message_count: int = 0

    model_config = ConfigDict(from_attributes=True)


class ConversationCreate(BaseModel):
    title: Optional[str] = "New Conversation"


class ConversationListResponse(BaseModel):
    items: List[ConversationOut]
    total: int
    page: int
    page_size: int


class MessageListResponse(BaseModel):
    items: List[MessageOut]
    total: int
    conversation_id: UUID


# ── Endpoints ─────────────────────────────────────────────────────────────────

@router.get("/", response_model=ConversationListResponse)
async def list_conversations(
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    List all conversations for the authenticated user, paginated.
    Returns newest conversations first.
    """
    offset = (page - 1) * page_size

    # Total count
    count_result = await db.execute(
        select(func.count(Conversation.id))
        .filter(Conversation.user_id == current_user.id)
    )
    total = count_result.scalar_one()

    # Paginated conversations
    result = await db.execute(
        select(Conversation)
        .filter(Conversation.user_id == current_user.id)
        .order_by(Conversation.updated_at.desc().nullslast(), Conversation.created_at.desc())
        .offset(offset)
        .limit(page_size)
    )
    conversations = result.scalars().all()

    # Enrich with message counts
    items = []
    for conv in conversations:
        count_result = await db.execute(
            select(func.count(Message.id))
            .filter(Message.conversation_id == conv.id)
        )
        msg_count = count_result.scalar_one()
        items.append(ConversationOut(
            id=conv.id,
            title=conv.title,
            summary=conv.summary,
            created_at=conv.created_at,
            updated_at=conv.updated_at,
            message_count=msg_count,
        ))

    logger.info(f"Listed {len(items)} conversations for user {current_user.id}")
    return ConversationListResponse(
        items=items,
        total=total,
        page=page,
        page_size=page_size,
    )


@router.post("/", response_model=ConversationOut, status_code=status.HTTP_201_CREATED)
async def create_conversation(
    body: ConversationCreate,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Explicitly create a new conversation.
    The WebSocket endpoint also auto-creates conversations, but this
    endpoint allows clients to create one before the first message.
    """
    conv = Conversation(
        user_id=current_user.id,
        title=body.title or "New Conversation",
    )
    db.add(conv)
    await db.commit()
    await db.refresh(conv)

    logger.info(f"Created conversation {conv.id} for user {current_user.id}")
    return ConversationOut(
        id=conv.id,
        title=conv.title,
        summary=conv.summary,
        created_at=conv.created_at,
        updated_at=conv.updated_at,
        message_count=0,
    )


@router.get("/{conversation_id}", response_model=ConversationOut)
async def get_conversation(
    conversation_id: UUID,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Get a single conversation by ID.
    Returns 404 if the conversation does not belong to the current user.
    """
    result = await db.execute(
        select(Conversation).filter(
            Conversation.id == conversation_id,
            Conversation.user_id == current_user.id,
        )
    )
    conv = result.scalar_one_or_none()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation not found")

    count_result = await db.execute(
        select(func.count(Message.id)).filter(Message.conversation_id == conv.id)
    )
    msg_count = count_result.scalar_one()

    return ConversationOut(
        id=conv.id,
        title=conv.title,
        summary=conv.summary,
        created_at=conv.created_at,
        updated_at=conv.updated_at,
        message_count=msg_count,
    )


@router.get("/{conversation_id}/messages", response_model=MessageListResponse)
async def get_messages(
    conversation_id: UUID,
    limit: int = Query(default=50, ge=1, le=200),
    before_id: Optional[UUID] = Query(default=None, description="Cursor: return messages older than this message ID"),
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """
    Get messages for a conversation (newest-first cursor pagination).
    Supports cursor-based pagination via `before_id` for efficient history loading.
    Only returns messages for conversations owned by the current user.
    """
    # Verify ownership
    result = await db.execute(
        select(Conversation).filter(
            Conversation.id == conversation_id,
            Conversation.user_id == current_user.id,
        )
    )
    conv = result.scalar_one_or_none()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation not found")

    # Total message count
    count_result = await db.execute(
        select(func.count(Message.id)).filter(Message.conversation_id == conversation_id)
    )
    total = count_result.scalar_one()

    # Build query
    query = (
        select(Message)
        .filter(Message.conversation_id == conversation_id)
        .order_by(Message.created_at.asc())
        .limit(limit)
    )

    # Apply cursor if provided
    if before_id is not None:
        cursor_result = await db.execute(
            select(Message.created_at).filter(Message.id == before_id)
        )
        cursor_ts = cursor_result.scalar_one_or_none()
        if cursor_ts:
            query = (
                select(Message)
                .filter(
                    Message.conversation_id == conversation_id,
                    Message.created_at < cursor_ts,
                )
                .order_by(Message.created_at.asc())
                .limit(limit)
            )

    msg_result = await db.execute(query)
    messages = msg_result.scalars().all()

    return MessageListResponse(
        items=[MessageOut.model_validate(m) for m in messages],
        total=total,
        conversation_id=conversation_id,
    )


@router.delete("/{conversation_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_conversation(
    conversation_id: UUID,
    current_user: User = Depends(get_current_active_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    """
    Delete a conversation and all its messages.
    Returns 404 if the conversation does not belong to the current user.
    """
    result = await db.execute(
        select(Conversation).filter(
            Conversation.id == conversation_id,
            Conversation.user_id == current_user.id,
        )
    )
    conv = result.scalar_one_or_none()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation not found")

    # Cascade delete messages then conversation
    await db.execute(delete(Message).filter(Message.conversation_id == conversation_id))
    await db.delete(conv)
    await db.commit()

    logger.info(f"Deleted conversation {conversation_id} for user {current_user.id}")
