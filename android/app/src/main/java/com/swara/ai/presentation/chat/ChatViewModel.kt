package com.swara.ai.presentation.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.agent.PersonaEngine
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.StreamingChatRepository
import com.swara.ai.domain.voice.VoiceEngine
import com.swara.ai.domain.voice.VoiceIdentityRepository

/**
 * ChatViewModel.kt
 *
 * Thin Android lifecycle wrapper around the shared [ChatPresenter].
 * All business logic lives in [ChatPresenter] (commonMain).
 * This class only wires the viewModelScope and exposes the presenter.
 */
class ChatViewModel(
    settingsRepository: SettingsRepository,
    personaEngine: PersonaEngine,
    agentOrchestrator: AgentOrchestrator,
    memoryRepository: MemoryRepository,
    voiceEngine: VoiceEngine,
    streamingChatRepository: StreamingChatRepository,
    voiceIdentityRepository: VoiceIdentityRepository
) : ViewModel() {

    val presenter = ChatPresenter(
        settingsRepository = settingsRepository,
        personaEngine = personaEngine,
        agentOrchestrator = agentOrchestrator,
        memoryRepository = memoryRepository,
        voiceEngine = voiceEngine,
        streamingChatRepository = streamingChatRepository,
        voiceIdentityRepository = voiceIdentityRepository,
        scope = viewModelScope
    )

    /** Relay from MainActivity when wake word service fires. */
    fun onWakeWordTriggered() = presenter.onWakeWordTriggered()

    override fun onCleared() {
        super.onCleared()
        presenter.onCleared()
    }
}
