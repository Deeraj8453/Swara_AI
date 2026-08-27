import uuid
from sqlalchemy import Column, String, Boolean, DateTime, Integer, Text, ForeignKey, JSON
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.sql import func
from sqlalchemy.orm import relationship
from src.db.base_class import Base

class Memory(Base):
    __tablename__ = "memories" # type: ignore

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4, index=True)
    user_id = Column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False, index=True)
    type = Column(String(50), nullable=False, default="SEMANTIC") # WORKING, SEMANTIC, PREFERENCE, TASK, DAILY
    content = Column(Text, nullable=False)
    summary = Column(Text, nullable=True)
    embedding = Column(JSON, nullable=True) # Store array of floats
    importance_score = Column(Integer, default=0)
    is_deleted = Column(Boolean, default=False)
    created_at = Column(DateTime(timezone=True), server_default=func.now())
    updated_at = Column(DateTime(timezone=True), onupdate=func.now())

    user = relationship("User", backref="memories")
