from langdetect import detect, DetectorFactory
from langdetect.lang_detect_exception import LangDetectException

# Seed for reproducible results
DetectorFactory.seed = 0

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
        "ja": "Japanese"
    }

    @classmethod
    def detect_language(cls, text: str) -> str:
        """
        Detects the language of the given text.
        Returns the ISO code if supported, else defaults to 'en'.
        """
        if not text or len(text.strip()) < 3:
            return "en"
            
        try:
            lang_code = detect(text)
            return lang_code if lang_code in cls.SUPPORTED_LANGUAGES else "en"
        except LangDetectException:
            return "en"

    @classmethod
    def get_language_name(cls, iso_code: str) -> str:
        # e.g. "hi-IN" or "hi"
        code = iso_code.split("-")[0]
        return cls.SUPPORTED_LANGUAGES.get(code, "English")
