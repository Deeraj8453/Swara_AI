import time
import json
import logging
from fastapi import Request, HTTPException
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import JSONResponse
from src.core.config import settings

logger = logging.getLogger("swara.middleware")


class LoggingMiddleware(BaseHTTPMiddleware):
    async def dispatch(self, request: Request, call_next):
        start_time = time.time()

        # Enforce request body size limit
        content_length = request.headers.get("content-length")
        if content_length:
            try:
                if int(content_length) > settings.MAX_REQUEST_BYTES:
                    return JSONResponse(
                        status_code=413,
                        content={"detail": "Request payload too large"},
                    )
            except ValueError:
                pass

        try:
            response = await call_next(request)
            process_time = time.time() - start_time

            # Log path ONLY (never query strings, which may carry WS JWTs, nor headers)
            log_dict = {
                "method": request.method,
                "url": str(request.url.path),
                "status_code": response.status_code,
                "process_time_ms": round(process_time * 1000, 2),
                "client_host": request.client.host if request.client else None,
            }
            logger.info(json.dumps(log_dict))
            response.headers["X-Process-Time"] = str(process_time)
            return response

        except HTTPException:
            raise
        except Exception as exc:
            process_time = time.time() - start_time
            log_dict = {
                "method": request.method,
                "url": str(request.url.path),
                "error_type": type(exc).__name__,
                "process_time_ms": round(process_time * 1000, 2),
            }
            logger.error(json.dumps(log_dict))

            return JSONResponse(
                status_code=500,
                content={"detail": "Internal Server Error"},
            )
