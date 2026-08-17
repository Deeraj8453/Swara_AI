from src.ai.language.detector import LanguageDetector

def test_language_detection():
    # Test Kannada
    assert LanguageDetector.detect_language("ನಮಸ್ಕಾರ, ನೀವು ಹೇಗಿದ್ದೀರಿ?") == "kn"
    # Test Hindi
    assert LanguageDetector.detect_language("नमस्ते, आप कैसे हैं?") == "hi"
    # Test Spanish
    assert LanguageDetector.detect_language("Hola, ¿cómo estás?") == "es"
    # Test fallback
    assert LanguageDetector.detect_language("123") == "en"
    print("All language detection tests passed!")

if __name__ == "__main__":
    test_language_detection()
