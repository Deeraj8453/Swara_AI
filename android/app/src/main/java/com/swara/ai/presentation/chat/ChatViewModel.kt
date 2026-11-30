package com.swara.ai.presentation.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.agent.PersonaEngine
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.ChatMemoryRepository
import com.swara.ai.domain.repository.ProductivityRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.StreamingChatRepository
import com.swara.ai.domain.voice.VoiceEngine
import com.swara.ai.domain.voice.VoiceIdentityRepository
import kotlinx.coroutines.launch

/**
 * ChatViewModel.kt
 *
 * Bridges shared [ChatPresenter] to Android ViewModel lifecycle, local reminder scheduling,
 * and backend user preference sync.
 */
class ChatViewModel(
    settingsRepository: SettingsRepository,
    personaEngine: PersonaEngine,
    agentOrchestrator: AgentOrchestrator,
    memoryRepository: ChatMemoryRepository,
    voiceEngine: VoiceEngine,
    streamingChatRepository: StreamingChatRepository,
    voiceIdentityRepository: VoiceIdentityRepository,
    private val productivityRepository: ProductivityRepository? = null,
    private val authRepository: AuthRepository? = null
) : ViewModel() {

    val presenter = ChatPresenter(
        settingsRepository = settingsRepository,
        personaEngine = personaEngine,
        agentOrchestrator = agentOrchestrator,
        memoryRepository = memoryRepository,
        voiceEngine = voiceEngine,
        streamingChatRepository = streamingChatRepository,
        voiceIdentityRepository = voiceIdentityRepository,
        scope = viewModelScope,
        onActionResult = { intent, actionJson ->
            if (intent == "CREATE_REMINDER" || intent == "UPDATE_REMINDER") {
                viewModelScope.launch {
                    productivityRepository?.scheduleLocalReminderFromAction(actionJson)
                }
            } else if (intent == "CREATE_NOTE") {
                viewModelScope.launch { productivityRepository?.refreshNotes() }
            } else if (intent == "CREATE_TASK" || intent == "COMPLETE_TASK") {
                viewModelScope.launch { productivityRepository?.refreshTodos() }
            }
        },
        onLanguageSelected = { langTag ->
            viewModelScope.launch {
                runCatching { authRepository?.updateUserProfile(preferredLanguage = langTag) }
            }
        }
    )

    fun onWakeWordTriggered() = presenter.onWakeWordTriggered()

    override fun onCleared() {
        super.onCleared()
        presenter.onCleared()
    }
}
