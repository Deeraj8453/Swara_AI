"""
WebSocket authentication dependency.

The standard `OAuth2PasswordBearer` only works with HTTP requests.
For WebSockets, the token is passed as a query parameter (`?token=...`)
since browser WebSocket APIs cannot set custom headers.

This module validates the token for WebSocket connections.
"""
import logging
from fastapi import WebSocket, WebSocketException, status
from jose import jwt, JWTError
from pydantic import ValidationError

from src.core.config import settings
from src.core.security import ALGORITHM
from src.schemas.token import TokenPayload
from src.core.redis_client import redis_client

logger = logging.getLogger("swara.api.ws_auth")


async def get_ws_user_email(websocket: WebSocket) -> str:
    """
    Extracts and validates a JWT from the `token` query parameter on a WebSocket.
    Raises WebSocketException (closes the socket cleanly) on failure.
    
    Usage: email = await get_ws_user_email(websocket)
    """
    token = websocket.query_params.get("token")
    if not token:
        logger.warning("WebSocket connection rejected: no token provided")
        raise WebSocketException(
            code=status.WS_1008_POLICY_VIOLATION,
            reason="Authentication token required"
        )

    try:
        payload = jwt.decode(token, settings.SECRET_KEY, algorithms=[ALGORITHM])
        token_data = TokenPayload(**payload)
    except (JWTError, ValidationError) as e:
        logger.warning(f"WebSocket connection rejected: invalid token — {e}")
        raise WebSocketException(
            code=status.WS_1008_POLICY_VIOLATION,
            reason="Invalid authentication token"
        )

    if not token_data.sub or not token_data.jti:
        raise WebSocketException(
            code=status.WS_1008_POLICY_VIOLATION,
            reason="Token payload malformed"
        )

    # Check revocation blocklist
    if await redis_client.is_blocklisted(token_data.jti):
        logger.warning(f"WebSocket rejected: token {token_data.jti} is revoked")
        raise WebSocketException(
            code=status.WS_1008_POLICY_VIOLATION,
            reason="Token has been revoked"
        )

    return token_data.sub  # email
