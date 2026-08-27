package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

interface SpeechToTextEngine {
    val partialText: StateFlow<String>
    val finalText: StateFlow<String>
    val isListening: StateFlow<Boolean>
    val error: StateFlow<String?>

    fun startListening(languageCode: String = "en-US")
    fun stopListening()
    fun destroy()
}
