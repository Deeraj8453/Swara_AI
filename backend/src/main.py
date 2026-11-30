from contextlib import asynccontextmanager
import logging
import os
from fastapi import FastAPI, Depends, Request
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse
from fastapi.staticfiles import StaticFiles
from fastapi_limiter.depends import RateLimiter as FastAPILimiter
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import Response

from src.core.config import settings
from src.api.routes import api_router
from src.core.middleware import LoggingMiddleware
from src.core.redis_client import redis_client
from src.api.deps import get_current_superuser
from src.models.user import User

logger = logging.getLogger("swara.main")


class SecurityHeadersMiddleware(BaseHTTPMiddleware):
    async def dispatch(self, request: Request, call_next):
        response: Response = await call_next(request)
        response.headers["Strict-Transport-Security"] = "max-age=31536000; includeSubDomains"
        response.headers["X-Content-Type-Options"] = "nosniff"
        response.headers["X-Frame-Options"] = "DENY"
        response.headers["X-XSS-Protection"] = "1; mode=block"
        response.headers["Content-Security-Policy"] = (
            "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline';"
        )
        return response


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info(
        f"Starting {settings.PROJECT_NAME} v{settings.VERSION} "
        f"(mode={settings.SWARA_MODE}, ai_configured={settings.is_ai_configured})"
    )
    try:
        await redis_client.connect()
        await FastAPILimiter.init(redis_client.client)
        logger.info("Connected to Redis and initialized rate limiter")
    except Exception as e:
        logger.warning(f"Redis unavailable ({type(e).__name__}). Running with local fallback.")
        redis_client.client = None
    yield
    await redis_client.disconnect()
    logger.info("Shutdown complete")


def create_app() -> FastAPI:
    """Application factory pattern for creating the FastAPI instance."""
    app = FastAPI(
        title=settings.PROJECT_NAME,
        version=settings.VERSION,
        openapi_url=f"{settings.API_V1_STR}/openapi.json",
        description="Backend API for SWARA AI Multilingual Voice Assistant",
        lifespan=lifespan,
    )

    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.cors_origins_list,
        allow_credentials=True,
        allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"],
        allow_headers=["*"],
    )

    app.add_middleware(LoggingMiddleware)
    app.add_middleware(SecurityHeadersMiddleware)

    @app.exception_handler(RequestValidationError)
    async def validation_exception_handler(request: Request, exc: RequestValidationError):
        return JSONResponse(
            status_code=422,
            content={"detail": exc.errors()},
        )

    app.include_router(api_router, prefix=settings.API_V1_STR)

    static_dir = os.path.join(os.path.dirname(__file__), "static")
    if os.path.isdir(static_dir):
        app.mount("/static", StaticFiles(directory=static_dir), name="static")

    @app.get("/", include_in_schema=False)
    async def root_app():
        index_path = os.path.join(static_dir, "index.html")
        if os.path.isfile(index_path):
            return FileResponse(index_path)
        return JSONResponse({"name": settings.PROJECT_NAME, "mode": settings.SWARA_MODE, "health": "/api/v1/health"})

    @app.get("/health", tags=["health"])
    async def root_health():
        return {
            "status": "ok",
            "mode": settings.SWARA_MODE,
            "ai_provider_configured": settings.is_ai_configured,
        }

    @app.get("/admin", response_class=HTMLResponse, tags=["admin"])
    async def get_admin_dashboard(
        current_user: User = Depends(get_current_superuser),
    ):
        template_path = os.path.join(os.path.dirname(__file__), "api", "templates", "admin.html")
        with open(template_path, "r", encoding="utf-8") as f:
            return f.read()

    return app


app = create_app()
