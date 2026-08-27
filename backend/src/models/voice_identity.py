import uuid
from sqlalchemy import Column, String, Integer, DateTime, ForeignKey, LargeBinary, Float, UniqueConstraint
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.sql import func
from sqlalchemy.orm import relationship
from src.db.base_class import Base


class VoiceIdentityProfile(Base):
    __tablename__ = "voice_identity_profiles"

    id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4, index=True)
    user_id = Column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False, unique=True, index=True)
    
    status = Column(String(50), nullable=False, default="NOT_ENROLLED")
    provider = Column(String(100), nullable=False)
    model_version = Column(String(50), nullable=False)
    enrollment_version = Column(Integer, nullable=False, default=1)
    
    embedding = Column(LargeBinary, nullable=True)
    quality_score = Column(Float, nullable=True)
    sample_count = Column(Integer, nullable=False, default=0)
    
    last_verified_at = Column(DateTime(timezone=True), nullable=True)
    created_at = Column(DateTime(timezone=True), server_default=func.now())
    updated_at = Column(DateTime(timezone=True), onupdate=func.now())

    user = relationship("User", backref="voice_identity")

    __table_args__ = (
        UniqueConstraint("user_id", name="uq_voice_identity_user_id"),
    )