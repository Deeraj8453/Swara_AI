from pydantic import BaseModel, ConfigDict, Field, field_validator
from typing import Optional, List, Literal
from datetime import datetime, timezone


# ── Notes ─────────────────────────────────────────────────────────────────────

class NoteCreate(BaseModel):
    title: str = Field(..., min_length=1, max_length=255)
    content: str = Field(..., min_length=1)
    is_pinned: bool = False
    tags: List[str] = Field(default_factory=list)
    language: str = "en-US"


class NoteUpdate(BaseModel):
    title: Optional[str] = Field(default=None, min_length=1, max_length=255)
    content: Optional[str] = Field(default=None, min_length=1)
    is_pinned: Optional[bool] = None
    tags: Optional[List[str]] = None


class NoteResponse(BaseModel):
    id: str
    title: str
    content: str
    is_pinned: bool = False
    tags: List[str] = Field(default_factory=list)
    language: str = "en-US"
    created_at: datetime
    updated_at: datetime
    model_config = ConfigDict(from_attributes=True)


# ── Tasks (Todos) ─────────────────────────────────────────────────────────────

class TodoCreate(BaseModel):
    task: str = Field(..., min_length=1, max_length=500)
    description: Optional[str] = None
    priority: int = Field(default=0, ge=0, le=2)
    due_at: Optional[datetime] = None
    language: str = "en-US"


class TodoUpdate(BaseModel):
    task: Optional[str] = Field(default=None, min_length=1, max_length=500)
    description: Optional[str] = None
    is_completed: Optional[bool] = None
    priority: Optional[int] = Field(default=None, ge=0, le=2)
    due_at: Optional[datetime] = None


class TodoResponse(BaseModel):
    id: str
    task: str
    description: Optional[str] = None
    is_completed: bool
    priority: int = 0
    due_at: Optional[datetime] = None
    completed_at: Optional[datetime] = None
    language: str = "en-US"
    created_at: datetime
    updated_at: Optional[datetime] = None
    model_config = ConfigDict(from_attributes=True)


# ── Reminders ─────────────────────────────────────────────────────────────────

class ReminderCreate(BaseModel):
    title: str = Field(..., min_length=1, max_length=255)
    message: Optional[str] = None
    trigger_at: datetime
    timezone: str = "Asia/Kolkata"
    language: str = "en-US"
    idempotency_key: Optional[str] = Field(default=None, max_length=128)

    @field_validator("trigger_at")
    @classmethod
    def ensure_tz_aware(cls, v: datetime) -> datetime:
        if v.tzinfo is None:
            return v.replace(tzinfo=timezone.utc)
        return v


class ReminderUpdate(BaseModel):
    title: Optional[str] = Field(default=None, min_length=1, max_length=255)
    message: Optional[str] = None
    trigger_at: Optional[datetime] = None
    timezone: Optional[str] = None
    status: Optional[Literal["PENDING", "COMPLETED", "MISSED", "CANCELLED"]] = None
    is_completed: Optional[bool] = None

    @field_validator("trigger_at")
    @classmethod
    def ensure_tz_aware(cls, v: Optional[datetime]) -> Optional[datetime]:
        if v is not None and v.tzinfo is None:
            return v.replace(tzinfo=timezone.utc)
        return v


class ReminderResponse(BaseModel):
    id: str
    title: str
    message: str
    trigger_at: datetime
    timezone: str
    status: str
    is_completed: bool
    language: str
    created_at: datetime
    updated_at: datetime
    model_config = ConfigDict(from_attributes=True)
