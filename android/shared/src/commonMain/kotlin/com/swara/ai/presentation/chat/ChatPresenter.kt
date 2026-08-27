package com.swara.ai.presentation.chat

import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.agent.Persona
import com.swara.ai.domain.agent.PersonaEngine
import com.swara.ai.domain.repository.ChatMemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.StreamChunk
import com.swara.ai.domain.repository.StreamingChatRepository
import com.swara.ai.domain.voice.VoiceEngine
import com.swara.ai.domain.voice.VoiceState
import com.swara.ai.domain.voice.VerificationState
import com.swara.ai.domain.voice.VoiceIdentityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
    private val streamingChatRepository: StreamingChatRepository,
    private val voiceIdentityRepository: VoiceIdentityRepository,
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

    // Voice Identity state
    val voiceIdentityStatus: StateFlow<com.swara.ai.domain.voice.VoiceIdentityStatus> = voiceIdentityRepository.voiceIdentityStatus
    val verificationState: StateFlow<VerificationState> = voiceIdentityRepository.verificationState
    val isVoiceVerified: StateFlow<Boolean> = combine(voiceIdentityStatus, verificationState) { status, state ->
        status is com.swara.ai.domain.voice.VoiceIdentityStatus.Enrolled && state is VerificationState.Verified
    }.stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), false)

    // ── Private state ─────────────────────────────────────────────────────────

    private val sessionId: String = generateSessionId()
    // currentTaskId and agent task buffers are reserved for future tool-calling path
    private var streamJob: Job? = null

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    init {
        observeVoiceEngine()
        observeAgentEvents()
        observeConnectionState()
        streamingChatRepository.connect()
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
        when (_conversationState.value) {
            ConversationState.IDLE, ConversationState.ERROR, ConversationState.INTERRUPTED -> startListening()
            ConversationState.SPEAKING, ConversationState.STREAMING, ConversationState.THINKING, ConversationState.TRANSCRIBING -> interruptAndListen()
            ConversationState.LISTENING -> Unit
            else -> Unit
        }
    }

    fun interrupt() {
        streamJob?.cancel()
        streamJob = null
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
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
        streamingChatRepository.disconnect()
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
        streamJob?.cancel()
        streamJob = null
        voiceEngine.stopSpeaking()
        startListening()
    }

    private fun observeVoiceEngine() {
        presenterScope.launch {
            voiceEngine.sttEngine.partialText.collect { partial ->
                if (voiceEngine.state.value == VoiceState.LISTENING) {
                    _partialTranscript.value = partial
                }
            }
        }
        presenterScope.launch {
            voiceEngine.sttEngine.finalText.collect { text ->
                if (text.isNotBlank() && voiceEngine.state.value == VoiceState.PROCESSING) {
                    _partialTranscript.value = ""
                    dispatchMessage(text)
                }
            }
        }
        presenterScope.launch {
            voiceEngine.state.collect { state ->
                // Map VoiceState to ConversationState for the UI
                _conversationState.value = when (state) {
                    VoiceState.IDLE -> ConversationState.IDLE
                    VoiceState.REQUESTING_PERMISSION -> ConversationState.IDLE
                    VoiceState.LISTENING -> ConversationState.LISTENING
                    VoiceState.PROCESSING -> ConversationState.TRANSCRIBING
                    VoiceState.SENDING -> ConversationState.THINKING
                    VoiceState.AI_STREAMING -> ConversationState.STREAMING
                    VoiceState.SPEAKING -> ConversationState.SPEAKING
                    VoiceState.STOPPING -> ConversationState.INTERRUPTED
                    VoiceState.ERROR -> ConversationState.ERROR
                    VoiceState.CANCELLED -> ConversationState.IDLE
                }
                
                if (state == VoiceState.STOPPING) {
                    delay(300)
                    voiceEngine.updateState(VoiceState.IDLE)
                }
            }
        }
    }

    private fun observeConnectionState() {
        presenterScope.launch {
            streamingChatRepository.isConnected.collect { connected ->
                val current = _connectionState.value
                _connectionState.value = when {
                    connected -> ConnectionState.CONNECTED
                    current == ConnectionState.CONNECTED -> ConnectionState.RECONNECTING
                    else -> ConnectionState.DISCONNECTED
                }
            }
        }
    }

    private fun observeAgentEvents() {
        // AgentOrchestrator events observer — retained for future tool-calling path.
        // Primary chat now routes through StreamingChatRepository (backend WS).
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
        voiceEngine.updateState(VoiceState.SENDING)

        val fullText = StringBuilder()
        var currentSentence = StringBuilder()
        
        streamJob?.cancel()
        streamJob = presenterScope.launch {
            streamingChatRepository.streamMessage(
                text = text,
                preferredLanguage = preferredLanguage.value,
                autoDetect = autoDetect.value
            ).collect { chunk ->
                when (chunk) {
                    is StreamChunk.Token -> {
                        voiceEngine.updateState(VoiceState.AI_STREAMING)
                        fullText.append(chunk.text)
                        currentSentence.append(chunk.text)
                        
                        updateLastAssistantMessage(fullText.toString(), isStreaming = true)
                        
                        // Buffer by sentence for TTS
                        if (chunk.text.contains(Regex("[.!?\n]")) && currentSentence.length > 5) {
                            voiceEngine.speak(currentSentence.toString().trim())
                            currentSentence.clear()
                        }
                    }
                    is StreamChunk.Done -> {
                        val final = fullText.toString()
                        updateLastAssistantMessage(final, isStreaming = false)
                        persistMessage("assistant", final)
                        
                        // Speak any remaining text
                        if (currentSentence.isNotBlank()) {
                            voiceEngine.speak(currentSentence.toString().trim())
                        }
                        
                        // State transition handled by VoiceEngine (SPEAKING -> IDLE)
                    }
                    is StreamChunk.Error -> {
                        updateLastAssistantMessage(
                            if (fullText.isNotEmpty()) fullText.toString()
                            else "I'm having trouble connecting. Please try again.",
                            isStreaming = false,
                            isError = true
                        )
                        voiceEngine.updateState(VoiceState.ERROR)
                    }
                }
            }
        }
    }

    private fun updateLastAssistantMessage(content: String, isStreaming: Boolean, isError: Boolean = false) {
        val list = _messages.value.toMutableList()
        val idx = list.indexOfLast { it.role == "assistant" }
        if (idx >= 0) {
            list[idx] = list[idx].copy(content = content, isStreaming = isStreaming, isError = isError)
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
