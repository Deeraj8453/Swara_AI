import asyncio
import json
import logging
import uuid
from typing import Any, Optional
from fastapi import APIRouter, Depends, HTTPException, WebSocket, WebSocketDisconnect, WebSocketException
from pydantic import BaseModel, Field
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select

from src.ai.conversation_manager import ConversationManager
from src.ai.intent_engine import IntentEngine
from src.ai.language.detector import LanguageDetector
from src.ai.memory_extractor import background_memory_extraction
from src.ai.memory_manager import MemoryManager
from src.ai.prompt_manager import PromptManager
from src.ai.router import AIRouter
from src.ai.safety import SafetyLayer
from src.api.deps import get_current_active_user, get_db
from src.api.ws_auth import get_ws_user_email
from src.models.conversation import Conversation, Message
from src.models.user import User
from src.services import user as crud_user

router = APIRouter()
logger = logging.getLogger("swara.api.chat")

MAX_MESSAGE_BYTES = 32_768  # 32 KB — prevent huge payloads


class ChatMessageRequest(BaseModel):
    text: str = Field(..., min_length=1, max_length=8000)
    preferred_language: str = "en-US"
    auto_detect: bool = True
    include_personal_context: bool = True
    timezone: Optional[str] = None
    conversation_id: Optional[str] = None
    owner_only_lock: bool = False
    speaker_verified: Optional[bool] = None
    voice_sample_base64: Optional[str] = None


_OWNER_LOCK_REPLIES = {
    "en": "Voice locked. Only the verified phone owner can talk with SWARA AI.",
    "hi": "वॉइस लॉक सक्रिय है। केवल पंजीकृत फ़ोन स्वामी ही SWARA AI से बात कर सकते हैं।",
    "kn": "ಧ್ವನಿ ಲಾಕ್ ಆಗಿದೆ. ನೋಂದಾಯಿತ ಫೋನ್ ಮಾಲೀಕರು ಮಾತ್ರ SWARA AI ಜೊತೆ ಮಾತನಾಡಬಹುದು.",
    "ta": "குரல் பூட்டப்பட்டுள்ளது. பதிவுசெய்யப்பட்ட தொலைபேசி உரிமையாளர் மட்டுமே SWARA AI உடன் பேச முடியும்.",
    "te": "వాయిస్ లాక్ చేయబడింది. నమోదైన ఫోన్ యజమాని మాత్రమే SWARA AI తో మాట్లాడగలరు.",
    "ml": "വോയ്സ് ലോക്ക് ചെയ്തിരിക്കുന്നു. രജിസ്റ്റർ ചെയ്ത ഫോൺ ഉടമയ്ക്ക് മാത്രമേ SWARA AI യോട് സംസാരിക്കാൻ കഴിയൂ.",
}


async def _verify_owner_lock(
    db: AsyncSession,
    user: User,
    owner_only_lock: bool,
    speaker_verified: Optional[bool],
    voice_sample_base64: Optional[str],
    lang_code: str,
) -> Optional[str]:
    """Return a localized denial message if owner-only voice lock blocks this speaker."""
    if not owner_only_lock:
        return None

    if voice_sample_base64:
        from src.schemas.voice_identity import VerificationRequest
        from src.services.voice_identity import VoiceIdentityService

        service = VoiceIdentityService(db)
        profile = await service.get_voice_identity(user.id)
        if profile and profile.status == "ENROLLED":
            res = await service.verify_speaker(user, VerificationRequest(audio_base64=voice_sample_base64))
            if res.state != "VERIFIED":
                return _OWNER_LOCK_REPLIES.get(lang_code, _OWNER_LOCK_REPLIES["en"])
            return None

    if speaker_verified is False:
        return _OWNER_LOCK_REPLIES.get(lang_code, _OWNER_LOCK_REPLIES["en"])

    return None


class ChatMessageResponse(BaseModel):
    reply: str
    intent: str
    language: str
    conversation_id: str
    action: Optional[dict[str, Any]] = None


async def _get_or_create_conversation(
    db: AsyncSession,
    user: User,
    conversation_id: Optional[str] = None,
) -> Conversation:
    if conversation_id:
        try:
            conv_uuid = uuid.UUID(str(conversation_id))
            res = await db.execute(
                select(Conversation).filter(
                    Conversation.id == conv_uuid,
                    Conversation.user_id == user.id,
                )
            )
            conv = res.scalar_one_or_none()
            if conv:
                return conv
        except ValueError:
            pass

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
    return conversation


async def _load_chat_history(db: AsyncSession, conversation_id: Any) -> list[dict]:
    msg_result = await db.execute(
        select(Message)
        .filter(Message.conversation_id == conversation_id)
        .order_by(Message.created_at.asc())
        .limit(50)
    )
    return [{"role": m.role, "content": m.content} for m in msg_result.scalars().all()]


async def _process_user_turn(
    db: AsyncSession,
    user: User,
    conversation: Conversation,
    chat_history: list[dict],
    ai_router: AIRouter,
    conv_manager: ConversationManager,
    user_text: str,
    preferred_lang: str,
    auto_detect: bool,
    include_personal_context: bool,
    timezone_name: Optional[str],
    emit_token=None,
    emit_action=None,
    owner_only_lock: bool = False,
    speaker_verified: Optional[bool] = None,
    voice_sample_base64: Optional[str] = None,
) -> tuple[str, str, str, Optional[dict[str, Any]]]:
    """
    Shared assistant turn pipeline for both WebSocket streaming and HTTP fallback.
    Returns (full_response, intent_name, resolved_iso_lang, action_payload).
    """
    lang_code, target_lang_name = LanguageDetector.resolve_target_language(
        user_text,
        preferred_language=preferred_lang or getattr(user, "preferred_language", "en-US"),
        auto_detect=auto_detect,
    )
    effective_tz = timezone_name or getattr(user, "timezone", None) or "Asia/Kolkata"

    lock_msg = await _verify_owner_lock(
        db=db,
        user=user,
        owner_only_lock=owner_only_lock,
        speaker_verified=speaker_verified,
        voice_sample_base64=voice_sample_base64,
        lang_code=lang_code,
    )
    if lock_msg:
        if emit_action:
            await emit_action("OWNER_VOICE_LOCKED", {"type": "owner_locked", "allowed": False})
        if emit_token:
            await emit_token(lock_msg)
        return lock_msg, "OWNER_VOICE_LOCKED", lang_code, {"type": "owner_locked", "allowed": False}

    if not SafetyLayer.check_input(user_text):
        blocked = "I cannot fulfill this request due to safety policies."
        if emit_token:
            await emit_token(blocked)
        return blocked, "SAFETY_BLOCKED", lang_code, None

    # 1. Try deterministic multilingual intent engine first (notes/tasks/reminders/memory/time/help)
    intent_engine = IntentEngine(db, user)
    intent_res = await intent_engine.process(user_text, language=lang_code, timezone_name=effective_tz)

    action_payload = intent_res.action_payload
    if intent_res.handled:
        if action_payload and emit_action:
            await emit_action(intent_res.intent, action_payload)

        reply = intent_res.reply_text
        if emit_token:
            # Emit cleanly in natural chunks for streaming UIs
            await emit_token(reply)

        db.add(Message(conversation_id=conversation.id, role="user", content=user_text))
        db.add(Message(conversation_id=conversation.id, role="assistant", content=reply))
        await db.commit()

        chat_history.append({"role": "user", "content": user_text})
        chat_history.append({"role": "assistant", "content": reply})
        return reply, intent_res.intent, lang_code, action_payload

    # 2. General conversation / tools / AI fallback
    base_prompt = PromptManager.get_prompt("chat", "v1")
    memory_context = "No relevant memories found."
    if include_personal_context:
        mem_manager = MemoryManager(db, str(user.id))
        top_memories = await mem_manager.search_memories(user_text, top_k=3)
        if top_memories:
            lines = []
            for item in top_memories:
                mem_obj = item[1] if isinstance(item, tuple) else item
                lines.append(f"- {mem_obj.content}")
            memory_context = "\n".join(lines)
    else:
        memory_context = "Personal context disabled for this request."

    system_prompt = base_prompt + f"\n\nCRITICAL INSTRUCTION: Respond naturally in {target_lang_name}."
    system_prompt += (
        "\n\nRELEVANT USER MEMORIES (Use this context to personalize your response, "
        f"but do not mention them unless relevant):\n{memory_context}"
    )

    truncated_history = conv_manager.truncate_history(chat_history, user_text, system_prompt)

    full_response = ""
    is_safe = True
    async for token in ai_router.route_and_stream(
        system_prompt, truncated_history, user_text, language_code=lang_code
    ):
        if not SafetyLayer.check_output(token):
            is_safe = False
            break
        full_response += token
        if emit_token:
            await emit_token(token)

    if not is_safe:
        blocked_suffix = "\n[Output blocked by safety filter]"
        if emit_token:
            await emit_token(blocked_suffix)
        full_response += blocked_suffix

    db.add(Message(conversation_id=conversation.id, role="user", content=user_text))
    db.add(Message(conversation_id=conversation.id, role="assistant", content=full_response))
    await db.commit()

    chat_history.append({"role": "user", "content": user_text})
    chat_history.append({"role": "assistant", "content": full_response})

    if include_personal_context:
        asyncio.create_task(
            background_memory_extraction(
                db_session_factory=get_db,
                user_id=str(user.id),
                user_input=user_text,
                ai_response=full_response,
            )
        )

    return full_response, "GENERAL_CHAT", lang_code, None


@router.post("/message", response_model=ChatMessageResponse)
async def send_chat_message(
    body: ChatMessageRequest,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_active_user),
):
    """HTTP fallback endpoint for assistant turns when WebSocket is unavailable."""
    conversation = await _get_or_create_conversation(db, current_user, body.conversation_id)
    chat_history = await _load_chat_history(db, conversation.id)
    ai_router = AIRouter()
    conv_manager = ConversationManager(max_tokens=4000)

    reply, intent_name, lang_code, action_payload = await _process_user_turn(
        db=db,
        user=current_user,
        conversation=conversation,
        chat_history=chat_history,
        ai_router=ai_router,
        conv_manager=conv_manager,
        user_text=body.text,
        preferred_lang=body.preferred_language,
        auto_detect=body.auto_detect,
        include_personal_context=body.include_personal_context,
        timezone_name=body.timezone,
        owner_only_lock=body.owner_only_lock,
        speaker_verified=body.speaker_verified,
        voice_sample_base64=body.voice_sample_base64,
    )
    return ChatMessageResponse(
        reply=reply,
        intent=intent_name,
        language=LanguageDetector.DEFAULT_LOCALE_BY_ISO.get(lang_code, lang_code),
        conversation_id=str(conversation.id),
        action=action_payload,
    )


@router.websocket("/ws/stream")
async def websocket_stream(
    websocket: WebSocket,
    db: AsyncSession = Depends(get_db),
):
    try:
        user_email = await get_ws_user_email(websocket)
    except WebSocketException as e:
        await websocket.close(code=e.code, reason=e.reason)
        return

    await websocket.accept()

    user = await crud_user.get_by_email(db, email=user_email)
    if not user:
        await websocket.close(code=1008, reason="User not found")
        return

    requested_conv_id = websocket.query_params.get("conversation_id")
    conversation = await _get_or_create_conversation(db, user, requested_conv_id)
    chat_history = await _load_chat_history(db, conversation.id)

    ai_router = AIRouter()
    conv_manager = ConversationManager(max_tokens=4000)

    logger.info("WebSocket chat started for user: %s, conv: %s", user_email, conversation.id)

    try:
        while True:
            # Accept both text frames (OkHttp/browser send_json) and binary frames
            frame = await websocket.receive()
            if frame.get("type") == "websocket.disconnect":
                raise WebSocketDisconnect(code=frame.get("code", 1000))

            if frame.get("text") is not None:
                data = frame["text"]
                raw = data.encode("utf-8", errors="replace")
            elif frame.get("bytes") is not None:
                raw = frame["bytes"]
                data = raw.decode("utf-8", errors="replace")
            else:
                continue

            if len(raw) > MAX_MESSAGE_BYTES:
                await websocket.send_json({"error": "Message too large"})
                continue

            try:
                payload = json.loads(data)
                if isinstance(payload, dict) and payload.get("type") == "ping":
                    await websocket.send_json({"type": "pong"})
                    continue
                user_text = payload.get("text", "") if isinstance(payload, dict) else str(payload)
                preferred_lang = (
                    payload.get("preferred_language", user.preferred_language or "en-US")
                    if isinstance(payload, dict)
                    else "en-US"
                )
                auto_detect = payload.get("auto_detect", True) if isinstance(payload, dict) else True
                include_personal_context = (
                    payload.get("include_personal_context", True) if isinstance(payload, dict) else True
                )
                tz_name = payload.get("timezone") if isinstance(payload, dict) else None
                owner_only_lock = bool(payload.get("owner_only_lock", False)) if isinstance(payload, dict) else False
                speaker_verified = payload.get("speaker_verified") if isinstance(payload, dict) else None
                voice_sample_base64 = payload.get("voice_sample_base64") if isinstance(payload, dict) else None
            except (json.JSONDecodeError, UnicodeDecodeError):
                user_text = data
                preferred_lang = user.preferred_language or "en-US"
                auto_detect = True
                include_personal_context = True
                tz_name = None
                owner_only_lock = False
                speaker_verified = None
                voice_sample_base64 = None

            if not user_text or not user_text.strip():
                continue

            async def _emit_token(tok: str):
                await websocket.send_json({"token": tok})

            async def _emit_action(intent_name: str, action: dict[str, Any]):
                await websocket.send_json({
                    "event": "action_result",
                    "intent": intent_name,
                    "action": action,
                })

            _, intent_name, lang_code, _ = await _process_user_turn(
                db=db,
                user=user,
                conversation=conversation,
                chat_history=chat_history,
                ai_router=ai_router,
                conv_manager=conv_manager,
                user_text=user_text,
                preferred_lang=preferred_lang,
                auto_detect=auto_detect,
                include_personal_context=include_personal_context,
                timezone_name=tz_name,
                emit_token=_emit_token,
                emit_action=_emit_action,
                owner_only_lock=owner_only_lock,
                speaker_verified=speaker_verified,
                voice_sample_base64=voice_sample_base64,
            )

            await websocket.send_json({
                "event": "turn_complete",
                "intent": intent_name,
                "language": LanguageDetector.DEFAULT_LOCALE_BY_ISO.get(lang_code, lang_code),
            })

    except WebSocketDisconnect:
        logger.info("WebSocket disconnected: user=%s, conv=%s", user_email, conversation.id)
    except Exception as e:
        logger.error("WebSocket error for user=%s: %s", user_email, e, exc_info=True)
        try:
            await websocket.send_json({"error": "Internal assistant processing error"})
        except Exception:
            pass
