import pytest
from httpx import AsyncClient


@pytest.mark.asyncio
async def test_payment_requires_auth(unauthenticated_client: AsyncClient):
    response = await unauthenticated_client.post(
        "/api/v1/payments/preview",
        json={"amount": 50.0, "recipient": "Kirana Store"},
    )
    assert response.status_code in (401, 403)


@pytest.mark.asyncio
async def test_payment_preview_and_confirmed_501(client: AsyncClient):
    preview = await client.post(
        "/api/v1/payments/preview",
        json={"amount": 50.0, "recipient": "Kirana Store", "note": "Groceries"},
    )
    assert preview.status_code == 200
    data = preview.json()
    assert data["requires_explicit_confirmation"] is True
    assert data["requires_step_up_auth"] is True
    assert data["status"] == "confirmation_required"

    # Missing explicit confirmation on /execute -> 400
    unconfirmed = await client.post(
        "/api/v1/payments/execute",
        json={"amount": 50.0, "recipient": "Kirana Store", "confirmed": False},
    )
    assert unconfirmed.status_code == 400

    # Confirmed without step-up session or gateway -> 403 or 501
    confirmed = await client.post(
        "/api/v1/payments/execute",
        json={"amount": 50.0, "recipient": "Kirana Store", "confirmed": True},
    )
    assert confirmed.status_code in (403, 501)

    legacy = await client.post("/api/v1/payments/", json={})
    assert legacy.status_code == 501
