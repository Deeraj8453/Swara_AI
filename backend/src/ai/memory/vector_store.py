from collections import defaultdict
from typing import Optional
import faiss
import numpy as np


class FAISSMemoryStore:
    """
    Per-user isolated FAISS vector store.
    Maintains separate FAISS indexes keyed by user_id so embeddings never leak across users.
    """

    def __init__(self, dimension: int = 1536):
        self.dimension = dimension
        self._indexes: dict[str, faiss.IndexFlatL2] = defaultdict(lambda: faiss.IndexFlatL2(self.dimension))
        self._documents: dict[str, list[str]] = defaultdict(list)

    def add_memory(self, embedding: list[float], text: str, user_id: str = "default"):
        vector = np.array([embedding], dtype=np.float32)
        self._indexes[user_id].add(vector)
        self._documents[user_id].append(text)

    def search(self, query_embedding: list[float], top_k: int = 5, user_id: str = "default") -> list[str]:
        index = self._indexes.get(user_id)
        docs = self._documents.get(user_id)
        if index is None or docs is None or index.ntotal == 0:
            return []
        vector = np.array([query_embedding], dtype=np.float32)
        _, indices = index.search(vector, min(top_k, index.ntotal))
        results: list[str] = []
        for idx in indices[0]:
            if idx != -1 and idx < len(docs):
                results.append(docs[idx])
        return results

    def clear_user(self, user_id: str) -> None:
        self._indexes.pop(user_id, None)
        self._documents.pop(user_id, None)


memory_store = FAISSMemoryStore()
