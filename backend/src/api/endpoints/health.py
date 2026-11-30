from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import text
from src.db.session import get_db
from src.core.redis_client import redis_client
from src.core.config import settings

router = APIRouter()


def _base_health_payload() -> dict:
    return {
        "status": "ok",
        "message": "SWARA AI Backend is healthy",
        "version": settings.VERSION,
        "mode": settings.SWARA_MODE,
        "ai_provider_configured": settings.is_ai_configured,
    }


@router.get("")
@router.get("/")
@router.get("/health")
async def health_check():
    """Liveness health check endpoint."""
    return _base_health_payload()


@router.get("/ready")
@router.get("/health/ready")
async def health_ready(db: AsyncSession = Depends(get_db)):
    """Deep readiness health check verifying database and Redis connectivity."""
    health_status = {
        "status": "ok",
        "mode": settings.SWARA_MODE,
        "ai_provider_configured": settings.is_ai_configured,
        "database": "disconnected",
        "redis": "disconnected",
    }

    try:
        await db.execute(text("SELECT 1"))
        health_status["database"] = "connected"
    except Exception:
        health_status["status"] = "degraded"

    if await redis_client.ping():
        health_status["redis"] = "connected"
    else:
        if settings.SWARA_MODE == "production":
            health_status["status"] = "degraded"

    if health_status["database"] != "connected":
        return JSONResponse(status_code=503, content=health_status)
    return health_status
