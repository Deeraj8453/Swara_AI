import uuid
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from src.api.deps import get_db, get_current_user
from src.models.user import User
from src.models.productivity import Note, Todo
from src.schemas.productivity import NoteCreate, NoteResponse, TodoCreate, TodoResponse

router = APIRouter()

@router.post("/notes", response_model=NoteResponse)
async def create_note(
    note_in: NoteCreate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
):
    note = Note(
        id=str(uuid.uuid4()),
        user_id=current_user.id,
        title=note_in.title,
        content=note_in.content
    )
    db.add(note)
    await db.commit()
    await db.refresh(note)
    return note

@router.get("/notes", response_model=list[NoteResponse])
async def read_notes(
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
):
    result = await db.execute(select(Note).where(Note.user_id == current_user.id))
    return result.scalars().all()

@router.post("/todos", response_model=TodoResponse)
async def create_todo(
    todo_in: TodoCreate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
):
    todo = Todo(
        id=str(uuid.uuid4()),
        user_id=current_user.id,
        task=todo_in.task
    )
    db.add(todo)
    await db.commit()
    await db.refresh(todo)
    return todo

@router.get("/todos", response_model=list[TodoResponse])
async def read_todos(
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user)
):
    result = await db.execute(select(Todo).where(Todo.user_id == current_user.id))
    return result.scalars().all()
