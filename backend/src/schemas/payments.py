from pydantic import BaseModel, ConfigDict, Field
from typing import Optional
import uuid


class PaymentPreviewRequest(BaseModel):
    recipient: str = Field(..., min_length=1, max_length=255)
    amount: float = Field(..., gt=0)
    currency: str = Field(default="INR", min_length=3, max_length=3)
    note: Optional[str] = Field(default=None, max_length=255)
    idempotency_key: Optional[str] = Field(default=None, max_length=128)


class PaymentExecuteRequest(PaymentPreviewRequest):
    confirmed: bool = False
    step_up_session_id: Optional[uuid.UUID] = None


class PaymentsResponse(BaseModel):
    status: str
    sandbox_mode: bool = True
    provider: str
    recipient: str
    amount: float
    currency: str
    requires_explicit_confirmation: bool = True
    requires_step_up_auth: bool = True
    message: str
    model_config = ConfigDict(from_attributes=True)
