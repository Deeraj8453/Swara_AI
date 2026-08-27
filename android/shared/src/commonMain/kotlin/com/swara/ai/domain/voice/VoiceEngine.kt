package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * VoiceEngine.kt
 *
 * Facade coordinating STT, TTS, and Audio Focus, using a strict state machine.
 */
interface VoiceEngine {
    val state: StateFlow<VoiceState>
    
    val sttEngine: SpeechToTextEngine
    val ttsEngine: TextToSpeechEngine
    val audioFocusManager: AudioFocusManager

    /** Begin capturing audio and transcribing. */
    fun startListening()

    /** Stop capturing audio. */
    fun stopListening()

    /**
     * Speak [text] using TTS.
     * Queues text if already speaking.
     */
    fun speak(text: String)

    /** Stop any current or queued speech immediately. */
    fun stopSpeaking()

    /** Transition state explicitly (e.g. from UI or ChatPresenter) */
    fun updateState(newState: VoiceState)

    /** Release all platform resources. */
    fun destroy()
}
