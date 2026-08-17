from abc import ABC, abstractmethod
from typing import AsyncGenerator, Any

class BaseLLMProvider(ABC):
    @abstractmethod
    async def generate(self, prompt: str, **kwargs) -> str:
        """Generate a complete string response."""
        pass

    @abstractmethod
    async def generate_stream(self, prompt: str, **kwargs) -> AsyncGenerator[str, None]:
        """Generate a streaming response."""
        pass

    @abstractmethod
    async def embed(self, text: str) -> list[float]:
        """Generate vector embeddings for the given text."""
        pass
