import hashlib
import numpy as np
from src.ai.memory.vector_store import memory_store

class MemoryManager:
    """
    Manages long-term memory via FAISS.
    """
    def __init__(self):
        self.store = memory_store
        
    def _get_embedding(self, text: str) -> list[float]:
        """
        In a real app, this calls an embedding API (like OpenAI text-embedding-ada-002).
        For this MVP, we create a deterministic dummy embedding using a hash 
        so we can write predictable unit tests.
        """
        # Create a deterministic 1536-dimensional vector based on the text hash
        h = int(hashlib.md5(text.encode()).hexdigest(), 16)
        np.random.seed(h % (2**32))
        vector = np.random.randn(self.store.dimension).astype(np.float32)
        # Normalize
        norm = np.linalg.norm(vector)
        if norm > 0:
            vector = vector / norm
        return vector.tolist()

    def write_memory(self, fact: str):
        """
        Write policy: In a real system, an LLM extracts facts ("User likes coffee")
        from the chat log, which are then written here.
        """
        embedding = self._get_embedding(fact)
        self.store.add_memory(embedding, fact)
        
    def retrieve_context(self, query: str, top_k: int = 3) -> list[str]:
        """
        Retrieval policy: Extracts the top-k most semantically similar facts.
        """
        embedding = self._get_embedding(query)
        return self.store.search(embedding, top_k)
