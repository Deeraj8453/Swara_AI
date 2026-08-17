from typing import Any
from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.security import OAuth2PasswordRequestForm
from sqlalchemy.ext.asyncio import AsyncSession
from jose import jwt, JWTError
from pydantic import ValidationError
from fastapi_limiter.depends import RateLimiter

from src.core.config import settings
from src.core.security import create_tokens, ALGORITHM
from src.db.session import get_db
from src.schemas.token import Token, TokenPayload
from src.services import user as crud_user
from src.core.redis_client import redis_client
from src.api.deps import get_current_user

router = APIRouter()

@router.post("/login/access-token", response_model=Token, dependencies=[Depends(RateLimiter(times=5, seconds=60))])
async def login_access_token(
    db: AsyncSession = Depends(get_db), form_data: OAuth2PasswordRequestForm = Depends()
) -> Any:
    """
    OAuth2 compatible token login, get an access token for future requests
    """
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
    refresh_token: str, db: AsyncSession = Depends(get_db)
) -> Any:
    """
    Refresh access token using refresh token
    """
    try:
        payload = jwt.decode(
            refresh_token, settings.SECRET_KEY, algorithms=[ALGORITHM]
        )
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
        
    # Check blocklist
    if await redis_client.is_blocklisted(token_data.jti):
        raise HTTPException(status_code=401, detail="Token revoked")
        
    user = await crud_user.get_by_email(db, email=token_data.sub)
    if not user or not user.is_active:
        raise HTTPException(status_code=404, detail="User not found or inactive")
        
    # Revoke old refresh token (rotate)
    if token_data.exp:
        await redis_client.add_to_blocklist(token_data.jti, token_data.exp)
        
    # Issue new tokens
    new_access_token, new_refresh_token = create_tokens(subject=user.email)
    
    return {
        "access_token": new_access_token,
        "refresh_token": new_refresh_token,
        "token_type": "bearer",
    }

@router.post("/logout")
async def logout(
    token: str,
    refresh_token: str = None
) -> Any:
    """
    Logout by revoking the access and (optional) refresh token
    """
    # Revoke access token
    try:
        payload = jwt.decode(token, settings.SECRET_KEY, algorithms=[ALGORITHM])
        token_data = TokenPayload(**payload)
        if token_data.jti and token_data.exp:
            await redis_client.add_to_blocklist(token_data.jti, token_data.exp)
    except (JWTError, ValidationError):
        pass # If it's already invalid, we don't care
        
    # Revoke refresh token
    if refresh_token:
        try:
            ref_payload = jwt.decode(refresh_token, settings.SECRET_KEY, algorithms=[ALGORITHM])
            ref_data = TokenPayload(**ref_payload)
            if ref_data.jti and ref_data.exp:
                await redis_client.add_to_blocklist(ref_data.jti, ref_data.exp)
        except (JWTError, ValidationError):
            pass
            
    return {"message": "Successfully logged out"}
