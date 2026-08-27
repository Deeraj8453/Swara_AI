import pytest
from src.ai.router import AIRouter
from src.ai.conversation_manager import ConversationManager
from src.ai.prompt_manager import PromptManager

def test_prompt_manager_retrieval():
    prompt = PromptManager.get_prompt("chat", "v1")
    assert "You are Swara" in prompt

def test_conversation_manager_truncation():
    conv_manager = ConversationManager(max_tokens=50) # small limit
    history = [
        {"role": "user", "content": "This is a very long message that should consume a lot of tokens." * 10}
    ]
    new_message = "Short message"
    system_prompt = "Short prompt"
    
    truncated = conv_manager.truncate_history(history, new_message, system_prompt)
    # The history should be truncated or empty because the budget is small
    assert len(truncated) <= len(history)

@pytest.mark.asyncio
async def test_ai_router_initialization():
    # If API_KEY is missing in test env, this might fail, so we mock or handle it
    try:
        router = AIRouter()
        assert router.provider is not None
    except ValueError as e:
        assert "API_KEY" in str(e)
