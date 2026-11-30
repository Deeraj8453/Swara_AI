from typing import Any, Optional
from fastapi import APIRouter, Body, Depends, HTTPException, Query, status
from fastapi.security import OAuth2PasswordRequestForm
from sqlalchemy.ext.asyncio import AsyncSession
from jose import jwt, JWTError
from pydantic import BaseModel, ValidationError

from src.core.config import settings
from src.core.security import create_tokens, ALGORITHM
from src.db.session import get_db
from src.schemas.token import Token, TokenPayload
from src.services import user as crud_user
from src.core.redis_client import redis_client
from src.api.deps import get_current_user, reusable_oauth2
from src.models.user import User

router = APIRouter()


class RefreshTokenRequest(BaseModel):
    refresh_token: str


class LogoutRequest(BaseModel):
    refresh_token: str | None = None


@router.post("/login/access-token", response_model=Token)
async def login_access_token(
    db: AsyncSession = Depends(get_db),
    form_data: OAuth2PasswordRequestForm = Depends(),
) -> Any:
    """OAuth2 compatible token login, get access and refresh tokens."""
    user = await crud_user.authenticate(
        db, email=form_data.username, password=form_data.password
    )
    if not user:
        raise HTTPException(status_code=400, detail="Incorrect email or password")
    elif not user.is_active:
        raise HTTPException(status_code=400, detail="Inactive user")

    access_token, refresh_token = create_tokens(subject=user.email)
    return {
        "access_token": access_token,
        "refresh_token": refresh_token,
        "token_type": "bearer",
    }


@router.post("/refresh", response_model=Token)
async def refresh_token(
    refresh_token: Optional[str] = Query(default=None),
    body: Optional[RefreshTokenRequest] = Body(default=None),
    db: AsyncSession = Depends(get_db),
) -> Any:
    """Refresh access token using refresh token (supports JSON body or query parameter)."""
    token_str = (body.refresh_token if body else None) or refresh_token
    if not token_str:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="refresh_token is required",
        )

    try:
        payload = jwt.decode(token_str, settings.SECRET_KEY, algorithms=[ALGORITHM])
        token_data = TokenPayload(**payload)
    except (JWTError, ValidationError):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Could not validate credentials",
        )

    if token_data.type != "refresh":
        raise HTTPException(status_code=400, detail="Invalid token type")

    if not token_data.sub or not token_data.jti:
        raise HTTPException(status_code=400, detail="Token payload invalid")

    if await redis_client.is_blocklisted(token_data.jti):
        raise HTTPException(status_code=401, detail="Token revoked")

    user = await crud_user.get_by_email(db, email=token_data.sub)
    if not user or not user.is_active:
        raise HTTPException(status_code=404, detail="User not found or inactive")

    if token_data.exp:
        await redis_client.add_to_blocklist(token_data.jti, token_data.exp)

    new_access_token, new_refresh_token = create_tokens(subject=user.email)
    return {
        "access_token": new_access_token,
        "refresh_token": new_refresh_token,
        "token_type": "bearer",
    }


@router.post("/logout", status_code=status.HTTP_200_OK)
async def logout(
    body: LogoutRequest = Body(default_factory=LogoutRequest),
    current_user: User = Depends(get_current_user),
    token: str = Depends(reusable_oauth2),
) -> Any:
    """Revoke access token and optional refresh token."""
    try:
        payload = jwt.decode(token, settings.SECRET_KEY, algorithms=[ALGORITHM])
        token_data = TokenPayload(**payload)
        if token_data.jti and token_data.exp:
            await redis_client.add_to_blocklist(token_data.jti, token_data.exp)
    except (JWTError, ValidationError):
        pass

    if body and body.refresh_token:
        try:
            ref_payload = jwt.decode(body.refresh_token, settings.SECRET_KEY, algorithms=[ALGORITHM])
            ref_data = TokenPayload(**ref_payload)
            if ref_data.jti and ref_data.exp:
                await redis_client.add_to_blocklist(ref_data.jti, ref_data.exp)
        except (JWTError, ValidationError):
            pass

    return {"message": "Successfully logged out"}


@router.post("/demo-session", response_model=Token)
async def create_demo_session(db: AsyncSession = Depends(get_db)) -> Any:
    """
    Create or reuse an isolated evaluator account for one-command Docker evaluation.
    Disabled outside demo mode (returns 403 in production).
    """
    if not settings.is_demo_mode:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Instant demo session is disabled in production mode.",
        )

    demo_email = "evaluator@example.com"
    user = await crud_user.get_by_email(db, email=demo_email)
    if not user:
        import secrets
        from src.schemas.user import UserCreate

        user = await crud_user.create(
            db,
            obj_in=UserCreate(
                email=demo_email,
                password=secrets.token_urlsafe(24),
                full_name="Swara Demo Evaluator",
                preferred_language="en-US",
                timezone="Asia/Kolkata",
            ),
        )

    access_token, refresh_token = create_tokens(subject=user.email)
    return {
        "access_token": access_token,
        "refresh_token": refresh_token,
        "token_type": "bearer",
    }
