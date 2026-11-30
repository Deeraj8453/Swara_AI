package com.swara.ai.domain.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AndroidSpeechToTextEngine.kt
 *
 * Wraps Android SpeechRecognizer on the Main Looper with language support for
 * Kannada (kn-IN), Hindi (hi-IN), and English (en-US), safe audio focus release,
 * and clear error messages for permission/availability issues.
 */
class AndroidSpeechToTextEngine(
    private val context: Context,
    private val audioSessionCoordinator: AudioSessionCoordinator
) : SpeechToTextEngine, RecognitionListener {

    private val _partialText = MutableStateFlow("")
    override val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _finalText = MutableStateFlow("")
    override val finalText: StateFlow<String> = _finalText.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    override val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    override val error: StateFlow<String?> = _error.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun ensureRecognizer(): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _error.value = "Speech recognition service is unavailable on this device. You can type your request below."
            return false
        }
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(this@AndroidSpeechToTextEngine)
            }
        }
        return true
    }

    override fun startListening(languageCode: String) {
        runOnMain {
            val hasMicPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMicPermission) {
                _error.value = "Microphone permission is required for voice input."
                _isListening.value = false
                return@runOnMain
            }

            if (!ensureRecognizer()) {
                _isListening.value = false
                return@runOnMain
            }

            _partialText.value = ""
            _finalText.value = ""
            _error.value = null

            if (!audioSessionCoordinator.requestMicrophone(this)) {
                _error.value = "Microphone is currently in use by another app or wake-word listener."
                _isListening.value = false
                return@runOnMain
            }

            val normalizedTag = normalizeSpeechTag(languageCode)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, normalizedTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, normalizedTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }

            try {
                speechRecognizer?.startListening(intent)
                _isListening.value = true
            } catch (e: Exception) {
                audioSessionCoordinator.releaseMicrophone(this)
                _error.value = "Could not start voice recognition: ${e.message ?: "unknown error"}"
                _isListening.value = false
            }
        }
    }

    override fun stopListening() {
        runOnMain {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            } finally {
                audioSessionCoordinator.releaseMicrophone(this)
                _isListening.value = false
            }
        }
    }

    override fun destroy() {
        runOnMain {
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
            audioSessionCoordinator.releaseMicrophone(this)
            _isListening.value = false
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        _isListening.value = false
    }

    override fun onError(errorCode: Int) {
        audioSessionCoordinator.releaseMicrophone(this)
        _isListening.value = false
        _error.value = when (errorCode) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording failed. Check microphone."
            SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer was interrupted."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition. Check internet connection or install offline language pack."
            SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that clearly. Please speak again or type below."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again in a moment."
            SpeechRecognizer.ERROR_SERVER -> "Speech recognition service error. Try typing or switching language."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic and speak."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Selected voice language is not installed on this device. Install speech data in Android settings or type instead."
            else -> "Could not recognize speech (code $errorCode). Please try again."
        }
    }

    override fun onResults(results: Bundle?) {
        audioSessionCoordinator.releaseMicrophone(this)
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val transcript = matches?.firstOrNull()?.trim().orEmpty()
        if (transcript.isNotEmpty()) {
            _error.value = null
            _finalText.value = transcript
        } else {
            _error.value = "No speech recognized. Please try again."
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

    private fun normalizeSpeechTag(code: String): String {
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
