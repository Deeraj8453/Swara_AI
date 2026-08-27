package com.swara.ai.domain.voice

import android.content.Context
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

class AndroidVoiceEngine(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val audioSessionCoordinator: AudioSessionCoordinator
) : VoiceEngine {

    override val sttEngine: SpeechToTextEngine = AndroidSpeechToTextEngine(context, audioSessionCoordinator)
    override val audioFocusManager: AudioFocusManager = AndroidAudioFocusManager(context)
    override val ttsEngine: TextToSpeechEngine = AndroidTextToSpeechEngine(context, audioFocusManager)

    private val _state = MutableStateFlow(VoiceState.IDLE)
    override val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val engineScope = CoroutineScope(Dispatchers.Main + Job())
    private var currentLang = "en-US"
    private var autoDetect = true
    private val deviceActionHandler = DeviceActionHandler(context)

    init {
        engineScope.launch {
            settingsRepository.getPreferredLanguage().collectLatest { lang ->
                currentLang = lang
            }
        }
        engineScope.launch {
            settingsRepository.getAutoDetectLanguage().collectLatest { auto ->
                autoDetect = auto
            }
        }
        // Observe STT state to update Engine state
        engineScope.launch {
            sttEngine.isListening.collectLatest { listening ->
                if (!listening && _state.value == VoiceState.LISTENING) {
                    _state.value = VoiceState.PROCESSING
                }
            }
        }
        engineScope.launch {
            ttsEngine.isSpeaking.collectLatest { speaking ->
                if (speaking && _state.value != VoiceState.SPEAKING) {
                    _state.value = VoiceState.SPEAKING
                } else if (!speaking && _state.value == VoiceState.SPEAKING) {
                    _state.value = VoiceState.IDLE
                }
            }
        }
    }

    override fun startListening() {
        if (_state.value == VoiceState.SPEAKING) {
            stopSpeaking()
        }
        _state.value = VoiceState.LISTENING
        val lang = if (autoDetect) "en-US" else currentLang // Simple fallback for now
        sttEngine.startListening(lang)
    }

    override fun stopListening() {
        sttEngine.stopListening()
    }

    override fun speak(text: String) {
        if (text.isBlank()) return

        // Intercept action commands
        if (text.contains("[ACTION:")) {
            val startIndex = text.indexOf("[ACTION:")
            val endIndex = text.indexOf("]", startIndex)
            if (endIndex != -1) {
                val actionString = text.substring(startIndex, endIndex + 1)
                deviceActionHandler.handleAction(actionString)
                val textToSpeak = text.substring(0, startIndex).trim()
                if (textToSpeak.isNotEmpty()) {
                    ttsEngine.speak(textToSpeak, currentLang)
                }
                return
            }
        }

        if (_state.value == VoiceState.LISTENING) stopListening()
        
        ttsEngine.speak(text, currentLang)
    }

    override fun stopSpeaking() {
        ttsEngine.stop()
        if (_state.value == VoiceState.SPEAKING) {
            _state.value = VoiceState.STOPPING
        }
    }

    override fun updateState(newState: VoiceState) {
        _state.value = newState
    }

    override fun destroy() {
        sttEngine.destroy()
        ttsEngine.destroy()
    }
}
