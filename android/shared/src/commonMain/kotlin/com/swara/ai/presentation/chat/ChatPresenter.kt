package com.swara.ai.presentation.chat

import com.swara.ai.domain.agent.AgentEvent
import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.agent.Persona
import com.swara.ai.domain.agent.PersonaEngine
import com.swara.ai.domain.repository.ChatMemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.voice.VoiceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * ChatPresenter.kt
 *
 * Platform-independent presenter containing all Chat business logic.
 * Both Android (via ChatViewModel wrapper) and iOS (directly) use this.
 *
 * No android.* imports. No androidx.* imports.
 */
class ChatPresenter(
    private val settingsRepository: SettingsRepository,
    private val personaEngine: PersonaEngine,
    private val agentOrchestrator: AgentOrchestrator,
    private val memoryRepository: ChatMemoryRepository,
    private val voiceEngine: VoiceEngine,
    scope: CoroutineScope? = null
) {
    /** The coroutine scope. Android passes viewModelScope; iOS provides its own. */
    private val presenterScope: CoroutineScope = scope ?: CoroutineScope(SupervisorJob())

    // ── Exposed state ─────────────────────────────────────────────────────────

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _conversationState = MutableStateFlow(ConversationState.IDLE)
    val conversationState: StateFlow<ConversationState> = _conversationState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    val preferredLanguage: StateFlow<String> = settingsRepository.getPreferredLanguage()
        .stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), "en-US")

    val autoDetect: StateFlow<Boolean> = settingsRepository.getAutoDetectLanguage()
        .stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), true)

    val activePersonaId: StateFlow<String> = settingsRepository.getActivePersonaId()
        .stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), "default")

    val availablePersonas: List<Persona> = personaEngine.personas

    // ── Private state ─────────────────────────────────────────────────────────

    private val sessionId: String = generateSessionId()
    private var currentTaskId: String? = null
    private val taskAccumulator = mutableMapOf<String, StringBuilder>()
    private val taskSentenceBuffer = mutableMapOf<String, StringBuilder>()

    init {
        observeVoiceEngine()
        observeAgentEvents()
    }

    // ── Public API ────────────────────────────────────────────────────────────

    fun onInputTextChanged(text: String) {
        _inputText.value = text
    }

    fun selectPersona(id: String) {
        presenterScope.launch {
            settingsRepository.setActivePersonaId(id)
        }
    }

    fun sendTextMessage() {
        val text = _inputText.value.trim()
        if (text.isBlank() || _conversationState.value == ConversationState.THINKING) return
        _inputText.value = ""
        dispatchMessage(text)
    }

    fun toggleListening() {
        when (_conversationState.value) {
            ConversationState.IDLE, ConversationState.ERROR -> startListening()
            ConversationState.LISTENING -> stopListening()
            ConversationState.SPEAKING -> interruptAndListen()
            else -> Unit
        }
    }

    fun onWakeWordTriggered() {
        if (_conversationState.value == ConversationState.IDLE) startListening()
    }

    fun interrupt() {
        currentTaskId?.let {
            presenterScope.launch { agentOrchestrator.cancel(it) }
        }
        voiceEngine.stopListening()
        voiceEngine.speak("")    // empty = stop TTS
        _conversationState.value = ConversationState.INTERRUPTED
        presenterScope.launch {
            delay(300)
            _conversationState.value = ConversationState.IDLE
        }
    }

    fun retryLastMessage() {
        val lastUser = _messages.value.lastOrNull { it.role == "user" } ?: return
        // Remove the last failed assistant response if present
        val truncated = _messages.value.dropLastWhile { it.role == "assistant" }
        _messages.value = truncated
        dispatchMessage(lastUser.content)
    }

    fun clearConversation() {
        presenterScope.launch {
            memoryRepository.clearHistory()
            _messages.value = emptyList()
            _conversationState.value = ConversationState.IDLE
        }
    }

    /** Called when the presenter is being destroyed (activity/view gone). */
    fun onCleared() {
        voiceEngine.stopListening()
        presenterScope.launch { agentOrchestrator.cancelAll() }
    }

    // ── Private pipeline ──────────────────────────────────────────────────────

    private fun startListening() {
        _conversationState.value = ConversationState.LISTENING
        _partialTranscript.value = ""
        voiceEngine.startListening()
    }

    private fun stopListening() {
        voiceEngine.stopListening()
        _conversationState.value = ConversationState.IDLE
    }

    private fun interruptAndListen() {
        currentTaskId?.let {
            presenterScope.launch { agentOrchestrator.cancel(it) }
        }
        voiceEngine.speak("")
        startListening()
    }

    private fun observeVoiceEngine() {
        presenterScope.launch {
            voiceEngine.partialText.collect { partial ->
                if (_conversationState.value == ConversationState.LISTENING) {
                    _partialTranscript.value = partial
                }
            }
        }
        presenterScope.launch {
            voiceEngine.finalText.collect { text ->
                if (text.isNotBlank() && _conversationState.value == ConversationState.LISTENING) {
                    _partialTranscript.value = ""
                    dispatchMessage(text)
                }
            }
        }
        presenterScope.launch {
            voiceEngine.isSpeaking.collect { speaking ->
                if (speaking) {
                    _conversationState.value = ConversationState.SPEAKING
                } else if (_conversationState.value == ConversationState.SPEAKING) {
                    _conversationState.value = ConversationState.COMPLETED
                    delay(500)
                    _conversationState.value = ConversationState.IDLE
                }
            }
        }
        presenterScope.launch {
            voiceEngine.isListening.collect { listening ->
                if (!listening && _conversationState.value == ConversationState.LISTENING) {
                    _conversationState.value = ConversationState.IDLE
                }
            }
        }
    }

    private fun observeAgentEvents() {
        presenterScope.launch {
            agentOrchestrator.events.collect { event ->
                when (event) {
                    is AgentEvent.StepStarted -> {
                        if (event.taskId == currentTaskId) {
                            addAgentStep("Tool: ${event.step.toolName ?: "Thinking..."}")
                        }
                    }
                    is AgentEvent.AiToken -> {
                        if (event.taskId == currentTaskId) {
                            _conversationState.value = ConversationState.STREAMING
                            val acc = taskAccumulator.getOrPut(event.taskId) { StringBuilder() }
                            val buffer = taskSentenceBuffer.getOrPut(event.taskId) { StringBuilder() }
                            acc.append(event.token)
                            buffer.append(event.token)
                            updateLastAssistantMessage(acc.toString(), isStreaming = true)
                            if (event.token.contains(Regex("[.!?]")) && buffer.length > 20) {
                                voiceEngine.speak(buffer.toString())
                                buffer.clear()
                            }
                        }
                    }
                    is AgentEvent.TaskCompleted -> {
                        if (event.task.id == currentTaskId) {
                            val finalResult = event.task.finalResult
                                ?: taskAccumulator[event.task.id]?.toString() ?: ""
                            updateLastAssistantMessage(finalResult, isStreaming = false)
                            persistMessage("assistant", finalResult)
                            val buffer = taskSentenceBuffer[event.task.id]
                            if (buffer != null && buffer.isNotEmpty()) {
                                voiceEngine.speak(buffer.toString())
                            }
                            taskAccumulator.remove(event.task.id)
                            taskSentenceBuffer.remove(event.task.id)
                            currentTaskId = null
                            _conversationState.value = ConversationState.COMPLETED
                        }
                    }
                    is AgentEvent.TaskFailed -> {
                        if (event.task.id == currentTaskId) {
                            updateLastAssistantMessage(
                                "I encountered an error: ${event.reason}",
                                isStreaming = false
                            )
                            _conversationState.value = ConversationState.ERROR
                            currentTaskId = null
                        }
                    }
                    is AgentEvent.WaitingForUser -> {
                        if (event.taskId == currentTaskId) {
                            updateLastAssistantMessage(event.prompt, isStreaming = false)
                            voiceEngine.speak(event.prompt)
                            _conversationState.value = ConversationState.IDLE
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun dispatchMessage(text: String) {
        val userMsg = ChatMessage(
            id = generateMessageId(),
            role = "user",
            content = text
        )
        _messages.value = _messages.value + userMsg
        persistMessage("user", text)

        val assistantMsg = ChatMessage(
            id = generateMessageId(),
            role = "assistant",
            content = "",
            isStreaming = true
        )
        _messages.value = _messages.value + assistantMsg
        _conversationState.value = ConversationState.THINKING

        val context = _messages.value.takeLast(10).map { "${it.role}: ${it.content}" }
        currentTaskId = agentOrchestrator.submit(text, context)
    }

    private fun updateLastAssistantMessage(content: String, isStreaming: Boolean) {
        val list = _messages.value.toMutableList()
        val idx = list.indexOfLast { it.role == "assistant" }
        if (idx >= 0) {
            list[idx] = list[idx].copy(content = content, isStreaming = isStreaming)
            _messages.value = list
        }
    }

    private fun addAgentStep(stepStr: String) {
        val list = _messages.value.toMutableList()
        val idx = list.indexOfLast { it.role == "assistant" }
        if (idx >= 0) {
            val msg = list[idx]
            list[idx] = msg.copy(agentSteps = msg.agentSteps + stepStr)
            _messages.value = list
        }
    }

    private fun persistMessage(role: String, content: String) {
        if (content.isBlank()) return
        presenterScope.launch {
            memoryRepository.saveMessage(sessionId, role, content, preferredLanguage.value)
        }
    }
}

/** Platform-specific ID generation via expect/actual. */
expect fun generateSessionId(): String
expect fun generateMessageId(): String
