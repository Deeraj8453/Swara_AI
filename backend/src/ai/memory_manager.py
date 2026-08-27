import hashlib
import numpy as np
from typing import List, Optional
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import or_

from src.models.memory import Memory

class MemoryManager:
    """
    Manages long-term memory with strict user isolation via PostgreSQL + SQLAlchemy.
    Uses in-memory NumPy for fast, isolated semantic search over the user's memories.
    """
    def __init__(self, db: AsyncSession, user_id: str):
        self.db = db
        self.user_id = user_id
        
    def _get_embedding(self, text: str) -> list[float]:
        """
        Deterministic dummy embedding using a hash for predictable unit tests.
        In production, this should call an embedding API.
        """
        h = int(hashlib.md5(text.encode()).hexdigest(), 16)
        np.random.seed(h % (2**32))
        vector = np.random.randn(1536).astype(np.float32)
        norm = np.linalg.norm(vector)
        if norm > 0:
            vector = vector / norm
        return vector.tolist()

    async def add_memory(self, content: str, memory_type: str = "SEMANTIC", importance_score: int = 1) -> Memory:
        """
        Creates a new memory.
        """
        embedding = self._get_embedding(content)
        memory = Memory(
            user_id=self.user_id,
            type=memory_type,
            content=content,
            embedding=embedding,
            importance_score=importance_score
        )
        self.db.add(memory)
        await self.db.commit()
        await self.db.refresh(memory)
        return memory

    async def get_memories(self, limit: int = 100) -> List[Memory]:
        """
        Fetches all non-deleted memories for the user.
        """
        stmt = select(Memory).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        ).order_by(Memory.created_at.desc()).limit(limit)
        result = await self.db.execute(stmt)
        return result.scalars().all() # type: ignore

    async def search_memories(self, query: str, top_k: int = 3, memory_type: Optional[str] = None) -> List[Memory]:
        """
        Performs semantic search over the user's isolated memories.
        """
        query_embedding = np.array(self._get_embedding(query), dtype=np.float32)
        
        # 1. Fetch all candidate memories for the user
        stmt = select(Memory).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        if memory_type:
            stmt = stmt.where(Memory.type == memory_type)
            
        result = await self.db.execute(stmt)
        memories = result.scalars().all()
        
        if not memories:
            return []
            
        # 2. Perform instantaneous NumPy cosine similarity
        scored_memories = []
        for mem in memories:
            if mem.embedding:
                mem_emb = np.array(mem.embedding, dtype=np.float32)
                # Compute cosine similarity
                similarity = np.dot(query_embedding, mem_emb) / (np.linalg.norm(query_embedding) * np.linalg.norm(mem_emb))
                scored_memories.append((similarity, mem))
                
        # 3. Sort by score (descending) and importance score, then return top_k
        scored_memories.sort(key=lambda x: (x[0], x[1].importance_score), reverse=True)
        return [mem for score, mem in scored_memories[:top_k]]

    async def delete_memory(self, memory_id: str) -> bool:
        """
        Soft-deletes a specific memory belonging to the user.
        """
        stmt = select(Memory).where(
            Memory.id == memory_id,
            Memory.user_id == self.user_id
        )
        result = await self.db.execute(stmt)
        memory = result.scalar_one_or_none()
        if memory:
            memory.is_deleted = True
            await self.db.commit()
            return True
        return False
        
    async def delete_all_memories(self) -> int:
        """
        Soft-deletes all memories for the user.
        """
        stmt = select(Memory).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        result = await self.db.execute(stmt)
        memories = result.scalars().all()
        count = len(memories)
        for mem in memories:
            mem.is_deleted = True
        if count > 0:
            await self.db.commit()
        return count
