from pydantic import BaseModel, ConfigDict
from typing import Optional

class PaymentsCreate(BaseModel):
    amount: float
    currency: str
    status: str

class PaymentsResponse(PaymentsCreate):
    id: str
    model_config = ConfigDict(from_attributes=True)
