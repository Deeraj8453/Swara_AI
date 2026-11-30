import uuid
from sqlalchemy import Column, String, Boolean, DateTime, Integer
from sqlalchemy.sql import func
from src.db.base_class import Base
from src.db.types import GUID


class User(Base):
    __tablename__ = "users"  # type: ignore

    id = Column(GUID, primary_key=True, default=uuid.uuid4, index=True)
    email = Column(String(255), unique=True, index=True, nullable=False)
    hashed_password = Column(String(255), nullable=False)
    full_name = Column(String(255))
    preferred_language = Column(String(16), nullable=False, default="en-US", server_default="en-US")
    timezone = Column(String(64), nullable=False, default="Asia/Kolkata", server_default="Asia/Kolkata")
    is_active = Column(Boolean(), default=True)
    is_superuser = Column(Boolean(), default=False)
    api_key = Column(String(255), nullable=True)
    tokens_used = Column(Integer, default=0)
    created_at = Column(DateTime(timezone=True), server_default=func.now())
    updated_at = Column(DateTime(timezone=True), onupdate=func.now())
