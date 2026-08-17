from fastapi import APIRouter, WebSocket, WebSocketDisconnect, Depends
from typing import Optional
import json
import logging
from src.ai.gemini_provider import GeminiProvider
from src.ai.conversation_manager import ConversationManager

router = APIRouter()
logger = logging.getLogger(__name__)

# Very simple memory dictionary for interviews (In production, use Redis or DB)
interview_memory = {}

@router.websocket("/ws/interview")
async def interview_endpoint(websocket: WebSocket, session_id: str):
    await websocket.accept()
    
    if session_id not in interview_memory:
        interview_memory[session_id] = {
            "history": [],
            "manager": ConversationManager(),
            "provider": GeminiProvider()
        }
        
    session = interview_memory[session_id]
    history = session["history"]
    manager = session["manager"]
    provider = session["provider"]
    
    # Send opening message if this is a new session
    if not history:
        system_prompt = (
            "You are an expert technical interviewer. You are conducting a mock software engineering interview. "
            "Ask exactly one technical question. Wait for the user's answer. "
            "Then evaluate their answer, provide constructive feedback, and ask the next question."
        )
        history.append({"role": "system", "content": system_prompt})
        
        # Trigger the first question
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
            logger.error(f"Failed to start interview: {e}")
            await websocket.send_text(json.dumps({"type": "error", "content": str(e)}))

    try:
        while True:
            data = await websocket.receive_text()
            message = json.loads(data)
            
            if message.get("type") == "user_message":
                user_text = message.get("content")
                
                # Truncate history before generating
                system_prompt = history[0]["content"] if history and history[0]["role"] == "system" else ""
                # We slice [1:] to skip the system prompt in the history list we send for truncation
                context = manager.truncate_history(history[1:], user_text, system_prompt)
                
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
                    await websocket.send_text(json.dumps({"type": "message_end"}))
                    
                except Exception as e:
                    logger.error(f"Error during interview generation: {e}")
                    await websocket.send_text(json.dumps({"type": "error", "content": str(e)}))
                    
    except WebSocketDisconnect:
        logger.info(f"Interview disconnected: {session_id}")
