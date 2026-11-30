import asyncio
import logging
from typing import AsyncGenerator
import google.generativeai as genai

from src.ai.llm_provider import LLMProvider
from src.core.config import settings

logger = logging.getLogger("swara.ai.gemini")


class AIConfigurationError(RuntimeError):
    """Raised when an LLM call requires a configured API key that is absent."""


class GeminiProvider(LLMProvider):
    """
    Gemini LLM provider with explicit configuration checks, timeouts, and retries.
    """

    def __init__(self):
        self._model_name = settings.GEMINI_MODEL
        self._configured = settings.is_ai_configured
        if self._configured:
            genai.configure(api_key=settings.GEMINI_API_KEY)
            logger.info("GeminiProvider initialized with model: %s", self._model_name)
        else:
            logger.info("GeminiProvider initialized in unconfigured/demo mode (no valid GEMINI_API_KEY)")

    @property
    def is_configured(self) -> bool:
        return bool(self._configured)

    @property
    def vision_capable(self) -> bool:
        return True

    def _build_contents(
        self,
        chat_history: list[dict],
        user_input: str,
        image_bytes: bytes | None = None,
    ) -> list[dict]:
        contents: list[dict] = []
        for msg in chat_history:
            role = "user" if msg.get("role") == "user" else "model"
            contents.append({"role": role, "parts": [msg.get("content", "")]})

        final_parts: list = [user_input]
        if image_bytes:
            final_parts.append({"mime_type": "image/jpeg", "data": image_bytes})
        contents.append({"role": "user", "parts": final_parts})
        return contents

    async def generate_stream(
        self,
        system_prompt: str,
        chat_history: list[dict],
        user_input: str,
        image_bytes: bytes | None = None,
    ) -> AsyncGenerator[str, None]:
        if not self.is_configured:
            raise AIConfigurationError("GEMINI_API_KEY is not configured")

        model = genai.GenerativeModel(
            model_name=self._model_name,
            system_instruction=system_prompt if system_prompt else None,
        )
        contents = self._build_contents(chat_history, user_input, image_bytes=image_bytes)

        last_exc: Exception | None = None
        for attempt in range(settings.AI_MAX_RETRIES + 1):
            try:
                response = await asyncio.wait_for(
                    model.generate_content_async(contents, stream=True),
                    timeout=settings.AI_TIMEOUT_SECONDS,
                )
                async for chunk in response:
                    text = getattr(chunk, "text", None)
                    if text:
                        yield text
                return
            except Exception as e:
                last_exc = e
                logger.warning("GeminiProvider stream attempt %s failed: %s", attempt + 1, e)
                if attempt < settings.AI_MAX_RETRIES:
                    await asyncio.sleep(0.4 * (attempt + 1))

        logger.error("GeminiProvider stream failed after retries: %s", last_exc, exc_info=True)
        assert last_exc is not None
        raise last_exc

    async def generate(self, system_prompt: str, user_input: str) -> str:
        """
        Non-streaming generation used for background tasks like memory extraction.
        Returns empty string cleanly when unconfigured or on failure.
        """
        if not self.is_configured:
            return ""

        model = genai.GenerativeModel(
            model_name=self._model_name,
            system_instruction=system_prompt if system_prompt else None,
        )
        try:
            response = await asyncio.wait_for(
                model.generate_content_async(user_input),
                timeout=settings.AI_TIMEOUT_SECONDS,
            )
            return response.text or ""
        except Exception as e:
            logger.error("GeminiProvider generation error: %s", e, exc_info=True)
            return ""
