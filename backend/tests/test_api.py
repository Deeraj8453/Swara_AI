import datetime
import uuid
from unittest.mock import AsyncMock, MagicMock, patch

import pytest
from httpx import AsyncClient, ASGITransport

from src.main import app


@pytest.mark.asyncio
async def test_register_user():
    with patch("src.api.endpoints.users.crud_user.get_by_email", new_callable=AsyncMock) as mock_get:
        mock_get.return_value = None
        with patch("src.api.endpoints.users.crud_user.create", new_callable=AsyncMock) as mock_create:
            mock_create.return_value.id = uuid.uuid4()
            mock_create.return_value.email = "test@example.com"
            mock_create.return_value.full_name = "Test User"
            mock_create.return_value.preferred_language = "en-US"
            mock_create.return_value.timezone = "Asia/Kolkata"
            mock_create.return_value.is_active = True
            mock_create.return_value.is_superuser = False
            mock_create.return_value.created_at = datetime.datetime(2024, 1, 1)
            mock_create.return_value.updated_at = None

            with patch("src.services.user.get_password_hash", return_value="hashed"):
                async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
                    response = await ac.post("/api/v1/users/", json={"email": "test@example.com", "password": "password"})

            assert response.status_code == 200, response.text
            assert response.json()["email"] == "test@example.com"


@pytest.mark.asyncio
async def test_login_user():
    with patch("src.api.endpoints.auth.crud_user.authenticate", new_callable=AsyncMock) as mock_auth:
        mock_user = AsyncMock()
        mock_user.email = "test@example.com"
        mock_user.is_active = True
        mock_auth.return_value = mock_user

        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
            response = await ac.post(
                "/api/v1/auth/login/access-token",
                data={"username": "test@example.com", "password": "password"},
            )

        assert response.status_code == 200
        assert "access_token" in response.json()
        assert "refresh_token" in response.json()


@pytest.mark.asyncio
async def test_refresh_token():
    with patch("src.api.endpoints.auth.crud_user.get_by_email", new_callable=AsyncMock) as mock_get:
        mock_user = AsyncMock()
        mock_user.email = "test@example.com"
        mock_user.is_active = True
        mock_get.return_value = mock_user

        with patch("src.api.endpoints.auth.redis_client.is_blocklisted", new_callable=AsyncMock) as mock_block:
            mock_block.return_value = False

            with patch("src.api.endpoints.auth.redis_client.add_to_blocklist", new_callable=AsyncMock):
                from src.core.security import create_tokens

                _, refresh_token = create_tokens("test@example.com")

                async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
                    response_query = await ac.post(f"/api/v1/auth/refresh?refresh_token={refresh_token}")
                    assert response_query.status_code == 200
                    assert "access_token" in response_query.json()

                    _, refresh_token2 = create_tokens("test@example.com")
                    response_json = await ac.post(
                        "/api/v1/auth/refresh",
                        json={"refresh_token": refresh_token2},
                    )
                    assert response_json.status_code == 200
                    assert "access_token" in response_json.json()


@pytest.mark.asyncio
async def test_access_protected_route():
    """GET /api/v1/users/me returns the current authenticated user."""
    from src.api.deps import get_current_active_user
    from src.models.user import User

    user_id = uuid.uuid4()
    mock_user = MagicMock(spec=User)
    mock_user.id = user_id
    mock_user.email = "test@example.com"
    mock_user.full_name = "Test User"
    mock_user.preferred_language = "en-US"
    mock_user.timezone = "Asia/Kolkata"
    mock_user.is_active = True
    mock_user.is_superuser = False
    mock_user.created_at = datetime.datetime(2024, 1, 1)
    mock_user.updated_at = None

    app.dependency_overrides[get_current_active_user] = lambda: mock_user
    try:
        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
            response = await ac.get("/api/v1/users/me")
    finally:
        app.dependency_overrides.pop(get_current_active_user, None)

    assert response.status_code == 200, response.text
    assert response.json()["email"] == "test@example.com"


@pytest.mark.asyncio
async def test_logout(override_get_db):
    mock_user = MagicMock()
    mock_user.id = uuid.uuid4()
    mock_user.email = "test@example.com"
    mock_user.is_active = True

    with patch("src.api.deps.crud_user.get_by_email", new_callable=AsyncMock, return_value=mock_user), \
         patch("src.api.endpoints.auth.redis_client.add_to_blocklist", new_callable=AsyncMock) as mock_add:
        from src.core.security import create_tokens

        access_token, refresh_token = create_tokens("test@example.com")

        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
            response = await ac.post(
                "/api/v1/auth/logout",
                headers={"Authorization": f"Bearer {access_token}"},
                json={"refresh_token": refresh_token},
            )

        assert response.status_code == 200, response.text
        assert mock_add.call_count == 2
