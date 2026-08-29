import uuid
from sqlalchemy import Column, String, Boolean, DateTime, Integer, Text, ForeignKey, JSON, Index
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.sql import func
from sqlalchemy.orm import relationship
from src.db.base_class import Base

class Memory(Base):
    __tablename__ = "memories" # type: ignore

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4, index=True)
    user_id = Column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False, index=True)
    type = Column(String(50), nullable=False, default="SEMANTIC") # WORKING, SEMANTIC, PREFERENCE, TASK, PROFILE, RELATIONSHIP, HEALTH, FINANCIAL
    content = Column(Text, nullable=False)
    summary = Column(Text, nullable=True)
    embedding = Column(JSON, nullable=True) # Store array of floats
    importance_score = Column(Integer, default=5)
    confidence = Column(String(10), default="1.0") # Store as string for precision
    source = Column(String(50), default="USER_STATED") # USER_STATED, AI_INFERRED, SYSTEM_IMPORTED
    keywords = Column(JSON, nullable=True, default=[])
    status = Column(String(20), default="ACTIVE", index=True) # ACTIVE, ARCHIVED, DELETED, SUPERSEDED, EXPIRED
    version = Column(Integer, default=1)
    expires_at = Column(DateTime(timezone=True), nullable=True, index=True)
    last_accessed_at = Column(DateTime(timezone=True), nullable=True)
    access_count = Column(Integer, default=0)
    is_deleted = Column(Boolean, default=False, index=True)
    created_at = Column(DateTime(timezone=True), server_default=func.now())
    updated_at = Column(DateTime(timezone=True), onupdate=func.now())

    user = relationship("User", backref="memories")

    # Composite indexes for common queries
    __table_args__ = (
        Index('ix_memories_user_id_status_deleted', 'user_id', 'status', 'is_deleted'),
        Index('ix_memories_user_id_type', 'user_id', 'type'),
        Index('ix_memories_user_id_expires', 'user_id', 'expires_at'),
    )

class Device(Base):
    __tablename__ = "devices" # type: ignore

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4, index=True)
    user_id = Column(UUID(as_uuid=True), ForeignKey("users.id"), nullable=False, index=True)
    device_id = Column(String(255), nullable=False, index=True) # Client-generated unique device identifier
    device_name = Column(String(255), nullable=True) # User-friendly name
    platform = Column(String(50), nullable=True) # android, ios, web
    app_version = Column(String(50), nullable=True)
    os_version = Column(String(50), nullable=True)
    is_trusted = Column(Boolean, default=True)
    is_revoked = Column(Boolean, default=False)
    last_seen_at = Column(DateTime(timezone=True), nullable=True)
    registered_at = Column(DateTime(timezone=True), server_default=func.now())
    revoked_at = Column(DateTime(timezone=True), nullable=True)

    user = relationship("User", backref="devices")

    __table_args__ = (
        Index('ix_devices_user_id_revoked', 'user_id', 'is_revoked'),
        Index('ix_devices_device_id', 'device_id', unique=True),
    )
