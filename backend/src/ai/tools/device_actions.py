from src.ai.tools.base import BaseTool

class AlarmTool(BaseTool):
    @property
    def name(self) -> str:
        return "set_alarm"
        
    @property
    def schema(self) -> dict:
        return {
            "name": "set_alarm",
            "description": "Sets a physical alarm on the user's device.",
            "parameters": {
                "type": "object",
                "properties": {
                    "time": {
                        "type": "string",
                        "description": "The time to set the alarm in HH:MM format (24-hour)."
                    }
                },
                "required": ["time"]
            }
        }
        
    async def execute(self, time: str, **kwargs) -> str:
        # Instead of a factual string, this returns a specific action payload 
        # that the Android client will intercept to trigger native AlarmManager
        return f"[ACTION:SET_ALARM:{time}]"

class TimerTool(BaseTool):
    @property
    def name(self) -> str:
        return "set_timer"
        
    @property
    def schema(self) -> dict:
        return {
            "name": "set_timer",
            "description": "Sets a countdown timer on the user's device.",
            "parameters": {
                "type": "object",
                "properties": {
                    "seconds": {
                        "type": "number",
                        "description": "The duration of the timer in seconds."
                    }
                },
                "required": ["seconds"]
            }
        }
        
    async def execute(self, seconds: int, **kwargs) -> str:
        # Action payload for the Android client
        return f"[ACTION:SET_TIMER:{seconds}]"
