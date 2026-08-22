package com.swara.ai.domain.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.swara.ai.domain.productivity.DeviceActionHandler
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * AndroidVoiceEngine.kt
 *
 * Android-specific implementation of [VoiceEngine] using Android's
 * SpeechRecognizer and TextToSpeech APIs.
 *
 * Registered in Koin as the [VoiceEngine] singleton for Android.
 */
class AndroidVoiceEngine(
    private val context: Context,
    private val settingsRepository: SettingsRepository
) : VoiceEngine, RecognitionListener, TextToSpeech.OnInitListener {

    private val _partialText = MutableStateFlow("")
    override val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _finalText = MutableStateFlow("")
    override val finalText: StateFlow<String> = _finalText.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    override val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private val engineScope = CoroutineScope(Dispatchers.Main + Job())
    private var currentLang = "en-US"
    private var autoDetect = true
    private var speechRate = 1.0f
    private var voicePitch = 1.0f

    private val deviceActionHandler = DeviceActionHandler(context)

    init {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer?.setRecognitionListener(this)
        textToSpeech = TextToSpeech(context, this)

        engineScope.launch {
            settingsRepository.getPreferredLanguage().collectLatest { lang ->
                currentLang = lang
                if (!autoDetect && ttsReady) {
                    textToSpeech?.language = Locale.forLanguageTag(lang)
                }
            }
        }
        engineScope.launch {
            settingsRepository.getAutoDetectLanguage().collectLatest { auto ->
                autoDetect = auto
            }
        }
        engineScope.launch {
            settingsRepository.getSpeechRate().collectLatest { rate ->
                speechRate = rate
                if (ttsReady) textToSpeech?.setSpeechRate(rate)
            }
        }
        engineScope.launch {
            settingsRepository.getVoicePitch().collectLatest { pitch ->
                voicePitch = pitch
                if (ttsReady) textToSpeech?.setPitch(pitch)
            }
        }
    }

    override fun startListening() {
        if (_isSpeaking.value) {
            textToSpeech?.stop()
            _isSpeaking.value = false
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (autoDetect) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            } else {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLang)
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        speechRecognizer?.startListening(intent)
        _isListening.value = true
        _partialText.value = ""
        _finalText.value = ""
    }

    override fun stopListening() {
        speechRecognizer?.stopListening()
        _isListening.value = false
    }

    override fun speak(text: String) {
        if (!ttsReady) return

        if (text.isEmpty()) {
            textToSpeech?.stop()
            _isSpeaking.value = false
            return
        }

        if (text.contains("[ACTION:")) {
            val startIndex = text.indexOf("[ACTION:")
            val endIndex = text.indexOf("]", startIndex)
            if (endIndex != -1) {
                val actionString = text.substring(startIndex, endIndex + 1)
                deviceActionHandler.handleAction(actionString)
                val textToSpeak = text.substring(0, startIndex).trim()
                if (textToSpeak.isNotEmpty()) {
                    val utteranceId = "utterance_${System.currentTimeMillis()}"
                    textToSpeech?.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                }
                return
            }
        }

        if (_isListening.value) stopListening()

        val utteranceId = "utterance_${System.currentTimeMillis()}"
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    override fun destroy() {
        speechRecognizer?.destroy()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
    }

    // ── TextToSpeech.OnInitListener ──────────────────────────────────────────

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            textToSpeech?.language = if (autoDetect) Locale.getDefault() else Locale.forLanguageTag(currentLang)
            textToSpeech?.setSpeechRate(speechRate)
            textToSpeech?.setPitch(voicePitch)
            ttsReady = true
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { _isSpeaking.value = true }
                override fun onDone(utteranceId: String?) { _isSpeaking.value = false }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { _isSpeaking.value = false }
            })
        }
    }

    // ── RecognitionListener callbacks ────────────────────────────────────────

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { _isListening.value = false }
    override fun onError(error: Int) { _isListening.value = false }

    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) _finalText.value = matches[0]
        _isListening.value = false
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) _partialText.value = matches[0]
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}
}
