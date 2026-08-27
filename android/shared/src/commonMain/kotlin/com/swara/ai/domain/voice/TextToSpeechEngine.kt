package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

interface TextToSpeechEngine {
    val isSpeaking: StateFlow<Boolean>
    val error: StateFlow<String?>

    fun speak(text: String, languageCode: String = "en-US")
    fun stop()
    fun destroy()
}
