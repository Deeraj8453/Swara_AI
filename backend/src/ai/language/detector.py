import re
from langdetect import detect, DetectorFactory
from langdetect.lang_detect_exception import LangDetectException

# Seed for reproducible results
DetectorFactory.seed = 0

_KANNADA_RE = re.compile(r"[\u0C80-\u0CFF]")
_DEVANAGARI_RE = re.compile(r"[\u0900-\u097F]")
_TAMIL_RE = re.compile(r"[\u0B80-\u0BFF]")
_TELUGU_RE = re.compile(r"[\u0C00-\u0C7F]")
_MALAYALAM_RE = re.compile(r"[\u0D00-\u0D7F]")


class LanguageDetector:
    # ISO 639-1 mappings for our supported list
    SUPPORTED_LANGUAGES = {
        "en": "English",
        "hi": "Hindi",
        "kn": "Kannada",
        "ta": "Tamil",
        "te": "Telugu",
        "ml": "Malayalam",
        "mr": "Marathi",
        "gu": "Gujarati",
        "bn": "Bengali",
        "pa": "Punjabi",
        "ur": "Urdu",
        "fr": "French",
        "es": "Spanish",
        "de": "German",
        "ja": "Japanese",
    }

    DEFAULT_LOCALE_BY_ISO = {
        "en": "en-US",
        "hi": "hi-IN",
        "kn": "kn-IN",
        "ta": "ta-IN",
        "te": "te-IN",
        "ml": "ml-IN",
        "mr": "mr-IN",
    }

    _CODE_SWITCH_MARKERS = {
        "kn": (
            "naale", "naadiddu", "ivattu", "maadu", "maadi", "maadoke",
            "gantege", "nenapisu", "kelasa", "beligge", "sanje", "rathri",
        ),
        "hi": (
            "kal", "parso", "aaj", "subah", "shaam", "raat", "baje",
            "yaad", "dilao", "dilana", "karo", "likho", "mujhe", "kaam",
        ),
        "ta": (
            "naalai", "indru", "pannu", "pannunga", "sollu", "kaalai",
            "maalai", "iravu", "vanakkam", "nandri",
        ),
        "te": (
            "repu", "ellundi", "eeroju", "cheyi", "cheppu", "namaskaram",
            "dhanyavadalu", "ganta", "udayam",
        ),
        "ml": (
            "naale rathri", "innu", "parayu", "cheyyu", "manikku",
            "namaskaram", "nanni", "sughamano",
        ),
    }

    @classmethod
    def normalize_iso(cls, code: str | None) -> str:
        if not code:
            return "en"
        iso = code.strip().lower().split("-")[0].split("_")[0]
        return iso if iso in cls.SUPPORTED_LANGUAGES else "en"

    @classmethod
    def detect_script_language(cls, text: str) -> str | None:
        """Fast, deterministic script detection for Indian languages even on 1-2 word inputs."""
        if not text:
            return None
        if _KANNADA_RE.search(text):
            return "kn"
        if _DEVANAGARI_RE.search(text):
            return "hi"
        if _TAMIL_RE.search(text):
            return "ta"
        if _TELUGU_RE.search(text):
            return "te"
        if _MALAYALAM_RE.search(text):
            return "ml"
        return None

    @classmethod
    def detect_code_switched_language(cls, text: str) -> str | None:
        """Detect common romanized code-switched Indic inputs (Kanglish, Hinglish, Tanglish, etc.)."""
        if not text:
            return None
        lowered = text.lower()
        scores: dict[str, int] = {}
        for iso, markers in cls._CODE_SWITCH_MARKERS.items():
            hits = sum(1 for kw in markers if re.search(rf"\b{re.escape(kw)}\b", lowered))
            if hits > 0:
                scores[iso] = hits
        if not scores:
            return None
        best_iso, best_score = max(scores.items(), key=lambda kv: kv[1])
        # Require at least 2 markers or one unmistakable regional marker (naale/maadoke/nenapisu/etc.)
        strong_unambiguous = {"naale", "naadiddu", "ivattu", "maadoke", "nenapisu", "dilao", "dilana", "naalai", "ellundi", "eeroju"}
        if best_score >= 2 or any(re.search(rf"\b{re.escape(w)}\b", lowered) for w in strong_unambiguous):
            return best_iso
        return None

    @classmethod
    def detect_language(cls, text: str) -> str:
        """
        Detects the language of the given text.
        Uses deterministic script blocks first, then romanized code-switching, then langdetect.
        """
        if not text or not text.strip():
            return "en"

        script_lang = cls.detect_script_language(text)
        if script_lang:
            return script_lang

        mixed_lang = cls.detect_code_switched_language(text)
        if mixed_lang:
            return mixed_lang

        if len(text.strip()) < 4:
            return "en"

        try:
            lang_code = detect(text)
            return lang_code if lang_code in cls.SUPPORTED_LANGUAGES else "en"
        except LangDetectException:
            return "en"

    @classmethod
    def resolve_target_language(
        cls,
        text: str,
        preferred_language: str = "en-US",
        auto_detect: bool = True,
    ) -> tuple[str, str]:
        """
        Resolve effective ISO language code ('en', 'hi', 'kn', 'ta', 'te', 'ml', ...) and language name.
        - Respects explicit preferred_language whenever auto_detect=False.
        - Uses script & code-switching detection when auto_detect=True.
        """
        pref_iso = cls.normalize_iso(preferred_language)
        if not auto_detect:
            return pref_iso, cls.get_language_name(pref_iso)

        script_lang = cls.detect_script_language(text)
        if script_lang:
            return script_lang, cls.get_language_name(script_lang)

        mixed_lang = cls.detect_code_switched_language(text)
        if mixed_lang:
            return mixed_lang, cls.get_language_name(mixed_lang)

        detected = cls.detect_language(text)
        if detected in cls.SUPPORTED_LANGUAGES and len(text.strip()) >= 4:
            return detected, cls.get_language_name(detected)
        return pref_iso, cls.get_language_name(pref_iso)

    @classmethod
    def get_language_name(cls, iso_code: str) -> str:
        code = cls.normalize_iso(iso_code)
        return cls.SUPPORTED_LANGUAGES.get(code, "English")
