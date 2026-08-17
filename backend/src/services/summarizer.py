from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select
from src.models.conversation import Conversation, Message
from src.ai.gemini_provider import GeminiProvider

async def summarize_conversation_job(conversation_id: str, db: AsyncSession):
    """
    Background job to summarize a conversation after N turns.
    """
    # Fetch conversation and messages
    result = await db.execute(select(Conversation).where(Conversation.id == conversation_id))
    conversation = result.scalar_one_or_none()
    
    if not conversation:
        return
        
    msg_result = await db.execute(
        select(Message)
        .where(Message.conversation_id == conversation_id)
        .order_by(Message.created_at)
    )
    messages = msg_result.scalars().all()
    
    # We only summarize if there are enough messages
    if len(messages) < 5:
        return
        
    chat_text = "\n".join([f"{m.role}: {m.content}" for m in messages])
    
    try:
        provider = GeminiProvider()
        system_prompt = "You are an AI that summarizes conversations into 1-2 short sentences."
        
        # We can just collect the stream
        summary_chunks = []
        async for chunk in provider.generate_stream(system_prompt, [], chat_text):
            summary_chunks.append(chunk)
            
        summary = "".join(summary_chunks).strip()
        conversation.summary = summary
        
        # We could also generate a title similarly
        title_chunks = []
        async for chunk in provider.generate_stream("Generate a 3-5 word title for this conversation.", [], chat_text):
            title_chunks.append(chunk)
            
        conversation.title = "".join(title_chunks).strip()
        
        await db.commit()
    except Exception as e:
        print(f"Summarization job failed: {e}")
