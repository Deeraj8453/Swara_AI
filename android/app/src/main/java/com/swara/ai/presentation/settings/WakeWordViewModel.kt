package com.swara.ai.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.service.WakeWordService
import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Wake Word Settings screen.
 * Reads and writes wake word prefs, starts/stops [WakeWordService] accordingly.
 */
@HiltViewModel
class WakeWordViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val wakeWordEnabled: StateFlow<Boolean> = settingsRepository
        .getWakeWordEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val sensitivity: StateFlow<Float> = settingsRepository
        .getWakeWordSensitivity()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.75f)

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setWakeWordEnabled(enabled)
            if (enabled) {
                WakeWordService.start(context)
            } else {
                WakeWordService.stop(context)
            }
        }
    }

    fun setSensitivity(value: Float) {
        viewModelScope.launch {
            settingsRepository.setWakeWordSensitivity(value)
        }
    }
}
