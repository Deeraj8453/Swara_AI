from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from src.core.config import settings
from src.api.routes import api_router
from src.core.middleware import LoggingMiddleware
from src.core.redis_client import redis_client

from fastapi_limiter.depends import RateLimiter as FastAPILimiter
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.requests import Request
from starlette.responses import Response

class SecurityHeadersMiddleware(BaseHTTPMiddleware):
    async def dispatch(self, request: Request, call_next):
        response: Response = await call_next(request)
        response.headers["Strict-Transport-Security"] = "max-age=31536000; includeSubDomains"
        response.headers["X-Content-Type-Options"] = "nosniff"
        response.headers["X-Frame-Options"] = "DENY"
        response.headers["X-XSS-Protection"] = "1; mode=block"
        # FIX: Added Content-Security-Policy header to mitigate XSS attacks on admin UI
        response.headers["Content-Security-Policy"] = (
            "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline';"
        )
        return response

@asynccontextmanager
async def lifespan(app: FastAPI):
    # Startup
    try:
        await redis_client.connect()
        # Initialize Rate Limiter
        await FastAPILimiter.init(redis_client.client)
    except Exception as e:
        import logging
        logging.warning(f"Failed to connect to Redis. Rate limiting disabled. Error: {e}")
        redis_client.client = None
    yield
    # Shutdown
    await redis_client.disconnect()

def create_app() -> FastAPI:
    """
    Application factory pattern for creating the FastAPI instance.
    """
    app = FastAPI(
        title=settings.PROJECT_NAME,
        version=settings.VERSION,
        openapi_url=f"{settings.API_V1_STR}/openapi.json",
        description="Backend API for SWARA AI Voice Companion",
        lifespan=lifespan
    )

    # Set all CORS enabled origins - Lockdown for MVP
    app.add_middleware(
        CORSMiddleware,
        allow_origins=["http://localhost", "http://localhost:8080", "http://10.0.2.2"],  # Restricted origins
        allow_credentials=True,
        allow_methods=["GET", "POST", "PUT", "DELETE", "OPTIONS"],
        allow_headers=["*"],
    )
    
    # Add custom structured logging and error handling middleware
    app.add_middleware(LoggingMiddleware)
    
    # Add Security Headers
    app.add_middleware(SecurityHeadersMiddleware)

    app.include_router(api_router, prefix=settings.API_V1_STR)

    from fastapi.responses import HTMLResponse
    from fastapi import Depends
    from src.api.deps import get_current_superuser
    from src.models.user import User
    import os

    # FIX: Admin HTML route now requires superuser authentication.
    # Previously it was completely unprotected.
    @app.get("/admin", response_class=HTMLResponse, tags=["admin"])
    async def get_admin_dashboard(
        current_user: User = Depends(get_current_superuser)
    ):
        template_path = os.path.join(os.path.dirname(__file__), "api", "templates", "admin.html")
        with open(template_path, "r") as f:
            return f.read()

    return app

app = create_app()
