import httpx
from src.ai.tools.base import BaseTool

class WeatherTool(BaseTool):
    @property
    def name(self) -> str:
        return "get_weather"
        
    @property
    def schema(self) -> dict:
        return {
            "name": "get_weather",
            "description": "Get the current weather for a specific city.",
            "parameters": {
                "type": "object",
                "properties": {
                    "city": {
                        "type": "string",
                        "description": "The city name (e.g. 'Seattle', 'Tokyo')"
                    }
                },
                "required": ["city"]
            }
        }
        
    async def execute(self, city: str, **kwargs) -> str:
        try:
            async with httpx.AsyncClient() as client:
                # 1. Geocoding
                geo_url = f"https://geocoding-api.open-meteo.com/v1/search?name={city}&count=1&language=en&format=json"
                geo_response = await client.get(geo_url)
                geo_data = geo_response.json()
                
                if not geo_data.get("results"):
                    return f"Could not find coordinates for city: {city}"
                    
                lat = geo_data["results"][0]["latitude"]
                lon = geo_data["results"][0]["longitude"]
                resolved_name = geo_data["results"][0]["name"]
                
                # 2. Weather
                weather_url = f"https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}&current_weather=true"
                weather_response = await client.get(weather_url)
                weather_data = weather_response.json()
                
                current = weather_data.get("current_weather", {})
                temp = current.get("temperature")
                wind = current.get("windspeed")
                
                return (
                    f"The current weather in {resolved_name} is {temp}°C "
                    f"with a wind speed of {wind} km/h. "
                    f"[Source: Open-Meteo API]"
                )
        except Exception as e:
            return f"Error fetching weather for {city}: {str(e)}"
