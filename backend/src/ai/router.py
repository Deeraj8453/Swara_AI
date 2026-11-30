import logging
import re
from typing import AsyncGenerator

from src.ai.gemini_provider import GeminiProvider, AIConfigurationError

logger = logging.getLogger("swara.ai.router")

_CALC_EXPR_RE = re.compile(r"(\d+(?:\.\d+)?(?:\s*[\+\-\*/]\s*\d+(?:\.\d+)?)+)")
_UNIT_RE = re.compile(r"(\d+(?:\.\d+)?)\s*(km|kilometers?|miles?|m|meters?|ft|feet|c|f|kg|lbs?)\b", re.IGNORECASE)


_DEMO_CHAT_FALLBACK = {
    "en": (
        "GEMINI_API_KEY is not set (running in local demo mode). "
        "I can still create notes, manage tasks, set or update reminders, translate common phrases, "
        "remember personal details, check date/time, calculate math expressions, and convert units—just ask!"
    ),
    "hi": (
        "GEMINI_API_KEY सेट नहीं है (लोकल डेमो मोड में चल रहा है)। "
        "फिर भी मैं आपके नोट्स सेव कर सकती हूँ, काम जोड़ या दिखा सकती हूँ, रिमाइंडर सेट/बदल सकती हूँ, "
        "आम वाक्यों का अनुवाद कर सकती हूँ, तारीख/समय बता सकती हूँ और गणना कर सकती हूँ।"
    ),
    "kn": (
        "GEMINI_API_KEY ಸೆಟ್ ಆಗಿಲ್ಲ (ಲೋಕಲ್ ಡೆಮೊ ಮೋಡ್‌ನಲ್ಲಿ ಕಾರ್ಯನಿರ್ವಹಿಸುತ್ತಿದೆ). "
        "ಆದರೂ ನಾನು ನಿಮ್ಮ ನೋಟ್ಸ್ ಉಳಿಸಬಲ್ಲೆ, ಕೆಲಸಗಳನ್ನು ನಿರ್ವಹಿಸಬಲ್ಲೆ, ರಿಮೈಂಡರ್ ಸೆಟ್/ಬದಲಾವಣೆ ಮಾಡಬಲ್ಲೆ, "
        "ಸಾಮಾನ್ಯ ವಾಕ್ಯಗಳನ್ನು ಅನುವಾದಿಸಬಲ್ಲೆ, ಸಮಯ/ದಿನಾಂಕ ಹೇಳಬಲ್ಲೆ ಮತ್ತು ಗಣಿತ ಲೆಕ್ಕ ಮಾಡಬಲ್ಲೆ!"
    ),
    "ta": (
        "GEMINI_API_KEY அமைக்கப்படவில்லை (லோக்கல் டெமோ பயன்முறையில் இயங்குகிறது). "
        "ஆனாலும் நினைவூட்டல்கள், குறிப்புகள், பணிகள், பொதுவான மொழிபெயர்ப்புகள் மற்றும் கணக்குகளை நான் செய்ய முடியும்!"
    ),
    "te": (
        "GEMINI_API_KEY సెట్ చేయబడలేదు (లోకల్ డెమో మోడ్‌లో రన్ అవుతోంది). "
        "అయినా నేను రిమైండర్లు, నోట్స్, పనులు, సాధారణ అనువాదాలు మరియు గణిత లెక్కలు చేయగలను!"
    ),
    "ml": (
        "GEMINI_API_KEY സെറ്റ് ചെയ്തിട്ടില്ല (ലോക്കൽ ഡെമോ മോഡിൽ പ്രവർത്തിക്കുന്നു). "
        "എങ്കിലും ഓർമ്മപ്പെടുത്തലുകൾ, കുറിപ്പുകൾ, ടാസ്ക്കുകൾ, ലളിതമായ വിവർത്തനങ്ങൾ, കണക്കുകൾ എന്നിവ ഞാൻ ചെയ്യാം!"
    ),
}


class AIRouter:
    """
    Routes a request to tools and/or the configured LLM provider.
    """

    def __init__(self):
        self.provider = GeminiProvider()

    @property
    def is_llm_available(self) -> bool:
        return bool(getattr(self.provider, "is_configured", True))

    def _needs_tools(self, user_input: str) -> bool:
        tool_keywords = [
            "weather",
            "calculate",
            "convert",
            "km",
            "miles",
            "+",
            "-",
            "*",
            "/",
            "times",
            "divided",
        ]
        input_lower = user_input.lower()
        return any(keyword in input_lower for keyword in tool_keywords)

    def _extract_math_expression(self, user_input: str) -> str | None:
        normalized = (
            user_input.lower()
            .replace("times", "*")
            .replace("multiplied by", "*")
            .replace("divided by", "/")
            .replace("plus", "+")
            .replace("minus", "-")
        )
        match = _CALC_EXPR_RE.search(normalized)
        if match:
            return re.sub(r"\s+", " ", match.group(1)).strip()
        return None

    async def _run_matching_tool(self, user_input: str) -> str | None:
        from src.ai.tools.registry import registry

        input_lower = user_input.lower()
        tool = None
        kwargs = {}

        if "weather" in input_lower:
            tool = registry.get_tool("get_weather")
            city = "Bengaluru"
            city_match = re.search(r"weather\s+(?:in|for|at)\s+([a-zA-Z\s]{2,30})", user_input, re.IGNORECASE)
            if city_match:
                city = city_match.group(1).strip().rstrip("?.!")
            elif "seattle" in input_lower:
                city = "Seattle"
            elif "tokyo" in input_lower:
                city = "Tokyo"
            elif "london" in input_lower:
                city = "London"
            kwargs = {"city": city}
        else:
            expr = self._extract_math_expression(user_input)
            if expr:
                tool = registry.get_tool("calculator")
                kwargs = {"expression": expr}
            elif "km" in input_lower or "miles" in input_lower or "convert" in input_lower:
                unit_match = _UNIT_RE.search(user_input)
                if unit_match:
                    val = float(unit_match.group(1))
                    unit = unit_match.group(2).lower()
                    from_unit = "km" if unit.startswith("km") or "kilo" in unit else "miles"
                    to_unit = "miles" if from_unit == "km" else "km"
                    tool = registry.get_tool("unit_conversion")
                    kwargs = {"value": val, "from_unit": from_unit, "to_unit": to_unit}

        if not tool:
            return None
        return await tool.execute(**kwargs)

    async def route_and_stream(
        self,
        system_prompt: str,
        history: list[dict],
        user_input: str,
        language_code: str = "en",
    ) -> AsyncGenerator[str, None]:
        """
        Routes the request, executes deterministic tools when relevant, and streams tokens.
        When no LLM API key is configured, returns tool results or an honest demo-mode message.
        """
        tool_result: str | None = None
        if self._needs_tools(user_input):
            logger.info("AIRouter: Routing to TOOL-CALLING path.")
            tool_result = await self._run_matching_tool(user_input)
            if tool_result:
                system_prompt += f"\n\nContext from tools: {tool_result}"
        else:
            logger.debug("AIRouter: Routing to FAST-CHAT path.")

        if not self.is_llm_available:
            if tool_result:
                yield tool_result
                return
            yield _DEMO_CHAT_FALLBACK.get(language_code, _DEMO_CHAT_FALLBACK["en"])
            return

        try:
            async for token in self.provider.generate_stream(system_prompt, history, user_input):
                yield token
        except AIConfigurationError:
            if tool_result:
                yield tool_result
            else:
                yield _DEMO_CHAT_FALLBACK.get(language_code, _DEMO_CHAT_FALLBACK["en"])
        except Exception as e:
            logger.error("AIRouter provider error: %s", e, exc_info=True)
            if tool_result:
                yield tool_result
            else:
                yield (
                    "Sorry, I couldn't reach the AI model right now. "
                    "Please check your connection or API key and try again."
                )
