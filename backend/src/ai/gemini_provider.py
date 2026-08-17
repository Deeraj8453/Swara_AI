import os
import google.generativeai as genai
from typing import AsyncGenerator
from src.ai.llm_provider import LLMProvider

class GeminiProvider(LLMProvider):
    def __init__(self, api_key: str = None):
        self.api_key = api_key or os.getenv("GEMINI_API_KEY")
        if not self.api_key:
            raise ValueError("GEMINI_API_KEY is not set.")
        genai.configure(api_key=self.api_key)
        self.model = genai.GenerativeModel('gemini-1.5-flash')

    @property
    def vision_capable(self) -> bool:
        return True

    async def generate_stream(
        self,
        system_prompt: str,
        chat_history: list[dict],
        user_input: str,
        image_bytes: bytes | None = None
    ) -> AsyncGenerator[str, None]:
        
        # Convert our generic history to Gemini format
        contents = []
        if system_prompt:
            contents.append({"role": "user", "parts": [system_prompt]})
            contents.append({"role": "model", "parts": ["Understood."]})

        for msg in chat_history:
            role = "user" if msg["role"] == "user" else "model"
            contents.append({"role": role, "parts": [msg["content"]]})
            
        final_parts = [user_input]
        if image_bytes:
            final_parts.append({
                "mime_type": "image/jpeg",
                "data": image_bytes
            })
            
        contents.append({"role": "user", "parts": final_parts})

        response = await self.model.generate_content_async(
            contents,
            stream=True
        )

        async for chunk in response:
            if chunk.text:
                yield chunk.text
