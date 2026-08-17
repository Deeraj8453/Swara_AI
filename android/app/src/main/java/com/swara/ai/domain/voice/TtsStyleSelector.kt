package com.swara.ai.domain.voice

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 32 — TTS Style Selector.
 *
 * Selects the appropriate TTS voice style based on response content type.
 * This maps to Android TextToSpeech pitch/rate parameters and optional
 * SSML styling for providers that support it (e.g., Gemini TTS, ElevenLabs).
 *
 * Content type detection is heuristic-based (no extra AI call needed).
 */
@Singleton
class TtsStyleSelector @Inject constructor() {

    companion object {
        private const val TAG = "TtsStyleSelector"
    }

    enum class ContentType {
        CONVERSATIONAL,   // casual chat
        INFORMATIONAL,    // factual answers
        EMOTIONAL,        // empathetic responses
        TECHNICAL,        // code/technical content
        QUESTION,         // asking the user something
        EXCITED,          // positive news
        CAUTIONARY        // warnings / errors
    }

    data class TtsStyle(
        val pitch: Float = 1.0f,         // 0.5 - 2.0
        val speechRate: Float = 1.0f,    // 0.5 - 2.0
        val contentType: ContentType,
        val ssmlEmotion: String? = null  // for SSML-capable engines
    )

    /**
     * Detect the content type from [text] and return the appropriate [TtsStyle].
     * This is fast (no network call) and deterministic.
     */
    fun selectStyle(text: String): TtsStyle {
        val type = detectContentType(text)
        return when (type) {
            ContentType.CONVERSATIONAL -> TtsStyle(pitch = 1.0f, speechRate = 1.05f, contentType = type)
            ContentType.INFORMATIONAL  -> TtsStyle(pitch = 0.95f, speechRate = 0.95f, contentType = type)
            ContentType.EMOTIONAL      -> TtsStyle(pitch = 1.05f, speechRate = 0.9f, contentType = type,
                ssmlEmotion = "empathetic")
            ContentType.TECHNICAL      -> TtsStyle(pitch = 0.9f, speechRate = 0.9f, contentType = type)
            ContentType.QUESTION       -> TtsStyle(pitch = 1.1f, speechRate = 1.0f, contentType = type)
            ContentType.EXCITED        -> TtsStyle(pitch = 1.15f, speechRate = 1.1f, contentType = type,
                ssmlEmotion = "excited")
            ContentType.CAUTIONARY     -> TtsStyle(pitch = 0.85f, speechRate = 0.85f, contentType = type,
                ssmlEmotion = "warning")
        }.also { Log.d(TAG, "Selected style: ${it.contentType} for text length ${text.length}") }
    }

    private fun detectContentType(text: String): ContentType {
        val lower = text.lowercase()
        return when {
            text.endsWith("?") || lower.contains("would you like") ||
                lower.contains("can you tell me") -> ContentType.QUESTION

            lower.contains("sorry") || lower.contains("understand") ||
                lower.contains("difficult") || lower.contains("help you through") -> ContentType.EMOTIONAL

            lower.contains("warning") || lower.contains("error") ||
                lower.contains("caution") || lower.contains("be careful") -> ContentType.CAUTIONARY

            lower.contains("great") || lower.contains("excellent") ||
                lower.contains("amazing") || lower.contains("congratulations") -> ContentType.EXCITED

            text.contains("```") || lower.contains("function") ||
                lower.contains("class ") || lower.contains("algorithm") -> ContentType.TECHNICAL

            text.length > 200 -> ContentType.INFORMATIONAL

            else -> ContentType.CONVERSATIONAL
        }
    }
}
