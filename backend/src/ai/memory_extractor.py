import logging
import asyncio
import json
from typing import List, Optional, Tuple
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select
from sqlalchemy import and_

from src.ai.gemini_provider import GeminiProvider
from src.ai.memory_manager import MemoryManager
from src.models.memory import Memory

logger = logging.getLogger("swara.ai.memory_extractor")

SYSTEM_PROMPT = """
You are a memory extraction component for Swara AI.
Your job is to analyze the following conversation snippet and extract ONLY highly useful, long-term personal facts or preferences about the user.

Rules:
1. Extract ONLY facts, preferences, or tasks that are explicitly stated by the user.
2. If nothing is worth remembering long-term, output exactly: "NO_MEMORY"
3. Output each fact as a JSON object on a new line with these fields:
   - "content": the fact/preference/task
   - "type": one of [SEMANTIC, PREFERENCE, TASK, PROFILE, RELATIONSHIP, HEALTH, FINANCIAL, EPISODIC]
   - "importance": integer 1-10 (how important is this to remember)
   - "confidence": float 0.0-1.0 (how confident are you this is accurate)
   - "keywords": array of relevant keywords
   - "expires_in_days": null or number of days until this expires (e.g., 30 for temporary tasks)
   - "sensitivity": one of [NORMAL, SENSITIVE, RESTRICTED]
4. Do NOT output conversational filler.
5. Example output:
   {"content": "User prefers Kotlin for Android development", "type": "PREFERENCE", "importance": 7, "confidence": 0.9, "keywords": ["kotlin", "android", "development"], "expires_in_days": null, "sensitivity": "NORMAL"}
   {"content": "User has a dentist appointment on 2024-01-15", "type": "TASK", "importance": 8, "confidence": 0.95, "keywords": ["dentist", "appointment"], "expires_in_days": 30, "sensitivity": "SENSITIVE"}
"""

DUPLICATE_DETECTION_PROMPT = """
You are checking if a NEW memory conflicts with or duplicates EXISTING memories.

EXISTING MEMORIES:
{existing_memories}

NEW MEMORY CANDIDATE:
{new_memory}

Analyze and respond with a JSON object:
{
  "action": "INSERT" | "UPDATE" | "SKIP" | "CONFLICT",
  "existing_memory_id": "uuid-of-existing-if-update-or-conflict",
  "reason": "explanation of decision",
  "merged_content": "optional merged content if updating"
}

Rules:
- If the new memory is essentially the same fact as an existing one (semantically equivalent), return SKIP
- If the new memory adds detail or updates an existing fact (e.g., "I like Kotlin" -> "I prefer Kotlin over Java"), return UPDATE with merged_content
- If the new memory CONTRADICTS an existing fact (e.g., "I prefer Kotlin" vs "I prefer Java"), return CONFLICT
- If the new memory is completely new and unrelated, return INSERT
"""

async def _detect_duplicates_and_conflicts(
    manager: MemoryManager,
    new_memories: List[dict]
) -> List[dict]:
    """
    Check each new memory against existing memories for duplicates/conflicts.
    Returns list of memories with action decisions.
    """
    if not new_memories:
        return []
    
    # Get all existing memories for the user
    existing = await manager.get_memories(limit=500)
    if not existing:
        return [{"action": "INSERT", **m} for m in new_memories]
    
    existing_summaries = "\n".join([
        f"- ID: {m.id}, Type: {m.type}, Content: {m.content}, Importance: {m.importance_score}"
        for m in existing
    ])
    
    results = []
    for new_mem in new_memories:
        # Simple heuristic-based duplicate detection first (faster than LLM)
        content_lower = new_mem["content"].lower()
        is_duplicate = False
        duplicate_id = None
        
        for ex in existing:
            ex_lower = ex.content.lower()
            # Check for high similarity
            if content_lower in ex_lower or ex_lower in content_lower:
                # Check if it's a contradiction
                if any(neg in content_lower for neg in ["not ", "don't", "doesn't", "never", "hate", "dislike"]) != \
                   any(neg in ex_lower for neg in ["not ", "don't", "doesn't", "never", "hate", "dislike"]):
                    results.append({
                        "action": "CONFLICT",
                        "existing_memory_id": str(ex.id),
                        "reason": f"Contradicts existing memory: {ex.content}",
                        **new_mem
                    })
                    is_duplicate = True
                    break
                else:
                    # Similar content - check if new one has more detail
                    if len(new_mem["content"]) > len(ex.content) * 1.2:
                        results.append({
                            "action": "UPDATE",
                            "existing_memory_id": str(ex.id),
                            "reason": "New memory has more detail",
                            "merged_content": new_mem["content"],
                            **new_mem
                        })
                    else:
                        results.append({
                            "action": "SKIP",
                            "existing_memory_id": str(ex.id),
                            "reason": "Duplicate of existing memory",
                            **new_mem
                        })
                    is_duplicate = True
                    break
        
        if not is_duplicate:
            results.append({"action": "INSERT", **new_mem})
    
    return results

async def background_memory_extraction(
    db_session_factory, # Function or dependency to get a new DB session
    user_id: str,
    user_input: str,
    ai_response: str
):
    """
    Extracts facts from the interaction and stores them in the Memory database.
    Includes duplicate detection and conflict resolution.
    """
    try:
        provider = GeminiProvider()
        interaction = f"User: {user_input}\nSwara: {ai_response}"
        
        extracted_text = await provider.generate(SYSTEM_PROMPT, interaction)
        
        if not extracted_text or "NO_MEMORY" in extracted_text.upper():
            return
            
        # Parse JSON lines
        facts = []
        for line in extracted_text.strip().split("\n"):
            line = line.strip()
            if not line or "NO_MEMORY" in line.upper():
                continue
            try:
                fact = json.loads(line)
                # Validate required fields
                if all(k in fact for k in ["content", "type", "importance", "confidence", "keywords", "sensitivity"]):
                    facts.append(fact)
            except json.JSONDecodeError:
                logger.warning(f"Failed to parse memory extraction line: {line}")
                continue
        
        if not facts:
            return
            
        # Process with duplicate/conflict detection
        async for session in db_session_factory():
            manager = MemoryManager(session, user_id)
            
            # Detect duplicates and conflicts
            processed_facts = await _detect_duplicates_and_conflicts(manager, facts)
            
            for fact in processed_facts:
                action = fact.pop("action", "INSERT")
                existing_id = fact.pop("existing_memory_id", None)
                reason = fact.pop("reason", "")
                merged_content = fact.pop("merged_content", None)
                
                if action == "SKIP":
                    logger.info(f"Skipped duplicate memory for user {user_id}: {fact['content']}")
                    continue
                elif action == "CONFLICT":
                    logger.warning(f"Memory conflict for user {user_id}: {reason}")
                    # Store both but mark old as SUPERSEDED
                    if existing_id:
                        # Mark old as superseded
                        stmt = select(Memory).where(Memory.id == existing_id, Memory.user_id == user_id)
                        result = await session.execute(stmt)
                        old_mem = result.scalar_one_or_none()
                        if old_mem:
                            old_mem.status = "SUPERSEDED"
                            old_mem.updated_at = datetime.now(timezone.utc)
                    # Insert new with note
                    fact["content"] = f"[CONFLICT: {reason}] {fact['content']}"
                    await manager.add_memory(**fact)
                elif action == "UPDATE":
                    if existing_id and merged_content:
                        fact["content"] = merged_content
                        await manager.update_memory(existing_id, content=merged_content)
                        logger.info(f"Updated memory {existing_id} for user {user_id}: {reason}")
                    else:
                        await manager.add_memory(**fact)
                else:  # INSERT
                    await manager.add_memory(**fact)
                    logger.info(f"Extracted and saved memory for user {user_id}: {fact['content']}")
            
    except Exception as e:
        logger.error(f"Failed to extract memory in background: {e}", exc_info=True)
