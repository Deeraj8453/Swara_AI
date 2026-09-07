import time
import json
import logging
from fastapi import Request, HTTPException
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import JSONResponse

logger = logging.getLogger("swara.middleware")

class LoggingMiddleware(BaseHTTPMiddleware):
    async def dispatch(self, request: Request, call_next):
        start_time = time.time()
        
        # Centralized Error Handling
        try:
            response = await call_next(request)
            process_time = time.time() - start_time
            
            # Structured JSON Logging
            log_dict = {
                "method": request.method,
                "url": str(request.url.path),
                "status_code": response.status_code,
                "process_time_ms": round(process_time * 1000, 2),
                "client_host": request.client.host if request.client else None
            }
            logger.info(json.dumps(log_dict))
            
            response.headers["X-Process-Time"] = str(process_time)
            return response
            
        except HTTPException:
            # Re-raise HTTPException to let FastAPI handle it
            raise
        except Exception as exc:
            process_time = time.time() - start_time
            log_dict = {
                "method": request.method,
                "url": str(request.url.path),
                "error": str(exc),
                "process_time_ms": round(process_time * 1000, 2)
            }
            logger.error(json.dumps(log_dict))
            
            return JSONResponse(
                status_code=500,
                content={"detail": "Internal Server Error"}
            )
