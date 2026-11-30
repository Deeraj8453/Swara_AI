from typing import Any
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession

from src.api.deps import get_current_active_user
from src.core.security import get_password_hash
from src.db.session import get_db
from src.models.user import User
from src.schemas.user import User as UserSchema, UserCreate, UserUpdate
from src.services import user as crud_user

router = APIRouter()


@router.post("/", response_model=UserSchema)
async def create_user(
    *,
    db: AsyncSession = Depends(get_db),
    user_in: UserCreate,
) -> Any:
    """Create new user."""
    user = await crud_user.get_by_email(db, email=user_in.email)
    if user:
        raise HTTPException(
            status_code=400,
            detail="The user with this email already exists in the system.",
        )
    user = await crud_user.create(db, obj_in=user_in)
    return user


@router.get("/me", response_model=UserSchema)
async def read_user_me(
    current_user: User = Depends(get_current_active_user),
) -> Any:
    """Get current authenticated user."""
    return current_user


@router.patch("/me", response_model=UserSchema)
async def update_user_me(
    *,
    db: AsyncSession = Depends(get_db),
    user_in: UserUpdate,
    current_user: User = Depends(get_current_active_user),
) -> Any:
    """Update current user's profile, preferred language, or timezone."""
    if user_in.full_name is not None:
        current_user.full_name = user_in.full_name
    if user_in.preferred_language is not None:
        current_user.preferred_language = user_in.preferred_language
    if user_in.timezone is not None:
        current_user.timezone = user_in.timezone
    if user_in.password:
        current_user.hashed_password = get_password_hash(user_in.password)

    db.add(current_user)
    await db.commit()
    await db.refresh(current_user)
    return current_user


@router.delete("/me", status_code=status.HTTP_200_OK)
async def delete_user_me(
    *,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_active_user),
) -> Any:
    """Delete the authenticated user account and all owned data."""
    await db.delete(current_user)
    await db.commit()
    return {"message": "Account and associated personal data deleted"}
