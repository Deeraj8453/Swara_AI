package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * IosVoiceEngine.kt
 *
 * iOS stub implementation of [VoiceEngine].
 */
class IosVoiceEngine : VoiceEngine {

    override val sttEngine: SpeechToTextEngine = object : SpeechToTextEngine {
        override val partialText = MutableStateFlow("")
        override val finalText = MutableStateFlow("")
        override val isListening = MutableStateFlow(false)
        override val error = MutableStateFlow<String?>(null)
        override fun startListening(languageCode: String) {}
        override fun stopListening() {}
        override fun destroy() {}
    }

    override val ttsEngine: TextToSpeechEngine = object : TextToSpeechEngine {
        override val isSpeaking = MutableStateFlow(false)
        override val error = MutableStateFlow<String?>(null)
        override fun speak(text: String, languageCode: String) {}
        override fun stop() {}
        override fun destroy() {}
    }

    override val audioFocusManager: AudioFocusManager = object : AudioFocusManager {
        override fun requestFocus(): Boolean = true
        override fun abandonFocus() {}
    }

    private val _state = MutableStateFlow(VoiceState.IDLE)
    override val state: StateFlow<VoiceState> = _state.asStateFlow()

    override fun startListening() {
        _state.value = VoiceState.LISTENING
    }

    override fun stopListening() {
        _state.value = VoiceState.IDLE
    }

    override fun speak(text: String) {
        _state.value = VoiceState.SPEAKING
    }

    override fun stopSpeaking() {
        _state.value = VoiceState.IDLE
    }

    override fun updateState(newState: VoiceState) {
        _state.value = newState
    }

    override fun destroy() {
        _state.value = VoiceState.IDLE
    }
}
