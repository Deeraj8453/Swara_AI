from src.ai.tools.base import BaseTool

class UnitConversionTool(BaseTool):
    @property
    def name(self) -> str:
        return "unit_conversion"
        
    @property
    def schema(self) -> dict:
        return {
            "name": "unit_conversion",
            "description": "Converts between units like metric and imperial (e.g., C to F, km to miles, kg to lbs).",
            "parameters": {
                "type": "object",
                "properties": {
                    "value": {
                        "type": "number",
                        "description": "The numeric value to convert"
                    },
                    "from_unit": {
                        "type": "string",
                        "description": "The unit to convert from (e.g., 'C', 'F', 'km', 'miles', 'kg', 'lbs')"
                    },
                    "to_unit": {
                        "type": "string",
                        "description": "The unit to convert to (e.g., 'C', 'F', 'km', 'miles', 'kg', 'lbs')"
                    }
                },
                "required": ["value", "from_unit", "to_unit"]
            }
        }
        
    async def execute(self, value: float, from_unit: str, to_unit: str, **kwargs) -> str:
        from_u = from_unit.lower()
        to_u = to_unit.lower()
        
        # Temperature
        if from_u == "c" and to_u == "f":
            res = (value * 9/5) + 32
            return f"{value}°C is {res:.2f}°F [Source: UnitConversionTool]"
        if from_u == "f" and to_u == "c":
            res = (value - 32) * 5/9
            return f"{value}°F is {res:.2f}°C [Source: UnitConversionTool]"
            
        # Distance
        if from_u in ["km", "kilometers"] and to_u in ["miles", "mi"]:
            res = value * 0.621371
            return f"{value} km is {res:.2f} miles [Source: UnitConversionTool]"
        if from_u in ["miles", "mi"] and to_u in ["km", "kilometers"]:
            res = value / 0.621371
            return f"{value} miles is {res:.2f} km [Source: UnitConversionTool]"
            
        # Weight
        if from_u in ["kg", "kilograms"] and to_u in ["lbs", "pounds"]:
            res = value * 2.20462
            return f"{value} kg is {res:.2f} lbs [Source: UnitConversionTool]"
        if from_u in ["lbs", "pounds"] and to_u in ["kg", "kilograms"]:
            res = value / 2.20462
            return f"{value} lbs is {res:.2f} kg [Source: UnitConversionTool]"
            
        return f"Unsupported conversion from {from_unit} to {to_unit}."
