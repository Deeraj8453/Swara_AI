import faiss
import numpy as np

class FAISSMemoryStore:
    def __init__(self, dimension: int = 1536):
        self.dimension = dimension
        # Using L2 distance
        self.index = faiss.IndexFlatL2(self.dimension)
        self.documents = []

    def add_memory(self, embedding: list[float], text: str):
        vector = np.array([embedding], dtype=np.float32)
        self.index.add(vector)
        self.documents.append(text)

    def search(self, query_embedding: list[float], top_k: int = 5) -> list[str]:
        if self.index.ntotal == 0:
            return []
        vector = np.array([query_embedding], dtype=np.float32)
        distances, indices = self.index.search(vector, top_k)
        results = []
        for idx in indices[0]:
            if idx != -1 and idx < len(self.documents):
                results.append(self.documents[idx])
        return results

memory_store = FAISSMemoryStore()
