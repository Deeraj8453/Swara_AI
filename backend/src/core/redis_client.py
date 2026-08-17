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
        # We store the JWT token ID (jti) as a key with a simple value
        # We also set the Redis key to expire when the JWT itself expires
        await self.client.set(f"bl_{jti}", "true", exat=exp)

    async def is_blocklisted(self, jti: str) -> bool:
        value = await self.client.get(f"bl_{jti}")
        return value == "true"

redis_client = RedisClient()
