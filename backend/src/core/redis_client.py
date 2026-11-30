import logging
from typing import Optional
import redis.asyncio as redis
from src.core.config import settings

logger = logging.getLogger("swara.redis")


class RedisClient:
    def __init__(self):
        self.client = None

    async def connect(self):
        self.client = redis.from_url(settings.REDIS_URL, decode_responses=True)
        await self.client.ping()

    async def disconnect(self):
        if self.client:
            try:
                await self.client.aclose()
            except Exception:
                await self.client.close()
            self.client = None

    async def ping(self) -> bool:
        if not self.client:
            return False
        try:
            return bool(await self.client.ping())
        except Exception:
            return False

    async def get(self, key: str) -> Optional[str]:
        if not self.client:
            return None
        try:
            return await self.client.get(key)
        except Exception as e:
            logger.warning(f"Redis GET error for {key}: {e}")
            return None

    async def setex(self, key: str, ttl_seconds: int, value: str) -> bool:
        if not self.client:
            return False
        try:
            await self.client.setex(key, ttl_seconds, value)
            return True
        except Exception as e:
            logger.warning(f"Redis SETEX error for {key}: {e}")
            return False

    async def delete(self, key: str) -> bool:
        if not self.client:
            return False
        try:
            await self.client.delete(key)
            return True
        except Exception as e:
            logger.warning(f"Redis DELETE error for {key}: {e}")
            return False

    async def add_to_blocklist(self, jti: str, exp: int):
        if not self.client:
            return
        try:
            await self.client.set(f"bl_{jti}", "true", exat=exp)
        except Exception as e:
            logger.warning(f"Redis blocklist error: {e}")

    async def is_blocklisted(self, jti: str) -> bool:
        if not self.client:
            return False
        try:
            value = await self.client.get(f"bl_{jti}")
            return value == "true"
        except Exception:
            return False


redis_client = RedisClient()
