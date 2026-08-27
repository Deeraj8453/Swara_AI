import redis.asyncio as redis
from src.core.config import settings

class RedisClient:
    def __init__(self):
        self.client = None

    async def connect(self):
        self.client = redis.from_url(settings.REDIS_URL, decode_responses=True)

    async def disconnect(self):
        if self.client:
            await self.client.close()

    async def ping(self) -> bool:
        try:
            return await self.client.ping()
        except Exception:
            return False

    async def add_to_blocklist(self, jti: str, exp: int):
        if not self.client: return
        try:
            await self.client.set(f"bl_{jti}", "true", exat=exp)
        except Exception:
            pass

    async def is_blocklisted(self, jti: str) -> bool:
        if not self.client: return False
        try:
            value = await self.client.get(f"bl_{jti}")
            return value == "true"
        except Exception:
            return False

redis_client = RedisClient()
