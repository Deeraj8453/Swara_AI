from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import text
from src.db.session import get_db
from src.core.redis_client import redis_client

router = APIRouter()

@router.get("/health")
async def health_check():
    """
    Check if the API is running successfully.
    """
    return {"status": "ok", "message": "SWARA AI Backend is healthy"}

@router.get("/health/ready")
async def health_ready(db: AsyncSession = Depends(get_db)):
    """
    Deep health check verifying DB and Redis connectivity.
    """
    health_status = {
        "status": "ok",
        "database": "disconnected",
        "redis": "disconnected"
    }
    
    # Check Database
    try:
        await db.execute(text("SELECT 1"))
        health_status["database"] = "connected"
    except Exception:
        health_status["status"] = "error"
        
    # Check Redis
    redis_up = await redis_client.ping()
    if redis_up:
        health_status["redis"] = "connected"
    else:
        health_status["status"] = "error"
        
    return health_status
