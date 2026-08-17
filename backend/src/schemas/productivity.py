from pydantic import BaseModel, ConfigDict
from typing import Optional
from datetime import datetime

class NoteCreate(BaseModel):
    title: str
    content: str

class NoteResponse(NoteCreate):
    id: str
    created_at: datetime
    updated_at: datetime
    model_config = ConfigDict(from_attributes=True)

class TodoCreate(BaseModel):
    task: str

class TodoResponse(TodoCreate):
    id: str
    is_completed: bool
    created_at: datetime
    model_config = ConfigDict(from_attributes=True)
