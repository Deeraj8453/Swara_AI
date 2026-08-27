import pytest
from httpx import AsyncClient, ASGITransport
from unittest.mock import patch, AsyncMock, MagicMock
from src.main import app
import uuid

@pytest.mark.asyncio
async def test_register_user():
    with patch("src.api.endpoints.users.crud_user.get_by_email", new_callable=AsyncMock) as mock_get:
        mock_get.return_value = None
        with patch("src.api.endpoints.users.crud_user.create", new_callable=AsyncMock) as mock_create:
            mock_create.return_value.id = uuid.uuid4()
            mock_create.return_value.email = "test@example.com"
            mock_create.return_value.full_name = "Test User"
            mock_create.return_value.is_active = True
            
            with patch("src.services.user.get_password_hash", return_value="hashed"):
                async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
                    response = await ac.post("/api/v1/users/", json={"email": "test@example.com", "password": "password"})
                
            assert response.status_code == 200
            assert response.json()["email"] == "test@example.com"

@pytest.mark.asyncio
async def test_login_user():
    with patch("src.api.endpoints.auth.crud_user.authenticate", new_callable=AsyncMock) as mock_auth:
        mock_user = AsyncMock()
        mock_user.email = "test@example.com"
        mock_user.is_active = True
        mock_auth.return_value = mock_user
        
        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
            response = await ac.post("/api/v1/auth/login/access-token", data={"username": "test@example.com", "password": "password"})
            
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
            
            with patch("src.api.endpoints.auth.redis_client.add_to_blocklist", new_callable=AsyncMock) as mock_add:
                
                # First get a refresh token
                from src.core.security import create_tokens
                _, refresh_token = create_tokens("test@example.com")
                
                async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
                    response = await ac.post(f"/api/v1/auth/refresh?refresh_token={refresh_token}")
                    
                assert response.status_code == 200
                assert "access_token" in response.json()

@pytest.mark.asyncio
async def test_access_protected_route():
    """GET /api/v1/users/me returns the current authenticated user."""
    from src.api.deps import get_current_active_user
    from src.models.user import User
    import datetime

    # Build a minimal real User-like dict the endpoint can serialise
    user_id = uuid.uuid4()
    mock_user = MagicMock(spec=User)
    mock_user.id = user_id
    mock_user.email = "test@example.com"
    mock_user.full_name = "Test User"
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
async def test_logout():
    with patch("src.api.endpoints.auth.redis_client.add_to_blocklist", new_callable=AsyncMock) as mock_add:
        from src.core.security import create_tokens
        access_token, refresh_token = create_tokens("test@example.com")
        
        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
            response = await ac.post(
                f"/api/v1/auth/logout",
                headers={"Authorization": f"Bearer {access_token}"},
                json={"refresh_token": refresh_token}
            )
            
        assert response.status_code == 200
        assert mock_add.call_count == 2
