package com.swara.ai.domain.voice

import android.content.Context
import com.swara.ai.domain.productivity.DeviceActionHandler
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var currentLang = "en-US"
    private var autoDetect = true
    private var ttsEnabled = true
    private var speechRate = 1.0f
    private var voicePitch = 1.0f
    private val deviceActionHandler = DeviceActionHandler(context)

    init {
        engineScope.launch {
            settingsRepository.getPreferredLanguage().collectLatest { lang ->
                currentLang = lang.ifBlank { "en-US" }
            }
        }
        engineScope.launch {
            settingsRepository.getAutoDetectLanguage().collectLatest { auto ->
                autoDetect = auto
            }
        }
        engineScope.launch {
            settingsRepository.getTtsEnabled().collectLatest { enabled ->
                ttsEnabled = enabled
                if (!enabled) stopSpeaking()
            }
        }
        engineScope.launch {
            settingsRepository.getSpeechRate().collectLatest { rate ->
                speechRate = rate
                ttsEngine.configureSpeech(speechRate, voicePitch)
            }
        }
        engineScope.launch {
            settingsRepository.getVoicePitch().collectLatest { pitch ->
                voicePitch = pitch
                ttsEngine.configureSpeech(speechRate, voicePitch)
            }
        }
        // Track STT transitions safely so UI never hangs in PROCESSING on error
        engineScope.launch {
            sttEngine.isListening.collectLatest { listening ->
                if (!listening && _state.value == VoiceState.LISTENING) {
                    val hasErr = sttEngine.error.value != null
                    _state.value = if (hasErr) VoiceState.ERROR else VoiceState.PROCESSING
                }
            }
        }
        engineScope.launch {
            sttEngine.error.collectLatest { err ->
                if (!err.isNullOrBlank() &&
                    (_state.value == VoiceState.LISTENING || _state.value == VoiceState.PROCESSING)
                ) {
                    _state.value = VoiceState.ERROR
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
        // Always pass the active selected language (kn-IN / hi-IN / en-US) rather than forcing en-US
        val lang = currentLang.ifBlank { "en-US" }
        sttEngine.startListening(lang)
    }

    override fun stopListening() {
        sttEngine.stopListening()
        if (_state.value == VoiceState.LISTENING && sttEngine.partialText.value.isBlank()) {
            _state.value = VoiceState.IDLE
        }
    }

    override fun speak(text: String) {
        speak(text, currentLang)
    }

    override fun speak(text: String, languageCode: String) {
        if (text.isBlank()) return

        val resolvedLang = languageCode.ifBlank { currentLang }

        if (text.contains("[ACTION:")) {
            val startIndex = text.indexOf("[ACTION:")
            val endIndex = text.indexOf("]", startIndex)
            if (endIndex != -1) {
                val actionString = text.substring(startIndex, endIndex + 1)
                deviceActionHandler.handleAction(actionString)
                val textToSpeak = text.substring(0, startIndex).trim()
                if (textToSpeak.isNotEmpty() && ttsEnabled) {
                    ttsEngine.configureSpeech(speechRate, voicePitch)
                    ttsEngine.speak(textToSpeak, resolvedLang)
                }
                return
            }
        }

        if (!ttsEnabled) return
        if (_state.value == VoiceState.LISTENING) stopListening()

        ttsEngine.configureSpeech(speechRate, voicePitch)
        ttsEngine.speak(text, resolvedLang)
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
