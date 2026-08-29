import logging
from fastapi import APIRouter, WebSocket, WebSocketDisconnect, WebSocketException, Depends
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select

from src.api.deps import get_db
from src.api.ws_auth import get_ws_user_email
from src.ai.router import AIRouter
from src.ai.safety import SafetyLayer
from src.ai.conversation_manager import ConversationManager
from src.ai.prompt_manager import PromptManager
from src.ai.language.detector import LanguageDetector
from src.models.conversation import Conversation, Message
from src.models.user import User
from src.services import user as crud_user
from src.ai.memory_manager import MemoryManager
from src.ai.memory_extractor import background_memory_extraction
import json
import asyncio

router = APIRouter()
logger = logging.getLogger("swara.api.chat")

MAX_MESSAGE_BYTES = 32_768  # 32 KB — prevent huge payloads


@router.websocket("/ws/stream")
async def websocket_stream(
    websocket: WebSocket,
    db: AsyncSession = Depends(get_db)
):
    # ── Authentication (FIXED: was completely missing) ────────────────────────
    try:
        user_email = await get_ws_user_email(websocket)
    except WebSocketException as e:
        await websocket.close(code=e.code, reason=e.reason)
        return

    await websocket.accept()

    # ── Load user & conversation from DB ─────────────────────────────────────
    user = await crud_user.get_by_email(db, email=user_email)
    if not user:
        await websocket.close(code=1008, reason="User not found")
        return

    # Find or create an active conversation for the user
    result = await db.execute(
        select(Conversation)
        .filter(Conversation.user_id == user.id)
        .order_by(Conversation.updated_at.desc())
        .limit(1)
    )
    conversation = result.scalar_one_or_none()
    if not conversation:
        conversation = Conversation(user_id=user.id, title="New Conversation")
        db.add(conversation)
        await db.commit()
        await db.refresh(conversation)

    # Load existing messages as chat history
    msg_result = await db.execute(
        select(Message)
        .filter(Message.conversation_id == conversation.id)
        .order_by(Message.created_at.asc())
        .limit(50)  # bounded window
    )
    chat_history = [
        {"role": m.role, "content": m.content}
        for m in msg_result.scalars().all()
    ]

    # ── AI setup ─────────────────────────────────────────────────────────────
    try:
        ai_router = AIRouter()
        conv_manager = ConversationManager(max_tokens=4000)
    except ValueError as e:
        await websocket.send_json({"error": str(e)})
        await websocket.close()
        return

    logger.info(f"WebSocket chat started for user: {user_email}, conv: {conversation.id}")

    try:
        while True:
            # ── Message size limit (FIXED: was unbounded) ─────────────────────
            raw = await websocket.receive_bytes()
            if len(raw) > MAX_MESSAGE_BYTES:
                await websocket.send_json({"error": "Message too large"})
                continue
            data = raw.decode("utf-8")

            try:
                payload = json.loads(data)
                user_text = payload.get("text", "")
                preferred_lang = payload.get("preferred_language", "en-US")
                auto_detect = payload.get("auto_detect", True)
                include_personal_context = payload.get("include_personal_context", True)
            except (json.JSONDecodeError, UnicodeDecodeError):
                user_text = data
                preferred_lang = "en-US"
                auto_detect = True
                include_personal_context = True

            if not user_text.strip():
                continue

            # ── Safety check ──────────────────────────────────────────────────
            if not SafetyLayer.check_input(user_text):
                await websocket.send_json({"token": "I cannot fulfill this request due to safety policies."})
                await websocket.send_json({"event": "turn_complete"})
                continue

            # ── Language detection ────────────────────────────────────────────
            target_lang = LanguageDetector.get_language_name(preferred_lang)
            if auto_detect:
                detected = LanguageDetector.detect_language(user_text)
                if detected != "en":
                    target_lang = LanguageDetector.get_language_name(detected)

            base_prompt = PromptManager.get_prompt("chat", "v1")
            
            # ── Context Builder (Memory) ──────────────────────────────────────
            memory_context = "No relevant memories found."
            if include_personal_context:
                mem_manager = MemoryManager(db, str(user.id))
                top_memories = await mem_manager.search_memories(user_text, top_k=3)
                if top_memories:
                    memory_context = "\n".join([f"- {mem.content}" for mem in top_memories])
            else:
                memory_context = "Personal context disabled for this request."

            system_prompt = base_prompt + f"\n\nCRITICAL INSTRUCTION: Respond in {target_lang}."
            system_prompt += f"\n\nRELEVANT USER MEMORIES (Use this context to personalize your response, but do not mention them unless relevant):\n{memory_context}"

            truncated_history = conv_manager.truncate_history(chat_history, user_text, system_prompt)

            # ── Stream AI response ────────────────────────────────────────────
            full_response = ""
            is_safe = True
            async for token in ai_router.route_and_stream(system_prompt, truncated_history, user_text):
                if not SafetyLayer.check_output(token):
                    is_safe = False
                    break
                full_response += token
                await websocket.send_json({"token": token})

            if not is_safe:
                await websocket.send_json({"token": "\n[Output blocked by safety filter]"})
                full_response += "\n[Output blocked]"

            await websocket.send_json({"event": "turn_complete"})

            # ── Persist to DB (FIXED: was never saved) ────────────────────────
            db.add(Message(conversation_id=conversation.id, role="user", content=user_text))
            db.add(Message(conversation_id=conversation.id, role="assistant", content=full_response))
            await db.commit()

            # Update in-memory history
            chat_history.append({"role": "user", "content": user_text})
            chat_history.append({"role": "assistant", "content": full_response})

            # ── Background Memory Extraction ──────────────────────────────────
            # Pass get_db generator so the background task can manage its own DB session
            asyncio.create_task(
                background_memory_extraction(
                    db_session_factory=get_db,
                    user_id=str(user.id),
                    user_input=user_text,
                    ai_response=full_response
                )
            )

    except WebSocketDisconnect:
        logger.info(f"WebSocket disconnected: user={user_email}, conv={conversation.id}")
    except Exception as e:
        logger.error(f"WebSocket error for user={user_email}: {e}", exc_info=True)

