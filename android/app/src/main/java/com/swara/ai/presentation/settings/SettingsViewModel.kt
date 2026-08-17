package com.swara.ai.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val preferredLanguage: StateFlow<String> = settingsRepository.getPreferredLanguage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "en-US")

    val autoDetectLanguage: StateFlow<Boolean> = settingsRepository.getAutoDetectLanguage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val speechRate: StateFlow<Float> = settingsRepository.getSpeechRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1.0f)

    val voicePitch: StateFlow<Float> = settingsRepository.getVoicePitch()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1.0f)

    fun setPreferredLanguage(lang: String) {
        viewModelScope.launch { settingsRepository.setPreferredLanguage(lang) }
    }

    fun setAutoDetectLanguage(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoDetectLanguage(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { settingsRepository.setSpeechRate(rate) }
    }

    fun setVoicePitch(pitch: Float) {
        viewModelScope.launch { settingsRepository.setVoicePitch(pitch) }
    }
}
