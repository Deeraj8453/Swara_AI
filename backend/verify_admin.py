import asyncio
from src.ai.prompt_manager import PromptManager

def test_prompts():
    print("Loading prompts...")
    prompts = PromptManager.get_all_prompts()
    print("Current chat prompt v1:", prompts["chat"]["v1"])
    
    print("Updating chat prompt v1...")
    PromptManager.update_prompt("chat", "v1", "You are Swara AI (Admin Live Edited version).")
    
    print("Re-fetching chat prompt v1 (should not require restart)...")
    updated = PromptManager.get_prompt("chat", "v1")
    print("Updated prompt:", updated)
    
    assert "Admin Live Edited" in updated, "Prompt update failed!"
    print("Verification passed!")

if __name__ == "__main__":
    test_prompts()
