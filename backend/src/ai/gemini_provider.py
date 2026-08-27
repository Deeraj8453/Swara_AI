import logging
import google.generativeai as genai
from typing import AsyncGenerator
from src.ai.llm_provider import LLMProvider
from src.core.config import settings

logger = logging.getLogger("swara.ai.gemini")

class GeminiProvider(LLMProvider):
    """
    Gemini LLM provider.

    FIX (vs old): System prompt is now passed via the correct SDK `system_instruction`
    parameter on the GenerativeModel constructor, not as a fake user/model exchange.
    This improves response quality and reduces token waste.
    """
    def __init__(self):
        genai.configure(api_key=settings.GEMINI_API_KEY)
        # model is created lazily per-call to allow dynamic system_instruction
        self._model_name = settings.GEMINI_MODEL
        logger.info(f"GeminiProvider initialized with model: {self._model_name}")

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

        # Create model with system_instruction — the correct way per Gemini SDK docs.
        model = genai.GenerativeModel(
            model_name=self._model_name,
            system_instruction=system_prompt if system_prompt else None
        )

        # Convert generic history to Gemini format (no system messages in contents)
        contents = []
        for msg in chat_history:
            role = "user" if msg["role"] == "user" else "model"
            contents.append({"role": role, "parts": [msg["content"]]})

        # Build final user turn (optionally with image)
        final_parts: list = [user_input]
        if image_bytes:
            final_parts.append({"mime_type": "image/jpeg", "data": image_bytes})

        contents.append({"role": "user", "parts": final_parts})

        try:
            response = await model.generate_content_async(contents, stream=True)
            async for chunk in response:
                if chunk.text:
                    yield chunk.text
        except Exception as e:
            logger.error(f"GeminiProvider stream error: {e}", exc_info=True)
            raise

    async def generate(self, system_prompt: str, user_input: str) -> str:
        """
        Non-streaming generation, useful for background tasks like memory extraction.
        """
        model = genai.GenerativeModel(
            model_name=self._model_name,
            system_instruction=system_prompt if system_prompt else None
        )
        try:
            response = await model.generate_content_async(user_input)
            return response.text
        except Exception as e:
            logger.error(f"GeminiProvider generation error: {e}", exc_info=True)
            return ""
