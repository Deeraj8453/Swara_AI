package com.swara.ai.domain.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.LinkedList
import java.util.Locale
import java.util.Queue

class AndroidTextToSpeechEngine(
    private val context: Context,
    private val audioFocusManager: AudioFocusManager
) : TextToSpeechEngine, TextToSpeech.OnInitListener {

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    override val error: StateFlow<String?> = _error.asStateFlow()

    private var textToSpeech: TextToSpeech? = null
    private var isReady = false
    
    // A queue for buffered speech requests (to avoid overlapping and properly sequence chunks)
    private val speechQueue: Queue<Pair<String, String>> = LinkedList()

    init {
        textToSpeech = TextToSpeech(context, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    // Check if more items are in queue
                    playNextInQueue()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _error.value = "TTS playback error."
                    playNextInQueue()
                }
            })
        } else {
            _error.value = "Failed to initialize TextToSpeech."
        }
    }

    override fun speak(text: String, languageCode: String) {
        if (text.isBlank()) return
        
        speechQueue.offer(Pair(text, languageCode))
        if (!_isSpeaking.value) {
            playNextInQueue()
        }
    }
    
    private fun playNextInQueue() {
        val next = speechQueue.poll()
        if (next != null) {
            val (text, lang) = next
            if (isReady) {
                textToSpeech?.language = Locale.forLanguageTag(lang)
                val utteranceId = "utterance_${System.currentTimeMillis()}"
                audioFocusManager.requestFocus()
                textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            }
        } else {
            _isSpeaking.value = false
            audioFocusManager.abandonFocus()
        }
    }

    override fun stop() {
        speechQueue.clear()
        textToSpeech?.stop()
        _isSpeaking.value = false
        audioFocusManager.abandonFocus()
    }

    override fun destroy() {
        stop()
        textToSpeech?.shutdown()
        textToSpeech = null
    }
}
