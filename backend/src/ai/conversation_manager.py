class ConversationManager:
    """
    Manages the conversation history array and token budgets.
    Uses simple character-count heuristics for tokens (e.g. 4 chars = 1 token).
    """
    def __init__(self, max_tokens: int = 4000):
        self.max_tokens = max_tokens
        
    def _estimate_tokens(self, text: str) -> int:
        return len(text) // 4
        
    def truncate_history(self, history: list[dict], new_user_input: str, system_prompt: str = "") -> list[dict]:
        """
        Truncates the history so that system_prompt + history + new_user_input fits in max_tokens.
        Prioritizes keeping recent messages.
        """
        budget = self.max_tokens - self._estimate_tokens(system_prompt) - self._estimate_tokens(new_user_input)
        
        truncated_history = []
        current_tokens = 0
        
        # Iterate backwards to keep the most recent context
        for msg in reversed(history):
            msg_tokens = self._estimate_tokens(msg["content"])
            if current_tokens + msg_tokens > budget:
                break
            truncated_history.insert(0, msg)
            current_tokens += msg_tokens
            
        return truncated_history
