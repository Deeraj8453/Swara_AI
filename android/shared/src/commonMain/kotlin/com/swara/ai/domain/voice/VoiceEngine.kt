package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * VoiceEngine.kt
 */
interface VoiceEngine {

    /** Partial speech-to-text results as they come in. */
    val partialText: StateFlow<String>

    /** Final committed speech-to-text result. */
    val finalText: StateFlow<String>

    /** True while the STT engine is actively listening. */
    val isListening: StateFlow<Boolean>

    /** True while the TTS engine is speaking. */
    val isSpeaking: StateFlow<Boolean>

    /** Begin capturing audio and transcribing. */
    fun startListening()

    /** Stop capturing audio. */
    fun stopListening()

    /**
     * Speak [text] using TTS.
     * Passing an empty string stops current playback (barge-in support).
     */
    fun speak(text: String)

    /** Release all platform resources. */
    fun destroy()
}
