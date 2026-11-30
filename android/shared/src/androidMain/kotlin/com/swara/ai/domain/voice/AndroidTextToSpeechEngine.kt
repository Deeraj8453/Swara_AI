package com.swara.ai.domain.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

class AndroidTextToSpeechEngine(
    private val context: Context,
    private val audioFocusManager: AudioFocusManager
) : TextToSpeechEngine, TextToSpeech.OnInitListener {

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    override val error: StateFlow<String?> = _error.asStateFlow()

    private var textToSpeech: TextToSpeech? = null
    @Volatile
    private var isReady = false
    @Volatile
    private var speechRate = 1.0f
    @Volatile
    private var speechPitch = 1.0f

    private val speechQueue = ConcurrentLinkedQueue<Pair<String, String>>()
    private val mainHandler = Handler(Looper.getMainLooper())

    init {
        textToSpeech = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            textToSpeech?.setSpeechRate(speechRate)
            textToSpeech?.setPitch(speechPitch)
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post { playNextInQueue() }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _error.value = "TTS playback error."
                    mainHandler.post { playNextInQueue() }
                }
            })
            if (speechQueue.isNotEmpty() && !_isSpeaking.value) {
                playNextInQueue()
            }
        } else {
            _error.value = "Text-to-Speech engine unavailable on this device."
        }
    }

    override fun configureSpeech(speechRate: Float, pitch: Float) {
        this.speechRate = speechRate.coerceIn(0.5f, 2.0f)
        this.speechPitch = pitch.coerceIn(0.5f, 2.0f)
        if (isReady) {
            textToSpeech?.setSpeechRate(this.speechRate)
            textToSpeech?.setPitch(this.speechPitch)
        }
    }

    override fun isLanguageSupported(languageCode: String): Boolean {
        val tts = textToSpeech ?: return false
        if (!isReady) return true
        val res = tts.isLanguageAvailable(Locale.forLanguageTag(normalizeTag(languageCode)))
        return res >= TextToSpeech.LANG_AVAILABLE
    }

    override fun speak(text: String, languageCode: String) {
        if (text.isBlank()) return
        _error.value = null
        speechQueue.offer(Pair(text, normalizeTag(languageCode)))
        if (isReady && !_isSpeaking.value) {
            playNextInQueue()
        }
    }

    private fun playNextInQueue() {
        val next = speechQueue.poll()
        if (next != null && isReady) {
            val (text, langTag) = next
            val tts = textToSpeech ?: return
            val targetLocale = Locale.forLanguageTag(langTag)
            val availability = tts.isLanguageAvailable(targetLocale)
            if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
                _error.value = "Voice output pack for $langTag is missing on this device; falling back to default voice."
                val fallbackRes = tts.isLanguageAvailable(Locale.forLanguageTag("en-IN"))
                if (fallbackRes >= TextToSpeech.LANG_AVAILABLE) {
                    tts.language = Locale.forLanguageTag("en-IN")
                } else {
                    tts.language = Locale.US
                }
            } else {
                tts.language = targetLocale
            }

            tts.setSpeechRate(speechRate)
            tts.setPitch(speechPitch)
            val utteranceId = "utterance_${System.nanoTime()}"
            audioFocusManager.requestFocus()
            _isSpeaking.value = true
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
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
        isReady = false
    }

    private fun normalizeTag(code: String): String {
        val clean = code.trim()
        return when {
            clean.startsWith("kn", ignoreCase = true) -> "kn-IN"
            clean.startsWith("hi", ignoreCase = true) -> "hi-IN"
            clean.startsWith("en", ignoreCase = true) -> "en-US"
            clean.isNotBlank() -> clean
            else -> "en-US"
        }
    }
}
