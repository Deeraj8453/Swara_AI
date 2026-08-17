import abc
from typing import AsyncGenerator

class LLMProvider(abc.ABC):
    """
    Abstract base class for all LLM integrations.
    This ensures we can swap out Gemini for OpenAI, Anthropic, etc.
    without changing the WebSocket or Domain logic.
    """

    @property
    def vision_capable(self) -> bool:
        """Indicates if the provider supports multimodal image inputs."""
        return False

    @abc.abstractmethod
    async def generate_stream(
        self,
        system_prompt: str,
        chat_history: list[dict],
        user_input: str,
        image_bytes: bytes | None = None
    ) -> AsyncGenerator[str, None]:
        """
        Takes conversation context and returns an async generator yielding
        string tokens as they arrive.
        chat_history format: [{"role": "user"|"assistant", "content": "..."}]
        image_bytes: Optional raw bytes of an image to analyze.
        """
        pass
