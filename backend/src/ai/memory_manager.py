import hashlib
import numpy as np
from typing import List, Optional, Tuple
from datetime import datetime, timezone
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import or_, and_, func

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

    def _cosine_similarity(self, a: np.ndarray, b: np.ndarray) -> float:
        """Compute cosine similarity between two vectors."""
        norm_a = np.linalg.norm(a)
        norm_b = np.linalg.norm(b)
        if norm_a == 0 or norm_b == 0:
            return 0.0
        return float(np.dot(a, b) / (norm_a * norm_b))

    async def add_memory(
        self,
        content: str,
        memory_type: str = "SEMANTIC",
        importance_score: int = 5,
        confidence: float = 1.0,
        source: str = "USER_STATED",
        keywords: Optional[List[str]] = None,
        expires_at: Optional[datetime] = None,
        summary: Optional[str] = None
    ) -> Memory:
        """
        Creates a new memory.
        """
        embedding = self._get_embedding(content)
        memory = Memory(
            user_id=self.user_id,
            type=memory_type,
            content=content,
            summary=summary,
            embedding=embedding,
            importance_score=importance_score,
            confidence=str(confidence),
            source=source,
            keywords=keywords or [],
            expires_at=expires_at,
            status="ACTIVE",
            version=1
        )
        self.db.add(memory)
        await self.db.commit()
        await self.db.refresh(memory)
        return memory

    async def get_memories(
        self,
        limit: int = 100,
        page: int = 1,
        memory_type: Optional[str] = None,
        status: Optional[str] = None,
        sensitivity: Optional[str] = None
    ) -> List[Memory]:
        """
        Fetches memories for the user with pagination and filtering.
        """
        offset = (page - 1) * limit
        stmt = select(Memory).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        
        if memory_type:
            stmt = stmt.where(Memory.type == memory_type)
        if status:
            stmt = stmt.where(Memory.status == status)
        # Note: sensitivity filtering would require joining with a sensitivity mapping
        # For now, we filter by type which correlates with sensitivity
        
        stmt = stmt.order_by(Memory.created_at.desc()).offset(offset).limit(limit)
        result = await self.db.execute(stmt)
        return result.scalars().all() # type: ignore

    async def get_memory(self, memory_id: str) -> Optional[Memory]:
        """Get a single memory by ID."""
        stmt = select(Memory).where(
            Memory.id == memory_id,
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        result = await self.db.execute(stmt)
        return result.scalar_one_or_none()

    async def get_total_count(
        self,
        memory_type: Optional[str] = None,
        status: Optional[str] = None
    ) -> int:
        """Get total count of memories for pagination."""
        stmt = select(func.count(Memory.id)).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        if memory_type:
            stmt = stmt.where(Memory.type == memory_type)
        if status:
            stmt = stmt.where(Memory.status == status)
        result = await self.db.execute(stmt)
        return result.scalar() or 0

    async def search_memories(
        self,
        query: str,
        top_k: int = 3,
        memory_type: Optional[str] = None,
        min_similarity: float = 0.0
    ) -> List[Tuple[Memory, float]]:
        """
        Performs semantic search over the user's isolated memories.
        Returns list of (memory, similarity_score) tuples.
        """
        query_embedding = np.array(self._get_embedding(query), dtype=np.float32)
        
        # 1. Fetch all candidate memories for the user
        stmt = select(Memory).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False,
            Memory.status == "ACTIVE"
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
                similarity = self._cosine_similarity(query_embedding, mem_emb)
                if similarity >= min_similarity:
                    scored_memories.append((similarity, mem))
            else:
                # If no embedding, use keyword matching as fallback
                query_tokens = set(query.lower().split())
                mem_tokens = set(mem.content.lower().split())
                if mem.keywords:
                    mem_tokens.update(k.lower() for k in mem.keywords)
                overlap = len(query_tokens & mem_tokens)
                if mem_tokens:
                    similarity = overlap / len(mem_tokens)
                    if similarity >= min_similarity:
                        scored_memories.append((similarity, mem))
        
        # 3. Sort by score (descending) and importance score, then return top_k
        scored_memories.sort(key=lambda x: (x[0], x[1].importance_score), reverse=True)
        return scored_memories[:top_k]

    async def update_memory(
        self,
        memory_id: str,
        content: Optional[str] = None,
        summary: Optional[str] = None,
        importance_score: Optional[int] = None,
        confidence: Optional[float] = None,
        keywords: Optional[List[str]] = None,
        expires_at: Optional[datetime] = None,
        expected_version: int = 1
    ) -> Optional[Memory]:
        """
        Updates a memory with optimistic locking via version.
        Returns updated memory or None if not found/version mismatch.
        """
        stmt = select(Memory).where(
            Memory.id == memory_id,
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        result = await self.db.execute(stmt)
        memory = result.scalar_one_or_none()
        
        if not memory:
            return None
        if memory.version != expected_version:
            raise ValueError(f"Version conflict: expected {expected_version}, found {memory.version}")
        
        if content is not None:
            memory.content = content
            memory.embedding = self._get_embedding(content)
        if summary is not None:
            memory.summary = summary
        if importance_score is not None:
            memory.importance_score = importance_score
        if confidence is not None:
            memory.confidence = str(confidence)
        if keywords is not None:
            memory.keywords = keywords
        if expires_at is not None:
            memory.expires_at = expires_at
        
        memory.version += 1
        memory.updated_at = datetime.now(timezone.utc)
        
        await self.db.commit()
        await self.db.refresh(memory)
        return memory

    async def delete_memory(self, memory_id: str, hard_delete: bool = False) -> bool:
        """
        Deletes a memory (soft delete by default).
        """
        stmt = select(Memory).where(
            Memory.id == memory_id,
            Memory.user_id == self.user_id
        )
        result = await self.db.execute(stmt)
        memory = result.scalar_one_or_none()
        if memory:
            if hard_delete:
                await self.db.delete(memory)
            else:
                memory.is_deleted = True
                memory.status = "DELETED"
                memory.updated_at = datetime.now(timezone.utc)
            await self.db.commit()
            return True
        return False

    async def restore_memory(self, memory_id: str) -> Optional[Memory]:
        """
        Restores a soft-deleted memory.
        """
        stmt = select(Memory).where(
            Memory.id == memory_id,
            Memory.user_id == self.user_id,
            Memory.is_deleted == True
        )
        result = await self.db.execute(stmt)
        memory = result.scalar_one_or_none()
        if memory:
            memory.is_deleted = False
            memory.status = "ACTIVE"
            memory.updated_at = datetime.now(timezone.utc)
            await self.db.commit()
            await self.db.refresh(memory)
            return memory
        return None

    async def delete_all_memories(self, hard_delete: bool = False) -> int:
        """
        Deletes all memories for the user.
        """
        stmt = select(Memory).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        result = await self.db.execute(stmt)
        memories = result.scalars().all()
        count = len(memories)
        for mem in memories:
            if hard_delete:
                await self.db.delete(mem)
            else:
                mem.is_deleted = True
                mem.status = "DELETED"
                mem.updated_at = datetime.now(timezone.utc)
        if count > 0:
            await self.db.commit()
        return count

    async def get_stats(self) -> dict:
        """Get memory statistics for the user."""
        # Total count
        total_stmt = select(func.count(Memory.id)).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        total_result = await self.db.execute(total_stmt)
        total = total_result.scalar() or 0
        
        # By type
        type_stmt = select(Memory.type, func.count(Memory.id)).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        ).group_by(Memory.type)
        type_result = await self.db.execute(type_stmt)
        by_type = {row[0]: row[1] for row in type_result.all()}
        
        # By sensitivity (derived from type)
        sensitivity_map = {
            "WORKING": "NORMAL",
            "EPISODIC": "NORMAL",
            "SEMANTIC": "NORMAL",
            "PREFERENCE": "NORMAL",
            "TASK": "SENSITIVE",
            "PROFILE": "SENSITIVE",
            "RELATIONSHIP": "SENSITIVE",
            "HEALTH": "RESTRICTED",
            "FINANCIAL": "RESTRICTED"
        }
        by_sensitivity = {}
        for t, count in by_type.items():
            sens = sensitivity_map.get(t, "NORMAL")
            by_sensitivity[sens] = by_sensitivity.get(sens, 0) + count
        
        # Oldest/newest
        oldest_stmt = select(Memory.created_at).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        ).order_by(Memory.created_at.asc()).limit(1)
        oldest_result = await self.db.execute(oldest_stmt)
        oldest = oldest_result.scalar()
        
        newest_stmt = select(Memory.created_at).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        ).order_by(Memory.created_at.desc()).limit(1)
        newest_result = await self.db.execute(newest_stmt)
        newest = newest_result.scalar()
        
        return {
            "total_memories": total,
            "by_type": by_type,
            "by_sensitivity": by_sensitivity,
            "oldest_memory": oldest.isoformat() if oldest else None,
            "newest_memory": newest.isoformat() if newest else None
        }

    async def increment_access_count(self, memory_id: str) -> bool:
        """Increment access count and update last_accessed_at."""
        stmt = select(Memory).where(
            Memory.id == memory_id,
            Memory.user_id == self.user_id,
            Memory.is_deleted == False
        )
        result = await self.db.execute(stmt)
        memory = result.scalar_one_or_none()
        if memory:
            memory.access_count += 1
            memory.last_accessed_at = datetime.now(timezone.utc)
            await self.db.commit()
            return True
        return False

    async def cleanup_expired_memories(self) -> int:
        """Mark expired memories as EXPIRED status."""
        now = datetime.now(timezone.utc)
        stmt = select(Memory).where(
            Memory.user_id == self.user_id,
            Memory.is_deleted == False,
            Memory.status == "ACTIVE",
            Memory.expires_at != None,
            Memory.expires_at < now
        )
        result = await self.db.execute(stmt)
        memories = result.scalars().all()
        count = len(memories)
        for mem in memories:
            mem.status = "EXPIRED"
            mem.updated_at = now
        if count > 0:
            await self.db.commit()
        return count
