from fastapi import APIRouter
from src.schemas.payments import PaymentsCreate, PaymentsResponse

router = APIRouter()

@router.post("/", response_model=PaymentsResponse)
async def create_payments(data: PaymentsCreate):
    # TODO: Implement DB logic
    return PaymentsResponse(id="dummy_id", **data.model_dump())
