from fastapi import APIRouter, WebSocket, WebSocketDisconnect, Depends
from typing import Optional
from sqlalchemy.ext.asyncio import AsyncSession
from src.api.deps import get_db
from src.ai.router import AIRouter
from src.ai.safety import SafetyLayer
from src.ai.conversation_manager import ConversationManager
from src.ai.prompt_manager import PromptManager
from src.ai.language.detector import LanguageDetector
import json

router = APIRouter()

@router.websocket("/ws/stream")
async def websocket_stream(websocket: WebSocket, db: AsyncSession = Depends(get_db)):
    await websocket.accept()
    
    chat_history = []
    
    try:
        ai_router = AIRouter()
        conv_manager = ConversationManager(max_tokens=4000)
    except ValueError as e:
        await websocket.send_json({"error": str(e)})
        await websocket.close()
        return

    try:
        while True:
            data = await websocket.receive_text()
            try:
                payload = json.loads(data)
                user_text = payload.get("text", "")
                preferred_lang = payload.get("preferred_language", "en-US")
                auto_detect = payload.get("auto_detect", True)
            except json.JSONDecodeError:
                user_text = data
                preferred_lang = "en-US"
                auto_detect = True

            if not user_text:
                continue

            # Safety check: input
            if not SafetyLayer.check_input(user_text):
                await websocket.send_json({"token": "I cannot fulfill this request due to safety policies."})
                await websocket.send_json({"event": "turn_complete"})
                continue

            # Detect language
            target_lang = LanguageDetector.get_language_name(preferred_lang)
            if auto_detect:
                detected = LanguageDetector.detect_language(user_text)
                if detected != "en":
                    target_lang = LanguageDetector.get_language_name(detected)

            # Retrieve system prompt and append language instructions
            base_prompt = PromptManager.get_prompt("chat", "v1")
            system_prompt = base_prompt + f"\n\nCRITICAL INSTRUCTION: You MUST generate your entire response in {target_lang}. Preserve names, technical terms, and code snippets without unnecessary translation."
            
            # Truncate history based on token budget
            truncated_history = conv_manager.truncate_history(chat_history, user_text, system_prompt)

            # Stream response back using AIRouter
            is_safe = True
            async for token in ai_router.route_and_stream(system_prompt, truncated_history, user_text):
                # We could run SafetyLayer.check_output(token) here if tokens are large enough, 
                # but usually output safety requires aggregating. We'll do a simple check.
                if not SafetyLayer.check_output(token):
                    is_safe = False
                    break
                await websocket.send_json({"token": token})
            
            if not is_safe:
                await websocket.send_json({"token": "\n[Output blocked by safety filter]"})
                
            await websocket.send_json({"event": "turn_complete"})
            
            chat_history.append({"role": "user", "content": user_text})
            
    except WebSocketDisconnect:
        print("Client disconnected from /ws/stream")
