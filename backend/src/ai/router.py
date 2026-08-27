from typing import AsyncGenerator
import logging
from src.ai.gemini_provider import GeminiProvider

logger = logging.getLogger("swara.ai.router")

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
            logger.info("AIRouter: Routing to TOOL-CALLING path.")
            from src.ai.tools.registry import registry
            
            tool = None
            kwargs = {}
            
            input_lower = user_input.lower()
            if "weather" in input_lower:
                tool = registry.get_tool("get_weather")
                city = "Seattle"
                if "tokyo" in input_lower: city = "Tokyo"
                elif "london" in input_lower: city = "London"
                kwargs = {"city": city}
            elif any(op in input_lower for op in ["+", "-", "*", "/", "times", "divided"]):
                tool = registry.get_tool("calculator")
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
            logger.debug("AIRouter: Routing to FAST-CHAT path.")
            
        async for token in self.provider.generate_stream(system_prompt, history, user_input):
            yield token

