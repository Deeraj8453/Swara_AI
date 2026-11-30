import json
import logging
from fastapi import APIRouter, WebSocket, WebSocketDisconnect, WebSocketException, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from src.api.deps import get_db
from src.api.ws_auth import get_ws_user_email
from src.ai.gemini_provider import GeminiProvider, AIConfigurationError
from src.ai.conversation_manager import ConversationManager
from src.core.redis_client import redis_client

router = APIRouter()
logger = logging.getLogger("swara.api.interview")

INTERVIEW_SESSION_TTL = 60 * 60 * 2  # 2 hours


@router.websocket("/ws/interview")
async def interview_endpoint(
    websocket: WebSocket,
    session_id: str,
    db: AsyncSession = Depends(get_db)
):
    # ── Authentication (FIXED: was completely missing) ────────────────────────
    try:
        user_email = await get_ws_user_email(websocket)
    except WebSocketException as e:
        await websocket.close(code=e.code, reason=e.reason)
        return

    await websocket.accept()

    # ── Session key scoped to user (FIXED: was global, leaking across users) ──
    redis_key = f"interview:{user_email}:{session_id}"
    provider = GeminiProvider()
    manager = ConversationManager()

    # Load or initialize history from Redis (safe when Redis unavailable)
    raw = await redis_client.get(redis_key)
    if raw:
        history = json.loads(raw)
        is_new_session = False
    else:
        history = []
        is_new_session = True

    system_prompt = (
        "You are an expert technical interviewer conducting a mock software engineering interview. "
        "Ask one technical question at a time. Wait for the answer. "
        "Then evaluate it, give constructive feedback, and ask the next question."
    )

    if not provider.is_configured:
        await websocket.send_text(
            json.dumps({
                "type": "error",
                "content": "Interview mode requires GEMINI_API_KEY to be configured.",
            })
        )
        await websocket.close(code=1008, reason="AI provider not configured")
        return

    # ── New session: send opening question ───────────────────────────────────
    if is_new_session:
        try:
            full_response = ""
            async for token in provider.generate_stream(
                system_prompt=system_prompt,
                chat_history=[],
                user_input="Hello, I am ready for the interview."
            ):
                full_response += token
                await websocket.send_text(json.dumps({"type": "token", "content": token}))

            history.append({"role": "user", "content": "Hello, I am ready for the interview."})
            history.append({"role": "assistant", "content": full_response})
            await websocket.send_text(json.dumps({"type": "message_end"}))
        except Exception as e:
            logger.error(f"Failed to start interview for {user_email}: {e}", exc_info=True)
            await websocket.send_text(json.dumps({"type": "error", "content": "Failed to start interview"}))

    try:
        while True:
            data = await websocket.receive_text()
            message = json.loads(data)

            if message.get("type") == "user_message":
                user_text = message.get("content", "").strip()
                if not user_text:
                    continue

                context = manager.truncate_history(history, user_text, system_prompt)

                full_response = ""
                try:
                    async for token in provider.generate_stream(
                        system_prompt=system_prompt,
                        chat_history=context,
                        user_input=user_text
                    ):
                        full_response += token
                        await websocket.send_text(json.dumps({"type": "token", "content": token}))

                    history.append({"role": "user", "content": user_text})
                    history.append({"role": "assistant", "content": full_response})

                    # Persist updated history to Redis
                    await redis_client.setex(
                        redis_key, INTERVIEW_SESSION_TTL, json.dumps(history)
                    )
                    await websocket.send_text(json.dumps({"type": "message_end"}))

                except Exception as e:
                    logger.error(f"Interview generation error for {user_email}: {e}", exc_info=True)
                    await websocket.send_text(json.dumps({"type": "error", "content": "Generation failed"}))

    except WebSocketDisconnect:
        logger.info(f"Interview disconnected: user={user_email}, session={session_id}")

