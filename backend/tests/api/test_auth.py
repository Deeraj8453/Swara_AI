"""
Integration-style auth tests using the shared `client` fixture.
These tests mock at the service boundary so they are not sensitive
to bcrypt version quirks in the test environment.
"""
import pytest
from httpx import AsyncClient
from unittest.mock import patch, AsyncMock, MagicMock
import uuid


@pytest.mark.asyncio
async def test_register_user(client: AsyncClient):
    """POST /api/v1/users/ creates a user and returns user data."""
    new_id = uuid.uuid4()
    mock_user = MagicMock()
    mock_user.id = new_id
    mock_user.email = "testregister@example.com"
    mock_user.full_name = "Test User"
    mock_user.preferred_language = "en-US"
    mock_user.timezone = "Asia/Kolkata"
    mock_user.is_active = True
    mock_user.is_superuser = False
    mock_user.created_at = "2024-01-01T00:00:00"
    mock_user.updated_at = None

    with patch("src.api.endpoints.users.crud_user.get_by_email", new_callable=AsyncMock) as mock_get, \
         patch("src.api.endpoints.users.crud_user.create", new_callable=AsyncMock) as mock_create:
        mock_get.return_value = None
        mock_create.return_value = mock_user

        response = await client.post("/api/v1/users/", json={
            "email": "testregister@example.com",
            "password": "testpassword123",
            "full_name": "Test User"
        })

    assert response.status_code == 200, response.text
    data = response.json()
    assert data["email"] == "testregister@example.com"
    assert "id" in data


@pytest.mark.asyncio
async def test_login_user(client: AsyncClient):
    """POST /api/v1/auth/login/access-token returns access + refresh tokens."""
    mock_user = MagicMock()
    mock_user.email = "login@example.com"
    mock_user.is_active = True

    with patch("src.api.endpoints.auth.crud_user.authenticate", new_callable=AsyncMock) as mock_auth:
        mock_auth.return_value = mock_user

        response = await client.post("/api/v1/auth/login/access-token", data={
            "username": "login@example.com",
            "password": "testpassword123"
        })

    assert response.status_code == 200, response.text
    data = response.json()
    assert "access_token" in data
    assert data["token_type"] == "bearer"


@pytest.mark.asyncio
async def test_login_wrong_password(client: AsyncClient):
    """Returns 400 when credentials are invalid."""
    with patch("src.api.endpoints.auth.crud_user.authenticate", new_callable=AsyncMock) as mock_auth:
        mock_auth.return_value = None  # authenticate returns None on failure

        response = await client.post("/api/v1/auth/login/access-token", data={
            "username": "wrong@example.com",
            "password": "wrongpassword"
        })

    assert response.status_code == 400, response.text
