"""
Minimal conftest for Phase 10 tests that use mock database.
"""
import pytest
import pytest_asyncio
from httpx import AsyncClient, ASGITransport
from unittest.mock import AsyncMock, MagicMock, patch
import uuid
from datetime import datetime, timezone

from src.main import app
from src.api.deps import get_current_user as get_current_user_dep
from src.api.deps import get_db

@pytest.fixture
def mock_db_session():
    """Mock database session for tests that mock the service layer."""
    session = AsyncMock(spec=AsyncMock)
    session.commit = AsyncMock()
    session.rollback = AsyncMock()
    session.close = AsyncMock()
    session.execute = AsyncMock()
    session.add = MagicMock()
    session.delete = AsyncMock()
    session.refresh = AsyncMock()
    session.flush = AsyncMock()
    return session

@pytest.fixture
def mock_current_user():
    """Create a mock authenticated user."""
    user = MagicMock()
    user.id = uuid.uuid4()
    user.email = "test@example.com"
    user.is_active = True
    user.is_superuser = False
    user.full_name = "Test User"
    user.preferred_language = "en-US"
    user.timezone = "Asia/Kolkata"
    return user

@pytest.fixture
def override_get_db_with_user(mock_db_session, mock_current_user):
    """Override both get_db and get_current_user dependencies."""
    async def _override_get_db():
        yield mock_db_session
    
    async def _override_get_current_user():
        return mock_current_user
    
    app.dependency_overrides[get_db] = _override_get_db
    app.dependency_overrides[get_current_user_dep] = _override_get_current_user
    
    yield
    
    app.dependency_overrides.pop(get_db, None)
    app.dependency_overrides.pop(get_current_user_dep, None)

@pytest_asyncio.fixture
async def auth_client(override_get_db_with_user) -> AsyncClient:
    """Client with mock database and overridden get_current_user for tests that mock service layer."""
    transport = ASGITransport(app=app)
    client = AsyncClient(transport=transport, base_url="http://test")
    yield client
    await client.aclose()

from unittest.mock import patch

@pytest.fixture(autouse=True)
def mock_passlib():
    def fake_verify(plain_password, hashed_password):
        return plain_password != "wrongpassword"

    with patch("src.core.security.get_password_hash", return_value="hashed_password"), \
         patch("src.core.security.verify_password", side_effect=fake_verify):
        yield