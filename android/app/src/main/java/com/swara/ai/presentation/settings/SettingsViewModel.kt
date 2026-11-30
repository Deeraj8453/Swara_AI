package com.swara.ai.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.BackendHealth
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.voice.VoiceEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository? = null,
    private val voiceEngine: VoiceEngine? = null,
    private val memoryRepository: MemoryRepository? = null
) : ViewModel() {

    val preferredLanguage: StateFlow<String> = settingsRepository.getPreferredLanguage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "en-US")

    val autoDetectLanguage: StateFlow<Boolean> = settingsRepository.getAutoDetectLanguage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val speechRate: StateFlow<Float> = settingsRepository.getSpeechRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1.0f)

    val voicePitch: StateFlow<Float> = settingsRepository.getVoicePitch()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1.0f)

    val ttsEnabled: StateFlow<Boolean> = settingsRepository.getTtsEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val saveMemoryConsent: StateFlow<Boolean> = settingsRepository.getSaveMemoryConsent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backendBaseUrl: StateFlow<String> = settingsRepository.getBackendBaseUrl()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), settingsRepository.getCurrentBackendBaseUrl())

    private val _healthStatus = MutableStateFlow<BackendHealth?>(null)
    val healthStatus: StateFlow<BackendHealth?> = _healthStatus.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _loggedOut = MutableStateFlow(false)
    val loggedOut: StateFlow<Boolean> = _loggedOut.asStateFlow()

    init {
        testConnection()
    }

    fun setPreferredLanguage(lang: String) {
        viewModelScope.launch {
            settingsRepository.setPreferredLanguage(lang)
            runCatching { authRepository?.updateUserProfile(preferredLanguage = lang) }
        }
    }

    fun setAutoDetectLanguage(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoDetectLanguage(enabled) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setTtsEnabled(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { settingsRepository.setSpeechRate(rate) }
    }

    fun setVoicePitch(pitch: Float) {
        viewModelScope.launch { settingsRepository.setVoicePitch(pitch) }
    }

    fun setSaveMemoryConsent(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSaveMemoryConsent(enabled) }
    }

    fun saveBackendBaseUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.setBackendBaseUrl(url)
            testConnection()
            _actionMessage.value = "Server URL updated."
        }
    }

    fun testConnection() {
        viewModelScope.launch {
            _healthStatus.value = authRepository?.checkHealth()?.getOrNull()
        }
    }

    fun testVoiceOutput(langTag: String) {
        val sample = when {
            langTag.startsWith("kn", ignoreCase = true) -> "ನಮಸ್ಕಾರ, ನಾನು ಸ್ವರ ಎಐ. ನಿಮ್ಮ ಧ್ವನಿಯೇ ಆಜ್ಞೆ."
            langTag.startsWith("hi", ignoreCase = true) -> "नमस्ते, मैं स्वरा एआई हूँ। आपकी आवाज़ ही आदेश है।"
            else -> "Hello, I am Swara AI. Your voice is the command."
        }
        voiceEngine?.speak(sample, langTag)
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            val res = memoryRepository?.deleteAllMemories(hardDelete = false)
            _actionMessage.value = if (res?.isSuccess == true) {
                "All stored memories cleared."
            } else {
                "Could not clear memories."
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            authRepository?.logout()
            _loggedOut.value = true
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }
}
