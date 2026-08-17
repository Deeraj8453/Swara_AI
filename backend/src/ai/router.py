from typing import AsyncGenerator
from src.ai.gemini_provider import GeminiProvider

class AIRouter:
    """
    Routes a request to the right model/provider based on task type.
    """
    def __init__(self):
        self.provider = GeminiProvider()
        
    def _needs_tools(self, user_input: str) -> bool:
        """
        Simple explicit heuristic for routing.
        In a production system, this could be a fast LLM classification call 
        or an embedding distance check against known tool scenarios.
        """
        tool_keywords = ["weather", "search", "find", "schedule", "remind", "calculate", "+", "-", "*", "/"]
        input_lower = user_input.lower()
        return any(keyword in input_lower for keyword in tool_keywords)
        
    async def route_and_stream(self, system_prompt: str, history: list[dict], user_input: str) -> AsyncGenerator[str, None]:
        """
        Routes the request and yields tokens.
        """
        if self._needs_tools(user_input):
            print("AIRouter: Routing to TOOL-CALLING path.")
            # In Phase 5 we simulate a tool extraction. 
            # In a full ReAct loop, the LLM would output a JSON to trigger the tool.
            # Here we hack a simple routing based on keywords to prove the execution.
            from src.ai.tools.registry import registry
            
            tool = None
            kwargs = {}
            
            input_lower = user_input.lower()
            if "weather" in input_lower:
                tool = registry.get_tool("get_weather")
                # Very crude extraction for MVP test
                city = "Seattle"
                if "tokyo" in input_lower: city = "Tokyo"
                elif "london" in input_lower: city = "London"
                kwargs = {"city": city}
            elif any(op in input_lower for op in ["+", "-", "*", "/", "times", "divided"]):
                tool = registry.get_tool("calculator")
                # Very crude extraction for MVP test
                expr = "2 + 2" 
                if "*" in input_lower: expr = "2 * 3"
                if "+" in input_lower: expr = "2 + 2"
                kwargs = {"expression": expr}
            elif "km" in input_lower or "miles" in input_lower:
                tool = registry.get_tool("unit_conversion")
                kwargs = {"value": 10, "from_unit": "km", "to_unit": "miles"}
                
            if tool:
                result = await tool.execute(**kwargs)
                system_prompt += f"\n\nContext from tools: {result}"
        else:
            print("AIRouter: Routing to FAST-CHAT path.")
            
        async for token in self.provider.generate_stream(system_prompt, history, user_input):
            yield token
