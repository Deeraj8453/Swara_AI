package com.swara.ai.domain.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

@Singleton
class VoiceEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : RecognitionListener, TextToSpeech.OnInitListener {

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _finalText = MutableStateFlow("")
    val finalText: StateFlow<String> = _finalText.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private val engineScope = CoroutineScope(Dispatchers.Main + Job())
    private var currentLang = "en-US"
    private var autoDetect = true
    private var speechRate = 1.0f
    private var voicePitch = 1.0f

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

    fun startListening() {
        // Barge-in: Stop TTS if it's currently speaking
        if (_isSpeaking.value) {
            textToSpeech?.stop()
            _isSpeaking.value = false
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            
            // Apply language preference
            if (autoDetect) {
                // If auto-detect is on, some devices support EXTRA_LANGUAGE for the default, 
                // but we let the backend handle complex detection and translation.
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

    fun stopListening() {
        speechRecognizer?.stopListening()
        _isListening.value = false
    }

    private val deviceActionHandler = com.swara.ai.domain.productivity.DeviceActionHandler(context)

    fun speak(text: String) {
        if (!ttsReady) return
        
        // Intercept device actions
        if (text.contains("[ACTION:")) {
            val startIndex = text.indexOf("[ACTION:")
            val endIndex = text.indexOf("]", startIndex)
            if (endIndex != -1) {
                val actionString = text.substring(startIndex, endIndex + 1)
                deviceActionHandler.handleAction(actionString)
                
                // Speak everything before the action
                val textToSpeak = text.substring(0, startIndex).trim()
                if (textToSpeak.isNotEmpty()) {
                    val utteranceId = "utterance_${System.currentTimeMillis()}"
                    textToSpeech?.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                }
                return
            }
        }
        
        // Stop listening if we are about to speak
        if (_isListening.value) {
            stopListening()
        }

        val utteranceId = "utterance_${System.currentTimeMillis()}"
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            textToSpeech?.language = if (autoDetect) Locale.getDefault() else Locale.forLanguageTag(currentLang)
            textToSpeech?.setSpeechRate(speechRate)
            textToSpeech?.setPitch(voicePitch)
            ttsReady = true
            
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                }
            })
        }
    }

    // --- RecognitionListener Callbacks ---
    override fun onReadyForSpeech(params: Bundle?) {}
    
    override fun onBeginningOfSpeech() {}
    
    override fun onRmsChanged(rmsdB: Float) {}
    
    override fun onBufferReceived(buffer: ByteArray?) {}
    
    override fun onEndOfSpeech() {
        _isListening.value = false
    }
    
    override fun onError(error: Int) {
        _isListening.value = false
    }
    
    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) {
            val text = matches[0]
            _finalText.value = text
        }
        _isListening.value = false
    }
    
    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) {
            _partialText.value = matches[0]
        }
    }
    
    override fun onEvent(eventType: Int, params: Bundle?) {}

    fun destroy() {
        speechRecognizer?.destroy()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
    }
}
