from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from typing import Any
import asyncio

router = APIRouter()

@router.websocket("/ws/chat")
async def websocket_chat(websocket: WebSocket):
    await websocket.accept()
    try:
        while True:
            data = await websocket.receive_text()
            # This is where we would call the LLM Provider and stream back the response
            # Simulated streaming response
            response = f"Simulated response to: {data}"
            for chunk in response.split():
                await websocket.send_text(chunk + " ")
                await asyncio.sleep(0.1)
            await websocket.send_text("<END>")
    except WebSocketDisconnect:
        print("Client disconnected")
