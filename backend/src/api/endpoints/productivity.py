import uuid
from datetime import datetime, timezone
from typing import Optional
from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import or_

from src.api.deps import get_db, get_current_user
from src.models.user import User
from src.models.productivity import Note, Todo, Reminder
from src.schemas.productivity import (
    NoteCreate,
    NoteUpdate,
    NoteResponse,
    TodoCreate,
    TodoUpdate,
    TodoResponse,
    ReminderCreate,
    ReminderUpdate,
    ReminderResponse,
)

router = APIRouter()


# ── Notes ─────────────────────────────────────────────────────────────────────

@router.post("/notes", response_model=NoteResponse)
async def create_note(
    note_in: NoteCreate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    note = Note(
        id=str(uuid.uuid4()),
        user_id=current_user.id,
        title=note_in.title.strip(),
        content=note_in.content.strip(),
        is_pinned=note_in.is_pinned,
        tags=note_in.tags,
        language=note_in.language,
    )
    db.add(note)
    await db.commit()
    await db.refresh(note)
    return note


@router.get("/notes", response_model=list[NoteResponse])
async def read_notes(
    q: Optional[str] = Query(default=None),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    stmt = select(Note).where(Note.user_id == current_user.id)
    if q and q.strip():
        pattern = f"%{q.strip()}%"
        stmt = stmt.where(or_(Note.title.ilike(pattern), Note.content.ilike(pattern)))
    stmt = stmt.order_by(Note.is_pinned.desc(), Note.updated_at.desc())
    result = await db.execute(stmt)
    return result.scalars().all()


@router.get("/notes/search", response_model=list[NoteResponse])
async def search_notes(
    query: str = Query(..., min_length=1),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    pattern = f"%{query.strip()}%"
    stmt = (
        select(Note)
        .where(
            Note.user_id == current_user.id,
            or_(Note.title.ilike(pattern), Note.content.ilike(pattern)),
        )
        .order_by(Note.is_pinned.desc(), Note.updated_at.desc())
    )
    result = await db.execute(stmt)
    return result.scalars().all()


@router.patch("/notes/{note_id}", response_model=NoteResponse)
async def update_note(
    note_id: str,
    note_in: NoteUpdate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    result = await db.execute(
        select(Note).where(Note.id == note_id, Note.user_id == current_user.id)
    )
    note = result.scalar_one_or_none()
    if not note:
        raise HTTPException(status_code=404, detail="Note not found")

    if note_in.title is not None:
        note.title = note_in.title.strip()
    if note_in.content is not None:
        note.content = note_in.content.strip()
    if note_in.is_pinned is not None:
        note.is_pinned = note_in.is_pinned
    if note_in.tags is not None:
        note.tags = note_in.tags
    note.updated_at = datetime.now(timezone.utc)

    await db.commit()
    await db.refresh(note)
    return note


@router.delete("/notes/{note_id}", status_code=status.HTTP_200_OK)
async def delete_note(
    note_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    result = await db.execute(
        select(Note).where(Note.id == note_id, Note.user_id == current_user.id)
    )
    note = result.scalar_one_or_none()
    if not note:
        raise HTTPException(status_code=404, detail="Note not found")
    await db.delete(note)
    await db.commit()
    return {"message": "Note deleted"}


# ── Tasks (Todos) ─────────────────────────────────────────────────────────────

@router.post("/todos", response_model=TodoResponse)
async def create_todo(
    todo_in: TodoCreate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    todo = Todo(
        id=str(uuid.uuid4()),
        user_id=current_user.id,
        task=todo_in.task.strip(),
        description=todo_in.description,
        priority=todo_in.priority,
        due_at=todo_in.due_at,
        language=todo_in.language,
    )
    db.add(todo)
    await db.commit()
    await db.refresh(todo)
    return todo


@router.get("/todos", response_model=list[TodoResponse])
async def read_todos(
    completed: Optional[bool] = Query(default=None),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    stmt = select(Todo).where(Todo.user_id == current_user.id)
    if completed is not None:
        stmt = stmt.where(Todo.is_completed == completed)
    stmt = stmt.order_by(Todo.is_completed.asc(), Todo.priority.desc(), Todo.created_at.desc())
    result = await db.execute(stmt)
    return result.scalars().all()


@router.patch("/todos/{todo_id}", response_model=TodoResponse)
async def update_todo(
    todo_id: str,
    todo_in: TodoUpdate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    result = await db.execute(
        select(Todo).where(Todo.id == todo_id, Todo.user_id == current_user.id)
    )
    todo = result.scalar_one_or_none()
    if not todo:
        raise HTTPException(status_code=404, detail="Task not found")

    now = datetime.now(timezone.utc)
    if todo_in.task is not None:
        todo.task = todo_in.task.strip()
    if todo_in.description is not None:
        todo.description = todo_in.description
    if todo_in.priority is not None:
        todo.priority = todo_in.priority
    if todo_in.due_at is not None:
        todo.due_at = todo_in.due_at
    if todo_in.is_completed is not None:
        todo.is_completed = todo_in.is_completed
        todo.completed_at = now if todo_in.is_completed else None
    todo.updated_at = now

    await db.commit()
    await db.refresh(todo)
    return todo


@router.delete("/todos/{todo_id}", status_code=status.HTTP_200_OK)
async def delete_todo(
    todo_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    result = await db.execute(
        select(Todo).where(Todo.id == todo_id, Todo.user_id == current_user.id)
    )
    todo = result.scalar_one_or_none()
    if not todo:
        raise HTTPException(status_code=404, detail="Task not found")
    await db.delete(todo)
    await db.commit()
    return {"message": "Task deleted"}


# ── Reminders ─────────────────────────────────────────────────────────────────

@router.post("/reminders", response_model=ReminderResponse, status_code=status.HTTP_201_CREATED)
async def create_reminder(
    reminder_in: ReminderCreate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    # Prevent duplicate reminders when retried with the same idempotency_key
    if reminder_in.idempotency_key:
        existing_res = await db.execute(
            select(Reminder).where(
                Reminder.user_id == current_user.id,
                Reminder.idempotency_key == reminder_in.idempotency_key,
            )
        )
        existing = existing_res.scalar_one_or_none()
        if existing:
            return existing

    title = reminder_in.title.strip()
    message = (reminder_in.message or title).strip()
    reminder = Reminder(
        id=str(uuid.uuid4()),
        user_id=current_user.id,
        title=title,
        message=message,
        trigger_at=reminder_in.trigger_at,
        timezone=reminder_in.timezone,
        status="PENDING",
        is_completed=False,
        language=reminder_in.language,
        idempotency_key=reminder_in.idempotency_key,
    )
    db.add(reminder)
    await db.commit()
    await db.refresh(reminder)
    return reminder


@router.get("/reminders", response_model=list[ReminderResponse])
async def read_reminders(
    status_filter: Optional[str] = Query(default=None, alias="status"),
    upcoming_only: bool = Query(default=False),
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    now = datetime.now(timezone.utc)
    stmt = select(Reminder).where(Reminder.user_id == current_user.id)
    result = await db.execute(stmt.order_by(Reminder.trigger_at.asc()))
    reminders = result.scalars().all()

    # Transition overdue PENDING reminders to MISSED automatically on read
    changed = False
    for r in reminders:
        trig = r.trigger_at
        if trig.tzinfo is None:
            trig = trig.replace(tzinfo=timezone.utc)
        if r.status == "PENDING" and not r.is_completed and trig < now:
            r.status = "MISSED"
            r.updated_at = now
            changed = True

    if changed:
        await db.commit()

    filtered = reminders
    if status_filter:
        normalized = status_filter.strip().upper()
        filtered = [r for r in filtered if r.status == normalized]
    if upcoming_only:
        filtered = [
            r for r in filtered
            if r.status == "PENDING"
            and (r.trigger_at if r.trigger_at.tzinfo else r.trigger_at.replace(tzinfo=timezone.utc)) >= now
        ]
    return filtered


@router.patch("/reminders/{reminder_id}", response_model=ReminderResponse)
async def update_reminder(
    reminder_id: str,
    reminder_in: ReminderUpdate,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    result = await db.execute(
        select(Reminder).where(
            Reminder.id == reminder_id,
            Reminder.user_id == current_user.id,
        )
    )
    reminder = result.scalar_one_or_none()
    if not reminder:
        raise HTTPException(status_code=404, detail="Reminder not found")

    now = datetime.now(timezone.utc)
    if reminder_in.title is not None:
        reminder.title = reminder_in.title.strip()
        if reminder_in.message is None:
            reminder.message = reminder.title
    if reminder_in.message is not None:
        reminder.message = reminder_in.message.strip()
    if reminder_in.trigger_at is not None:
        reminder.trigger_at = reminder_in.trigger_at
        if reminder.status in ("MISSED", "CANCELLED") and reminder_in.status is None:
            reminder.status = "PENDING"
            reminder.is_completed = False
    if reminder_in.timezone is not None:
        reminder.timezone = reminder_in.timezone
    if reminder_in.is_completed is not None:
        reminder.is_completed = reminder_in.is_completed
        if reminder_in.is_completed and reminder_in.status is None:
            reminder.status = "COMPLETED"
    if reminder_in.status is not None:
        reminder.status = reminder_in.status
        if reminder_in.status == "COMPLETED":
            reminder.is_completed = True
        elif reminder_in.status == "PENDING":
            reminder.is_completed = False
    reminder.updated_at = now

    await db.commit()
    await db.refresh(reminder)
    return reminder


@router.delete("/reminders/{reminder_id}", status_code=status.HTTP_200_OK)
async def delete_reminder(
    reminder_id: str,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    result = await db.execute(
        select(Reminder).where(
            Reminder.id == reminder_id,
            Reminder.user_id == current_user.id,
        )
    )
    reminder = result.scalar_one_or_none()
    if not reminder:
        raise HTTPException(status_code=404, detail="Reminder not found")
    await db.delete(reminder)
    await db.commit()
    return {"message": "Reminder deleted"}
