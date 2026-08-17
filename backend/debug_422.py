import asyncio
import uuid
import httpx
from fastapi.testclient import TestClient

from unittest.mock import patch, AsyncMock
async def main():
    from src.main import app
    from httpx import AsyncClient, ASGITransport
    with patch("fastapi_limiter.depends.RateLimiter.__call__", new_callable=AsyncMock):
        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
            response = await ac.post("/api/v1/users/", json={"email": "testregister@example.com", "password": "testpassword123", "full_name": "Test User"})
            print(response.status_code)
            print(response.text)

if __name__ == "__main__":
    asyncio.run(main())
