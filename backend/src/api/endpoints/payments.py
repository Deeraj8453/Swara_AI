from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession

from src.api.deps import get_current_active_user, get_db
from src.core.config import settings
from src.models.user import User
from src.schemas.payments import PaymentPreviewRequest, PaymentExecuteRequest, PaymentsResponse
from src.services.step_up_auth import StepUpAuthManager

router = APIRouter()


@router.post("/preview", response_model=PaymentsResponse)
async def preview_payment(
    data: PaymentPreviewRequest,
    current_user: User = Depends(get_current_active_user),
):
    """
    Validate payment parameters and return a confirmation summary.
    Never executes a financial transfer automatically.
    """
    return PaymentsResponse(
        status="confirmation_required",
        sandbox_mode=not settings.PAYMENT_PROVIDER_CONFIGURED,
        provider=settings.PAYMENT_PROVIDER,
        recipient=data.recipient.strip(),
        amount=data.amount,
        currency=data.currency.upper(),
        requires_explicit_confirmation=True,
        requires_step_up_auth=True,
        message=(
            "Review recipient and amount carefully. Explicit confirmation and device biometric "
            "step-up authentication are required before any payment can be initiated."
        ),
    )


@router.post("/execute", response_model=PaymentsResponse)
async def execute_payment(
    data: PaymentExecuteRequest,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_active_user),
):
    """
    Protected payment execution scaffold.
    Requires explicit confirmation, verified step-up auth session, and configured gateway credentials.
    """
    if not data.confirmed:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Explicit user confirmation is required before initiating a payment.",
        )

    if not data.step_up_session_id:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Strong step-up biometric/PIN authentication is required for payments.",
        )

    step_up = StepUpAuthManager(db)
    verified = await step_up.check_step_up_verified(data.step_up_session_id, current_user.id)
    if not verified:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Step-up authentication session is not verified or has expired.",
        )

    if not settings.PAYMENT_PROVIDER_CONFIGURED:
        raise HTTPException(
            status_code=status.HTTP_501_NOT_IMPLEMENTED,
            detail=(
                "Live payment gateway is not configured in this deployment. "
                "No funds were transferred."
            ),
        )

    raise HTTPException(
        status_code=status.HTTP_501_NOT_IMPLEMENTED,
        detail="Payment provider adapter must be connected before live execution.",
    )


@router.post("/", status_code=status.HTTP_501_NOT_IMPLEMENTED)
async def legacy_payments_stub(
    current_user: User = Depends(get_current_active_user),
):
    """Deprecated placeholder route — refuses to fabricate dummy transaction success."""
    raise HTTPException(
        status_code=status.HTTP_501_NOT_IMPLEMENTED,
        detail="Payment gateway integration is not configured. Use /api/v1/payments/preview for sandbox validation.",
    )
