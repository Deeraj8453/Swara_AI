import logging
import json
import re
from datetime import datetime, timezone
from typing import List

from sqlalchemy.future import select

from src.ai.gemini_provider import GeminiProvider
from src.ai.memory_manager import MemoryManager
from src.db.session import AsyncSessionLocal
from src.models.memory import Memory

logger = logging.getLogger("swara.ai.memory_extractor")

_SENSITIVE_PATTERN = re.compile(
    r"\b(otp|pin|cvv|password|passcode|secret\s*key|card\s*number|aadhaar|pan\s*number|bank\s*account)\b",
    re.IGNORECASE,
)

SYSTEM_PROMPT = """
You are a memory extraction component for Swara AI.
Your job is to analyze the following conversation snippet and extract ONLY highly useful, long-term personal facts or preferences about the user.

Rules:
1. Extract ONLY facts, preferences, or tasks that are explicitly stated by the user.
2. NEVER store passwords, OTPs, PINs, CVVs, card numbers, or government ID numbers.
3. If nothing is worth remembering long-term, output exactly: "NO_MEMORY"
4. Output each fact as a JSON object on a new line with these fields:
   - "content": the fact/preference/task
   - "type": one of [SEMANTIC, PREFERENCE, TASK, PROFILE, RELATIONSHIP, HEALTH, FINANCIAL, EPISODIC]
   - "importance": integer 1-10
   - "confidence": float 0.0-1.0
   - "keywords": array of relevant keywords
   - "expires_in_days": null or number of days until this expires
   - "sensitivity": one of [NORMAL, SENSITIVE, RESTRICTED]
5. Do NOT output conversational filler.
"""


def _contains_sensitive_secret(text: str) -> bool:
    return bool(_SENSITIVE_PATTERN.search(text or ""))


async def _detect_duplicates_and_conflicts(
    manager: MemoryManager,
    new_memories: List[dict],
) -> List[dict]:
    """
    Check each new memory against existing memories for duplicates/conflicts.
    """
    if not new_memories:
        return []

    existing = await manager.get_memories(limit=500)
    if not existing:
        return [{"action": "INSERT", **m} for m in new_memories]

    results = []
    for new_mem in new_memories:
        content_lower = new_mem["content"].lower()
        is_duplicate = False

        for ex in existing:
            ex_lower = ex.content.lower()
            if content_lower in ex_lower or ex_lower in content_lower:
                if any(neg in content_lower for neg in ["not ", "don't", "doesn't", "never", "hate", "dislike"]) != \
                   any(neg in ex_lower for neg in ["not ", "don't", "doesn't", "never", "hate", "dislike"]):
                    results.append({
                        "action": "CONFLICT",
                        "existing_memory_id": str(ex.id),
                        "reason": f"Contradicts existing memory: {ex.content}",
                        **new_mem,
                    })
                    is_duplicate = True
                    break
                else:
                    if len(new_mem["content"]) > len(ex.content) * 1.2:
                        results.append({
                            "action": "UPDATE",
                            "existing_memory_id": str(ex.id),
                            "reason": "New memory has more detail",
                            "merged_content": new_mem["content"],
                            **new_mem,
                        })
                    else:
                        results.append({
                            "action": "SKIP",
                            "existing_memory_id": str(ex.id),
                            "reason": "Duplicate of existing memory",
                            **new_mem,
                        })
                    is_duplicate = True
                    break

        if not is_duplicate:
            results.append({"action": "INSERT", **new_mem})

    return results


async def background_memory_extraction(
    db_session_factory,
    user_id: str,
    user_input: str,
    ai_response: str,
):
    """
    Extracts non-secret long-term facts from the interaction and stores them in Memory.
    Skips cleanly when no LLM API key is configured.
    """
    try:
        if _contains_sensitive_secret(user_input):
            logger.info("Skipping memory extraction: input may contain sensitive secret/credential")
            return

        provider = GeminiProvider()
        if not provider.is_configured:
            return

        interaction = f"User: {user_input}\nSwara: {ai_response}"
        extracted_text = await provider.generate(SYSTEM_PROMPT, interaction)

        if not extracted_text or "NO_MEMORY" in extracted_text.upper():
            return

        facts = []
        for line in extracted_text.strip().split("\n"):
            line = line.strip()
            if not line or "NO_MEMORY" in line.upper():
                continue
            try:
                fact = json.loads(line)
                required = ["content", "type", "importance", "confidence", "keywords", "sensitivity"]
                if all(k in fact for k in required) and not _contains_sensitive_secret(fact["content"]):
                    facts.append(fact)
            except json.JSONDecodeError:
                logger.warning("Failed to parse memory extraction line: %s", line)
                continue

        if not facts:
            return

        async with AsyncSessionLocal() as session:
            manager = MemoryManager(session, user_id)
            processed_facts = await _detect_duplicates_and_conflicts(manager, facts)

            for fact in processed_facts:
                action = fact.pop("action", "INSERT")
                existing_id = fact.pop("existing_memory_id", None)
                reason = fact.pop("reason", "")
                merged_content = fact.pop("merged_content", None)

                # Map extractor payload keys cleanly to MemoryManager.add_memory signature
                mem_kwargs = {
                    "content": fact["content"],
                    "memory_type": fact.get("type", "SEMANTIC"),
                    "importance_score": int(fact.get("importance", 5)),
                    "confidence": float(fact.get("confidence", 0.8)),
                    "keywords": fact.get("keywords", []),
                }

                if action == "SKIP":
                    continue
                elif action == "CONFLICT":
                    if existing_id:
                        stmt = select(Memory).where(Memory.id == existing_id, Memory.user_id == user_id)
                        result = await session.execute(stmt)
                        old_mem = result.scalar_one_or_none()
                        if old_mem:
                            old_mem.status = "SUPERSEDED"
                            old_mem.updated_at = datetime.now(timezone.utc)
                    mem_kwargs["content"] = f"[CONFLICT: {reason}] {mem_kwargs['content']}"
                    await manager.add_memory(**mem_kwargs)
                elif action == "UPDATE" and existing_id and merged_content:
                    await manager.update_memory(existing_id, content=merged_content)
                else:
                    await manager.add_memory(**mem_kwargs)
    except Exception as e:
        logger.error("Failed to extract memory in background: %s", e, exc_info=True)
