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
import com.swara.ai.domain.voice.OwnerIdentityState
import com.swara.ai.domain.voice.IdentityPolicyDecision
import com.swara.ai.domain.voice.ActionSensitivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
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
    
    /** Unified owner identity state machine - single source of truth */
    val ownerIdentityState: StateFlow<OwnerIdentityState> = voiceIdentityRepository.ownerIdentityState

    /** Whether the owner is verified with high confidence */
    val isVoiceVerified: StateFlow<Boolean> = ownerIdentityState.map { state ->
        state is OwnerIdentityState.VerifiedOwner
    }.stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), false)

    /** Current identity mode for UI: PUBLIC (limited) vs OWNER (full access) */
    val identityMode: StateFlow<IdentityMode> = ownerIdentityState.map { state ->
        when (state) {
            is OwnerIdentityState.VerifiedOwner -> IdentityMode.OWNER
            is OwnerIdentityState.LowConfidence -> IdentityMode.LIMITED
            is OwnerIdentityState.UnknownSpeaker -> IdentityMode.PUBLIC
            is OwnerIdentityState.StepUpRequired -> IdentityMode.STEP_UP_REQUIRED
            is OwnerIdentityState.Authenticating -> IdentityMode.STEP_UP_REQUIRED
            is OwnerIdentityState.Denied -> IdentityMode.DENIED
            is OwnerIdentityState.Error -> IdentityMode.ERROR
            else -> IdentityMode.PUBLIC // Unenrolled, Enrolling, Verifying
        }
    }.stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), IdentityMode.PUBLIC)

    // ── Private state ─────────────────────────────────────────────────────────

    private val sessionId: String = generateSessionId()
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
        presenterScope.launch {
            // Capture and verify speaker before starting conversation
            val identityState = voiceIdentityRepository.captureAndVerifySpeaker()
            handleWakeWordWithIdentity(identityState)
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

    private fun handleWakeWordWithIdentity(identityState: OwnerIdentityState) {
        when (identityState) {
            is OwnerIdentityState.VerifiedOwner -> {
                // High confidence - start normal conversation
                startListening()
            }
            is OwnerIdentityState.LowConfidence -> {
                // Low confidence - allow limited interaction, will need step-up for sensitive
                startListening()
            }
            is OwnerIdentityState.UnknownSpeaker -> {
                // Unknown speaker - allow only public mode
                startListening()
            }
            is OwnerIdentityState.EnrollmentRequired, is OwnerIdentityState.Unenrolled -> {
                // Not enrolled - respond with enrollment prompt
                val enrollmentMsg = ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "I don't recognize your voice. Please set up Voice Identity in Settings to use hands-free mode.",
                    isStreaming = false
                )
                _messages.value = _messages.value + enrollmentMsg
            }
            is OwnerIdentityState.StepUpRequired -> {
                // Step-up required - inform user
                val stepUpMsg = ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "This action requires additional verification. Please authenticate on your device.",
                    isStreaming = false
                )
                _messages.value = _messages.value + stepUpMsg
            }
            is OwnerIdentityState.Authenticating -> {
                val authMsg = ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "Authenticating...",
                    isStreaming = false
                )
                _messages.value = _messages.value + authMsg
            }
            is OwnerIdentityState.Denied -> {
                val deniedMsg = ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "Access denied: ${identityState.reason}",
                    isStreaming = false
                )
                _messages.value = _messages.value + deniedMsg
            }
            is OwnerIdentityState.Error -> {
                val errorMsg = ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "Voice verification error: ${identityState.message}",
                    isStreaming = false
                )
                _messages.value = _messages.value + errorMsg
            }
            else -> {
                // Enrolling, Verifying - wait
            }
        }
    }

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
        presenterScope.launch {
            // Classify request sensitivity and check identity policy
            val sensitivity = classifyRequestSensitivity(text)
            val decision = checkIdentityPolicy(sensitivity, text)
            
            when (decision) {
                is IdentityPolicyDecision.Deny -> {
                    val denyMsg = ChatMessage(
                        id = generateMessageId(),
                        role = "assistant",
                        content = "I can't help with that: ${decision.reason}",
                        isStreaming = false
                    )
                    _messages.value = _messages.value + denyMsg
                    return@launch
                }
                is IdentityPolicyDecision.RequireStepUp -> {
                    // Store pending message and request step-up
                    val stepUpMsg = ChatMessage(
                        id = generateMessageId(),
                        role = "assistant",
                        content = "This requires additional verification. Please authenticate on your device to proceed.",
                        isStreaming = false
                    )
                    _messages.value = _messages.value + stepUpMsg
                    // TODO: Trigger step-up auth flow on Android
                    return@launch
                }
                is IdentityPolicyDecision.AllowLimited -> {
                    // Allow but strip personal context
                    dispatchMessageWithContext(text, includePersonalContext = false)
                    return@launch
                }
                is IdentityPolicyDecision.Allow -> {
                    // Full access
                    dispatchMessageWithContext(text, includePersonalContext = true)
                    return@launch
                }
            }
        }
    }

    private fun classifyRequestSensitivity(text: String): ActionSensitivity {
        val lower = text.lowercase()
        
        // Critical actions - always require step-up
        if (lower.contains("delete") && (lower.contains("account") || lower.contains("all") || lower.contains("everything"))) {
            return ActionSensitivity.CRITICAL
        }
        if (lower.contains("password") || lower.contains("email") || lower.contains("payment") || lower.contains("financial")) {
            return ActionSensitivity.CRITICAL
        }
        
        // Sensitive actions - require verified owner or step-up
        if (lower.contains("delete") || lower.contains("remove") || lower.contains("send") || 
            lower.contains("call") || lower.contains("message") || lower.contains("transfer")) {
            return ActionSensitivity.SENSITIVE
        }
        
        // Personal actions - require verified owner
        if (lower.contains("my ") || lower.contains("mine") || lower.contains("personal") ||
            lower.contains("memory") || lower.contains("conversation") || lower.contains("history") ||
            lower.contains("preference") || lower.contains("setting") || lower.contains("calendar") ||
            lower.contains("contact") || lower.contains("notification")) {
            return ActionSensitivity.PERSONAL
        }
        
        // Default to public
        return ActionSensitivity.PUBLIC
    }

    private suspend fun checkIdentityPolicy(sensitivity: ActionSensitivity, actionName: String): IdentityPolicyDecision {
        // We no longer need _ownerIdentityStateSnapshot for checking if we can just call the suspend function
        return voiceIdentityRepository.checkActionAccess(sensitivity, actionName)
    }

    private fun dispatchMessageWithContext(text: String, includePersonalContext: Boolean) {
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
                autoDetect = autoDetect.value,
                includePersonalContext = includePersonalContext
            ).collect { chunk ->
                when (chunk) {
                    is StreamChunk.Token -> {
                        voiceEngine.updateState(VoiceState.AI_STREAMING)
                        fullText.append(chunk.text)
                        currentSentence.append(chunk.text)
                        
                        updateLastAssistantMessage(fullText.toString(), isStreaming = true)
                        
                        if (chunk.text.contains(Regex("[.!?\n]")) && currentSentence.length > 5) {
                            voiceEngine.speak(currentSentence.toString().trim())
                            currentSentence.clear()
                        }
                    }
                    is StreamChunk.Done -> {
                        val final = fullText.toString()
                        updateLastAssistantMessage(final, isStreaming = false)
                        persistMessage("assistant", final)
                        
                        if (currentSentence.isNotBlank()) {
                            voiceEngine.speak(currentSentence.toString().trim())
                        }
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

    // Snapshot of current owner identity state for sync checks
    private var _ownerIdentityStateSnapshot: OwnerIdentityState? = null
        private set

    init {
        presenterScope.launch {
            ownerIdentityState.collect { state ->
                _ownerIdentityStateSnapshot = state
            }
        }
    }
}

/** Identity mode for UI display */
enum class IdentityMode {
    PUBLIC,           // Unknown speaker - only generic responses
    LIMITED,          // Low confidence - limited personal access
    OWNER,            // Verified owner - full access
    STEP_UP_REQUIRED, // Step-up authentication needed
    DENIED,           // Access denied
    ERROR             // Error state
}

/** Platform-specific ID generation via expect/actual. */
expect fun generateSessionId(): String
expect fun generateMessageId(): String
