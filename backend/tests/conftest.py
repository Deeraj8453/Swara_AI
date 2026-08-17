import pytest
import pytest_asyncio
from httpx import AsyncClient
from typing import AsyncGenerator
from sqlalchemy.ext.asyncio import AsyncSession, create_async_engine
from sqlalchemy.orm import sessionmaker

from src.main import app
from src.db.base_class import Base
from src.api.deps import get_db

# Use an in-memory SQLite database for testing
TEST_DATABASE_URL = "sqlite+aiosqlite:///:memory:"

engine = create_async_engine(TEST_DATABASE_URL, echo=False)
TestingSessionLocal = sessionmaker(engine, class_=AsyncSession, expire_on_commit=False)

@pytest_asyncio.fixture(scope="session", autouse=True)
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

from unittest.mock import patch, AsyncMock
from fastapi import Request, Response

async def mock_rate_limiter(request: Request, response: Response):
    pass

@pytest_asyncio.fixture(scope="session", autouse=True)
async def init_fastapi_limiter():
    with patch("fastapi_limiter.depends.RateLimiter.__call__", new=mock_rate_limiter):
        yield

from httpx import AsyncClient, ASGITransport

@pytest_asyncio.fixture
async def client(override_get_db) -> AsyncGenerator[AsyncClient, None]:
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        yield ac

from unittest.mock import patch

@pytest.fixture(autouse=True)
def mock_passlib():
    def fake_verify(plain_password, hashed_password):
        return plain_password != "wrongpassword"

    with patch("src.core.security.get_password_hash", return_value="hashed_password"), \
         patch("src.core.security.verify_password", side_effect=fake_verify):
        yield
