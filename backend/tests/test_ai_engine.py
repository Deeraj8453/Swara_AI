import pytest
from src.ai.conversation_manager import ConversationManager
from src.ai.memory_manager import MemoryManager
from src.ai.router import AIRouter
from src.ai.safety import SafetyLayer

def test_conversation_manager_truncation():
    # 4 chars = 1 token
    manager = ConversationManager(max_tokens=20) 
    system_prompt = "SYS" # 0 tokens
    user_input = "NEW_" # 1 token
    
    # We have 19 tokens budget for history.
    history = [
        {"role": "user", "content": "A" * 40}, # 10 tokens
        {"role": "assistant", "content": "B" * 40}, # 10 tokens
        {"role": "user", "content": "C" * 36} # 9 tokens
    ]
    
    # The last two messages (B and C) take 19 tokens. 
    # A should be truncated.
    truncated = manager.truncate_history(history, user_input, system_prompt)
    
    assert len(truncated) == 2
    assert truncated[0]["content"].startswith("B")
    assert truncated[1]["content"].startswith("C")

def test_memory_manager_retrieval():
    manager = MemoryManager()
    manager.write_memory("Swara AI is a voice assistant built with FastAPI.")
    manager.write_memory("The user prefers dark mode.")
    manager.write_memory("The weather in Seattle is usually rainy.")
    
    # We retrieve using identical text to guarantee a hit since we use a deterministic hash embedder
    results = manager.retrieve_context("The user prefers dark mode.", top_k=1)
    
    assert len(results) == 1
    assert results[0] == "The user prefers dark mode."

from unittest.mock import patch

@pytest.mark.asyncio
@patch("src.ai.router.GeminiProvider")
async def test_ai_router_routing(mock_gemini, capsys):
    router = AIRouter()
    
    # Test chat route
    # Mock generate_stream to avoid API calls
    async def mock_stream(*args, **kwargs):
        yield "response"
        
    router.provider.generate_stream = mock_stream
    
    chunks = []
    async for chunk in router.route_and_stream("SYS", [], "Hello"):
        chunks.append(chunk)
        
    captured = capsys.readouterr()
    assert "AIRouter: Routing to FAST-CHAT path." in captured.out
    
    # Test tool route
    chunks = []
    async for chunk in router.route_and_stream("SYS", [], "What is the weather?"):
        chunks.append(chunk)
        
    captured = capsys.readouterr()
    assert "AIRouter: Routing to TOOL-CALLING path." in captured.out

def test_safety_layer():
    assert SafetyLayer.check_input("This is a safe sentence.") == True
    assert SafetyLayer.check_input("This is a dangerous action.") == False
    assert SafetyLayer.check_output("Some harmful content.") == False
