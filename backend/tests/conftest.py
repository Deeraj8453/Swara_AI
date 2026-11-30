import pytest
import pytest_asyncio
from httpx import AsyncClient
from typing import AsyncGenerator
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.orm import sessionmaker
from unittest.mock import MagicMock

from src.main import app
from src.db.base_class import Base
from src.db.session import get_db
from src.models.user import User

# Use an in-memory SQLite database for testing
TEST_DATABASE_URL = "sqlite+aiosqlite:///:memory:"

from sqlalchemy.pool import StaticPool

engine = create_async_engine(
    TEST_DATABASE_URL,
    echo=False,
    poolclass=StaticPool,
    connect_args={"check_same_thread": False},
)
TestingSessionLocal = sessionmaker(engine, class_=AsyncSession, expire_on_commit=False)

@pytest_asyncio.fixture(scope="session", loop_scope="session", autouse=True)
async def create_test_db():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
    yield
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)

@pytest_asyncio.fixture
async def db_session() -> AsyncGenerator[AsyncSession, None]:
    async with TestingSessionLocal() as session:
        yield session

@pytest.fixture
def override_get_db(db_session):
    async def _override_get_db():
        yield db_session
    app.dependency_overrides[get_db] = _override_get_db
    yield
    app.dependency_overrides.clear()

@pytest.fixture
def mock_current_user():
    """Create a mock authenticated user for testing."""
    user = MagicMock(spec=User)
    user.id = "00000000-0000-0000-0000-000000000001"
    user.email = "test@example.com"
    user.is_active = True
    user.is_superuser = False
    user.full_name = "Test User"
    user.preferred_language = "en-US"
    user.timezone = "Asia/Kolkata"
    return user

@pytest.fixture
def override_current_user(mock_current_user):
    """Override the get_current_user dependency to return a mock user."""
    from src.api.deps import get_current_user
    async def _override_get_current_user():
        return mock_current_user
    app.dependency_overrides[get_current_user] = _override_get_current_user
    yield
    # Clean up is handled by override_get_db fixture
    if get_current_user in app.dependency_overrides:
        del app.dependency_overrides[get_current_user]

from unittest.mock import patch, AsyncMock
from fastapi import Request, Response

async def mock_rate_limiter(request: Request, response: Response):
    pass

@pytest_asyncio.fixture(scope="session", loop_scope="session", autouse=True)
async def init_fastapi_limiter():
    with patch("fastapi_limiter.depends.RateLimiter.__call__", new=mock_rate_limiter):
        yield

from httpx import AsyncClient, ASGITransport

@pytest_asyncio.fixture
async def client(override_get_db, override_current_user) -> AsyncGenerator[AsyncClient, None]:
    """Client WITH authentication (default for most tests)."""
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        yield ac

@pytest_asyncio.fixture
async def unauthenticated_client(override_get_db) -> AsyncGenerator[AsyncClient, None]:
    """Client WITHOUT authentication (for testing auth requirements)."""
    # Remove auth override if present
    from src.api.deps import get_current_user
    if get_current_user in app.dependency_overrides:
        del app.dependency_overrides[get_current_user]
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        yield ac
    # Restore auth override
    async def _override_get_current_user():
        mock_user = MagicMock()
        mock_user.id = "00000000-0000-0000-0000-000000000001"
        mock_user.email = "test@example.com"
        mock_user.is_active = True
        mock_user.is_superuser = False
        return mock_user
    app.dependency_overrides[get_current_user] = _override_get_current_user

from unittest.mock import patch

@pytest.fixture(autouse=True)
def mock_passlib():
    def fake_verify(plain_password, hashed_password):
        return plain_password != "wrongpassword"

    with patch("src.core.security.get_password_hash", return_value="hashed_password"), \
         patch("src.core.security.verify_password", side_effect=fake_verify):
        yield
