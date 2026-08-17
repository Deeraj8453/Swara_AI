import uuid
from datetime import datetime, timedelta, timezone
from typing import Any, Union, Tuple
from jose import jwt
from passlib.context import CryptContext
from src.core.config import settings

pwd_context = CryptContext(schemes=["bcrypt"], deprecated="auto")
ALGORITHM = "HS256"

def create_tokens(
    subject: Union[str, Any]
) -> Tuple[str, str]:
    # Access Token
    acc_expire = datetime.now(timezone.utc) + timedelta(minutes=settings.ACCESS_TOKEN_EXPIRE_MINUTES)
    acc_jti = str(uuid.uuid4())
    acc_to_encode = {"exp": acc_expire, "sub": str(subject), "jti": acc_jti, "type": "access"}
    access_token = jwt.encode(acc_to_encode, settings.SECRET_KEY, algorithm=ALGORITHM)

    # Refresh Token
    ref_expire = datetime.now(timezone.utc) + timedelta(minutes=settings.REFRESH_TOKEN_EXPIRE_MINUTES)
    ref_jti = str(uuid.uuid4())
    ref_to_encode = {"exp": ref_expire, "sub": str(subject), "jti": ref_jti, "type": "refresh"}
    refresh_token = jwt.encode(ref_to_encode, settings.SECRET_KEY, algorithm=ALGORITHM)

    return access_token, refresh_token

def decode_token(token: str) -> dict:
    return jwt.decode(token, settings.SECRET_KEY, algorithms=[ALGORITHM])

def verify_password(plain_password: str, hashed_password: str) -> bool:
    return pwd_context.verify(plain_password, hashed_password)

def get_password_hash(password: str) -> str:
    return pwd_context.hash(password)
