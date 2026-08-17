class SafetyLayer:
    """
    Safety hook to prevent harmful inputs and outputs.
    """
    
    # Very basic moderation list for the MVP.
    # In production, this would call Google Perspective API or OpenAI Moderation endpoint.
    BANNED_WORDS = {"harmful", "illegal", "dangerous", "violence"}
    
    @classmethod
    def check_input(cls, text: str) -> bool:
        """
        Returns False if the text violates safety policies.
        """
        text_lower = text.lower()
        for word in cls.BANNED_WORDS:
            if word in text_lower:
                return False
        return True
        
    @classmethod
    def check_output(cls, text: str) -> bool:
        """
        Returns False if the generated output violates safety policies.
        """
        return cls.check_input(text)
