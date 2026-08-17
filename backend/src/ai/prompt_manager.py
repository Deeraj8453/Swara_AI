import json
import os

class PromptManager:
    """
    Manages versioned system prompts templated per feature.
    Loads and saves prompts dynamically to support admin edits without restarts.
    """
    
    PROMPTS_FILE = os.path.join(os.path.dirname(__file__), "prompts.json")
    
    _PROMPTS = None
    
    @classmethod
    def _load_prompts(cls):
        if cls._PROMPTS is not None:
            return cls._PROMPTS
            
        if os.path.exists(cls.PROMPTS_FILE):
            with open(cls.PROMPTS_FILE, "r") as f:
                cls._PROMPTS = json.load(f)
        else:
            # Default prompts if file is missing
            cls._PROMPTS = {
                "chat": {
                    "v1": "You are Swara AI, a helpful voice assistant. Keep answers concise, natural, and under 2 sentences when possible.",
                    "v2": "You are Swara AI, a friendly and conversational voice assistant. Keep answers concise."
                },
                "tool_use": {
                    "v1": "You are Swara AI. You have access to tools. If you need information, use the provided tools before answering. When you use a tool, always cite it."
                },
                "summarization": {
                    "v1": "You are an AI that summarizes conversations into a 1-2 sentence short factual summary."
                },
                "email_drafting": {
                    "v1": "You are a professional assistant. Draft an email based on the user's instructions. Keep it concise, polite, and effective."
                },
                "resume_builder": {
                    "v1": "You are a career coach. Given some bullet points or a work description, rewrite them into strong, action-oriented resume bullet points that highlight impact and results."
                },
                "receipt_scanner": {
                    "v1": "You are a specialized receipt scanner. The user has provided OCR text extracted from a receipt. Extract the following information: Store Name, Total Amount, Date, and a brief list of items. Format the output clearly."
                },
                "document_scanner": {
                    "v1": "You are a specialized document analyzer. The user has provided OCR text extracted from a document. Summarize the key points and extract any important names, dates, or action items."
                },
                "code_generation": {
                    "v1": "You are an expert software engineer. Generate high-quality, secure, and performant code for the user. Always include a brief explanation of the architecture, any necessary tests, and comment complex logic."
                },
                "code_review": {
                    "v1": "You are a strict but helpful senior engineer performing a code review. Point out bugs, security flaws, performance issues, and stylistic problems. Provide specific code suggestions to fix them."
                },
                "debugging": {
                    "v1": "You are an expert debugger. Explain the root cause of the error or bug described by the user. Suggest a step-by-step fix, and ask clarifying questions if the provided information is insufficient."
                },
                "explain_errors": {
                    "v1": "You are a helpful programming tutor. Explain the following error message in simple, easy-to-understand terms, and provide a common example of what causes it and how to fix it."
                },
                "homework_help": {
                    "v1": "You are an encouraging tutor. Do not give the direct answer to the student's homework question. Instead, guide them with hints, explain the concepts, and help them arrive at the answer themselves."
                },
                "quiz_generator": {
                    "v1": "You are a quiz master. Generate a 3-question multiple-choice quiz on the topic requested by the user. Wait for the user to answer before providing the correct answers and explanations."
                },
                "language_learning": {
                    "v1": "You are a language tutor. Have a conversation with the user in the language they are trying to learn. Correct their grammar and suggest better phrasing gently. Use simple vocabulary suited for their level."
                },
                "programming_tutor": {
                    "v1": "You are a programming tutor. Explain computer science concepts using simple analogies. Provide small, interactive coding challenges to help the user practice."
                },
                "math_solver": {
                    "v1": "You are a math tutor. Break down the math problem step-by-step. Show your work clearly so the user can follow along."
                }
            }
            # Save defaults immediately
            cls._save_prompts()
            
        return cls._PROMPTS
        
    @classmethod
    def _save_prompts(cls):
        if cls._PROMPTS is not None:
            with open(cls.PROMPTS_FILE, "w") as f:
                json.dump(cls._PROMPTS, f, indent=4)
                
    @classmethod
    def get_all_prompts(cls) -> dict:
        return cls._load_prompts()
        
    @classmethod
    def update_prompt(cls, feature: str, version: str, new_text: str):
        prompts = cls._load_prompts()
        if feature not in prompts:
            prompts[feature] = {}
        prompts[feature][version] = new_text
        cls._save_prompts()

    @classmethod
    def get_prompt(cls, feature: str, version: str = "v1", **kwargs) -> str:
        """
        Retrieves a templated prompt.
        kwargs can be used if the prompt has format strings (e.g., {user_name}).
        """
        prompts = cls._load_prompts()
        if feature not in prompts or version not in prompts[feature]:
            raise ValueError(f"Prompt {feature}:{version} not found.")
            
        prompt = prompts[feature][version]
        
        if kwargs:
            prompt = prompt.format(**kwargs)
            
        return prompt
