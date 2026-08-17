from src.ai.tools.base import BaseTool
from src.ai.tools.calculator import CalculatorTool
from src.ai.tools.converter import UnitConversionTool
from src.ai.tools.weather import WeatherTool
from src.ai.tools.device_actions import AlarmTool, TimerTool
from src.ai.tools.github import GitHubTool
from src.ai.tools.sql import SQLAssistantTool
from src.ai.tools.api_builder import APIBuilderTool
from src.ai.tools.stubs import (
    WebSearchTool, NewsTool, WikipediaTool, MapsTool,
    CurrencyTool, DictionaryTool, SportsTool, FlightTool, HotelTool
)

class ToolRegistry:
    """
    Registers and retrieves tools for the LLM.
    """
    def __init__(self):
        self._tools = {}
        
    def register(self, tool: BaseTool):
        self._tools[tool.name] = tool
        
    def get_tool(self, name: str) -> BaseTool:
        return self._tools.get(name)
        
    def get_all_schemas(self) -> list[dict]:
        return [t.schema for t in self._tools.values()]

# Global registry instance
registry = ToolRegistry()

# Active Tools
registry.register(CalculatorTool())
registry.register(UnitConversionTool())
registry.register(WeatherTool())
registry.register(AlarmTool())
registry.register(TimerTool())
registry.register(GitHubTool())
registry.register(SQLAssistantTool())
registry.register(APIBuilderTool())

# Stubbed Tools
registry.register(WebSearchTool())
registry.register(NewsTool())
registry.register(WikipediaTool())
registry.register(MapsTool())
registry.register(CurrencyTool())
registry.register(DictionaryTool())
registry.register(SportsTool())
registry.register(FlightTool())
registry.register(HotelTool())
