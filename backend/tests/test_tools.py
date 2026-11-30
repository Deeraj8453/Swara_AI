from unittest.mock import AsyncMock, MagicMock, patch

import pytest

from src.ai.router import AIRouter
from src.ai.tools.registry import registry


@pytest.mark.asyncio
async def test_calculator_tool():
    calc = registry.get_tool("calculator")
    result = await calc.execute("2 + 2 * 3")
    assert "8" in result
    assert "[Source: CalculatorTool]" in result


@pytest.mark.asyncio
async def test_unit_conversion_tool():
    converter = registry.get_tool("unit_conversion")
    result = await converter.execute(value=10, from_unit="km", to_unit="miles")
    assert "6.21 miles" in result
    assert "[Source: UnitConversionTool]" in result


@pytest.mark.asyncio
async def test_weather_tool():
    weather = registry.get_tool("get_weather")

    geo_resp = MagicMock()
    geo_resp.json.return_value = {
        "results": [{"latitude": 47.6062, "longitude": -122.3321, "name": "Seattle"}]
    }
    weather_resp = MagicMock()
    weather_resp.json.return_value = {
        "current_weather": {"temperature": 14.5, "windspeed": 10.2}
    }

    mock_http = AsyncMock()
    mock_http.get = AsyncMock(side_effect=[geo_resp, weather_resp])
    mock_cm = AsyncMock()
    mock_cm.__aenter__ = AsyncMock(return_value=mock_http)
    mock_cm.__aexit__ = AsyncMock(return_value=False)

    with patch("src.ai.tools.weather.httpx.AsyncClient", return_value=mock_cm):
        result = await weather.execute("Seattle")

    assert "Seattle" in result
    assert "14.5" in result
    assert "[Source: Open-Meteo API]" in result


@pytest.mark.asyncio
@patch("src.ai.router.GeminiProvider")
async def test_router_tool_dispatch(mock_gemini):
    mock_gemini.return_value.is_configured = True
    router = AIRouter()

    async def mock_stream(prompt, history, user_input):
        yield prompt

    router.provider.generate_stream = mock_stream

    chunks = []
    async for chunk in router.route_and_stream("System:", [], "what is 5 * 12"):
        chunks.append(chunk)

    final_prompt = "".join(chunks)
    assert "System:" in final_prompt
    assert "Context from tools: The result of 5 * 12 is 60" in final_prompt
    assert "[Source: CalculatorTool]" in final_prompt
