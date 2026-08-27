import logging
import asyncio
from sqlalchemy.ext.asyncio import AsyncSession
from src.ai.gemini_provider import GeminiProvider
from src.ai.memory_manager import MemoryManager

logger = logging.getLogger("swara.ai.memory_extractor")

SYSTEM_PROMPT = """
You are a memory extraction component for Swara AI.
Your job is to analyze the following conversation snippet and extract ONLY highly useful, long-term personal facts or preferences about the user.

Rules:
1. Extract ONLY facts, preferences, or tasks that are explicitly stated by the user.
2. If nothing is worth remembering long-term, output exactly: "NO_MEMORY"
3. Output each fact on a new line. Keep them concise, e.g., "User prefers the Kotlin programming language."
4. Do NOT output conversational filler.
"""

async def background_memory_extraction(
    db_session_factory, # Function or dependency to get a new DB session
    user_id: str,
    user_input: str,
    ai_response: str
):
    """
    Extracts facts from the interaction and stores them in the Memory database.
    Because this runs in the background, we must create our own DB session.
    """
    try:
        provider = GeminiProvider()
        interaction = f"User: {user_input}\nSwara: {ai_response}"
        
        extracted_text = await provider.generate(SYSTEM_PROMPT, interaction)
        
        if not extracted_text or "NO_MEMORY" in extracted_text.upper():
            return
            
        facts = [line.strip() for line in extracted_text.split("\n") if line.strip() and "NO_MEMORY" not in line]
        
        if not facts:
            return
            
        # We need a new session since the original request session might be closed
        async for session in db_session_factory():
            manager = MemoryManager(session, user_id)
            for fact in facts:
                # Add to DB
                await manager.add_memory(content=fact, memory_type="SEMANTIC", importance_score=2)
                logger.info(f"Extracted and saved memory for user {user_id}: {fact}")
                
    except Exception as e:
        logger.error(f"Failed to extract memory in background: {e}", exc_info=True)
