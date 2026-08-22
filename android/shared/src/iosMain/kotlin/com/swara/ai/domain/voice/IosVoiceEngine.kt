package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * IosVoiceEngine.kt
 *
 * iOS stub implementation of [VoiceEngine].
 * Full AVFoundation-based STT/TTS to be wired in the next sprint
 * via a Swift/Kotlin bridge (cinterop).
 */
class IosVoiceEngine : VoiceEngine {

    private val _partialText = MutableStateFlow("")
    override val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _finalText = MutableStateFlow("")
    override val finalText: StateFlow<String> = _finalText.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    override val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    override fun startListening() {
        // TODO: integrate AVFoundation SpeechRecognizer via cinterop
        _isListening.value = true
    }

    override fun stopListening() {
        _isListening.value = false
    }

    override fun speak(text: String) {
        // TODO: integrate AVSpeechSynthesizer via cinterop
        if (text.isEmpty()) {
            _isSpeaking.value = false
        }
    }

    override fun destroy() {
        _isListening.value = false
        _isSpeaking.value = false
    }
}
