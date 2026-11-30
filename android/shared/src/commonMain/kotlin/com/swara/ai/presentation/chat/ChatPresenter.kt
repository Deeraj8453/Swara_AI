package com.swara.ai.presentation.chat

import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.agent.Persona
import com.swara.ai.domain.agent.PersonaEngine
import com.swara.ai.domain.repository.ChatMemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.StreamChunk
import com.swara.ai.domain.repository.StreamingChatRepository
import com.swara.ai.domain.voice.ActionSensitivity
import com.swara.ai.domain.voice.IdentityPolicyDecision
import com.swara.ai.domain.voice.OwnerIdentityState
import com.swara.ai.domain.voice.VerificationState
import com.swara.ai.domain.voice.VoiceEngine
import com.swara.ai.domain.voice.VoiceIdentityRepository
import com.swara.ai.domain.voice.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * ChatPresenter.kt
 *
 * Platform-independent presenter containing all Chat & Voice assistant logic.
 * Supports multilingual Kannada (kn-IN), Hindi (hi-IN), and English (en-US) interaction.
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
    scope: CoroutineScope? = null,
    private val onActionResult: ((intent: String, actionJson: String) -> Unit)? = null,
    private val onLanguageSelected: ((languageTag: String) -> Unit)? = null
) {
    private val presenterScope: CoroutineScope = scope ?: CoroutineScope(SupervisorJob())

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _conversationState = MutableStateFlow(ConversationState.IDLE)
    val conversationState: StateFlow<ConversationState> = _conversationState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    /** Siri / Alexa style continuous hands-free voice loop (re-listens after Swara finishes answering). */
    private val _handsFreeVoiceLoop = MutableStateFlow(true)
    val handsFreeVoiceLoop: StateFlow<Boolean> = _handsFreeVoiceLoop.asStateFlow()

    /** Enforces phone-owner-only voice access once owner voice identity is enrolled. */
    private val _ownerVoiceLockEnabled = MutableStateFlow(true)
    val ownerVoiceLockEnabled: StateFlow<Boolean> = _ownerVoiceLockEnabled.asStateFlow()

    private var activeVoiceConversation = false
    private var userRequestedStop = false

    val preferredLanguage: StateFlow<String> = settingsRepository.getPreferredLanguage()
        .stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), "en-US")

    val autoDetect: StateFlow<Boolean> = settingsRepository.getAutoDetectLanguage()
        .stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), true)

    val activePersonaId: StateFlow<String> = settingsRepository.getActivePersonaId()
        .stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), "default")

    val availablePersonas: List<Persona> = personaEngine.personas

    val voiceIdentityStatus: StateFlow<com.swara.ai.domain.voice.VoiceIdentityStatus> = voiceIdentityRepository.voiceIdentityStatus
    val verificationState: StateFlow<VerificationState> = voiceIdentityRepository.verificationState
    val ownerIdentityState: StateFlow<OwnerIdentityState> = voiceIdentityRepository.ownerIdentityState

    val isVoiceVerified: StateFlow<Boolean> = ownerIdentityState.map { state ->
        state is OwnerIdentityState.VerifiedOwner
    }.stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), false)

    val identityMode: StateFlow<IdentityMode> = ownerIdentityState.map { state ->
        when (state) {
            is OwnerIdentityState.VerifiedOwner -> IdentityMode.OWNER
            is OwnerIdentityState.LowConfidence -> IdentityMode.LIMITED
            is OwnerIdentityState.UnknownSpeaker -> IdentityMode.PUBLIC
            is OwnerIdentityState.StepUpRequired -> IdentityMode.STEP_UP_REQUIRED
            is OwnerIdentityState.Authenticating -> IdentityMode.STEP_UP_REQUIRED
            is OwnerIdentityState.Denied -> IdentityMode.DENIED
            is OwnerIdentityState.Error -> IdentityMode.ERROR
            else -> IdentityMode.PUBLIC
        }
    }.stateIn(presenterScope, SharingStarted.WhileSubscribed(5000), IdentityMode.PUBLIC)

    private val sessionId: String = generateSessionId()
    private var streamJob: Job? = null

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private var _ownerIdentityStateSnapshot: OwnerIdentityState? = null
        private set

    init {
        observeVoiceEngine()
        observeConnectionState()
        presenterScope.launch {
            ownerIdentityState.collect { state ->
                _ownerIdentityStateSnapshot = state
            }
        }
        streamingChatRepository.connect()
    }

    fun onInputTextChanged(text: String) {
        _inputText.value = text
    }

    fun selectPersona(id: String) {
        presenterScope.launch {
            settingsRepository.setActivePersonaId(id)
        }
    }

    fun selectLanguage(langTag: String) {
        _voiceError.value = null
        presenterScope.launch {
            settingsRepository.setPreferredLanguage(langTag)
        }
        onLanguageSelected?.invoke(langTag)
    }

    fun setHandsFreeVoiceLoop(enabled: Boolean) {
        _handsFreeVoiceLoop.value = enabled
        if (!enabled) activeVoiceConversation = false
    }

    fun setOwnerVoiceLock(enabled: Boolean) {
        _ownerVoiceLockEnabled.value = enabled
    }

    fun clearVoiceError() {
        _voiceError.value = null
        if (_conversationState.value == ConversationState.ERROR) {
            _conversationState.value = ConversationState.IDLE
            voiceEngine.updateState(VoiceState.IDLE)
        }
    }

    fun onMicrophonePermissionDenied() {
        _voiceError.value = "Microphone permission was denied. Grant audio access in Android settings or type your message below."
    }

    fun sendQuickPrompt(text: String) {
        if (text.isBlank()) return
        dispatchMessage(text.trim())
    }

    fun sendTextMessage() {
        val text = _inputText.value.trim()
        if (text.isBlank() || _conversationState.value == ConversationState.THINKING) return
        _inputText.value = ""
        dispatchMessage(text)
    }

    fun toggleListening() {
        _voiceError.value = null
        when (_conversationState.value) {
            ConversationState.IDLE,
            ConversationState.ERROR,
            ConversationState.COMPLETED -> startListening()
            ConversationState.LISTENING -> stopListening()
            ConversationState.SPEAKING -> interruptAndListen()
            else -> Unit
        }
    }

    fun onWakeWordTriggered() {
        presenterScope.launch {
            val identityState = voiceIdentityRepository.captureAndVerifySpeaker()
            handleWakeWordWithIdentity(identityState)
        }
    }

    fun interrupt() {
        userRequestedStop = true
        activeVoiceConversation = false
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

    fun onCleared() {
        voiceEngine.stopListening()
        streamingChatRepository.disconnect()
    }

    private fun handleWakeWordWithIdentity(identityState: OwnerIdentityState) {
        when (identityState) {
            is OwnerIdentityState.VerifiedOwner -> startListening()
            is OwnerIdentityState.LowConfidence,
            is OwnerIdentityState.UnknownSpeaker -> {
                val msg = "Access locked. Only the verified phone owner can talk with SWARA AI."
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = msg,
                    isStreaming = false
                )
                voiceEngine.speak(msg, preferredLanguage.value.ifBlank { "en-US" })
            }
            is OwnerIdentityState.EnrollmentRequired,
            is OwnerIdentityState.Unenrolled -> {
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "I don't recognize your voice yet. Tap Settings → Voice Identity to enroll.",
                    isStreaming = false
                )
            }
            is OwnerIdentityState.StepUpRequired -> {
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "This action requires device authentication to proceed.",
                    isStreaming = false
                )
            }
            is OwnerIdentityState.Authenticating -> {
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "Verifying identity…",
                    isStreaming = false
                )
            }
            is OwnerIdentityState.Enrolling,
            OwnerIdentityState.Verifying -> {
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "Checking owner voice identity…",
                    isStreaming = false
                )
            }
            is OwnerIdentityState.Denied -> {
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "Access denied: ${identityState.reason}",
                    isStreaming = false
                )
            }
            is OwnerIdentityState.Error -> {
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = "Voice verification error: ${identityState.message}",
                    isStreaming = false
                )
            }
        }
    }

    private fun startListening() {
        userRequestedStop = false
        activeVoiceConversation = true
        _conversationState.value = ConversationState.LISTENING
        _partialTranscript.value = ""
        voiceEngine.startListening()
    }

    private fun stopListening() {
        activeVoiceConversation = false
        voiceEngine.stopListening()
        if (_partialTranscript.value.isBlank()) {
            _conversationState.value = ConversationState.IDLE
        }
    }

    private fun interruptAndListen() {
        userRequestedStop = false
        activeVoiceConversation = true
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
                if (text.isNotBlank() &&
                    (voiceEngine.state.value == VoiceState.PROCESSING || voiceEngine.state.value == VoiceState.LISTENING)
                ) {
                    _partialTranscript.value = ""
                    dispatchMessage(text)
                }
            }
        }
        presenterScope.launch {
            voiceEngine.sttEngine.error.collect { err ->
                if (!err.isNullOrBlank()) {
                    _partialTranscript.value = ""
                    _voiceError.value = err
                    if (voiceEngine.state.value == VoiceState.LISTENING ||
                        voiceEngine.state.value == VoiceState.PROCESSING ||
                        voiceEngine.state.value == VoiceState.ERROR
                    ) {
                        voiceEngine.updateState(VoiceState.IDLE)
                        _conversationState.value = ConversationState.IDLE
                    }
                }
            }
        }
        presenterScope.launch {
            voiceEngine.ttsEngine.error.collect { err ->
                if (!err.isNullOrBlank()) {
                    _voiceError.value = err
                }
            }
        }
        presenterScope.launch {
            var previousState = VoiceState.IDLE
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
                } else if (previousState == VoiceState.SPEAKING &&
                    state == VoiceState.IDLE &&
                    _handsFreeVoiceLoop.value &&
                    activeVoiceConversation &&
                    !userRequestedStop
                ) {
                    delay(450)
                    if (_conversationState.value == ConversationState.IDLE && !userRequestedStop) {
                        startListening()
                    }
                }
                previousState = state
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

    private fun dispatchMessage(text: String) {
        presenterScope.launch {
            // Owner-only lock: when voice identity is enrolled, only VerifiedOwner may converse with Swara
            if (_ownerVoiceLockEnabled.value &&
                voiceIdentityStatus.value is com.swara.ai.domain.voice.VoiceIdentityStatus.Enrolled &&
                _ownerIdentityStateSnapshot !is OwnerIdentityState.VerifiedOwner
            ) {
                val lockReply = "Voice locked. Only the verified phone owner can talk with SWARA AI."
                _messages.value = _messages.value + ChatMessage(
                    id = generateMessageId(),
                    role = "assistant",
                    content = lockReply,
                    isStreaming = false
                )
                voiceEngine.speak(lockReply, preferredLanguage.value.ifBlank { "en-US" })
                return@launch
            }

            val sensitivity = classifyRequestSensitivity(text)
            val decision = checkIdentityPolicy(sensitivity, text)

            when (decision) {
                is IdentityPolicyDecision.Deny -> {
                    val denyMsg = "I can't help with that: ${decision.reason}"
                    _messages.value = _messages.value + ChatMessage(
                        id = generateMessageId(),
                        role = "assistant",
                        content = denyMsg,
                        isStreaming = false
                    )
                    voiceEngine.speak(denyMsg, preferredLanguage.value.ifBlank { "en-US" })
                    return@launch
                }
                is IdentityPolicyDecision.RequireStepUp -> {
                    val stepMsg = "This requires additional verification. Please authenticate on your device to proceed."
                    _messages.value = _messages.value + ChatMessage(
                        id = generateMessageId(),
                        role = "assistant",
                        content = stepMsg,
                        isStreaming = false
                    )
                    voiceEngine.speak(stepMsg, preferredLanguage.value.ifBlank { "en-US" })
                    return@launch
                }
                is IdentityPolicyDecision.AllowLimited -> {
                    dispatchMessageWithContext(text, includePersonalContext = false)
                }
                is IdentityPolicyDecision.Allow -> {
                    dispatchMessageWithContext(text, includePersonalContext = true)
                }
            }
        }
    }

    private fun classifyRequestSensitivity(text: String): ActionSensitivity {
        val lower = text.lowercase()
        if (lower.contains("delete") && (lower.contains("account") || lower.contains("all") || lower.contains("everything"))) {
            return ActionSensitivity.CRITICAL
        }
        if (lower.contains("password") || lower.contains("otp") || lower.contains("pin") || lower.contains("payment") || lower.contains("financial")) {
            return ActionSensitivity.CRITICAL
        }
        if (lower.contains("transfer")) {
            return ActionSensitivity.SENSITIVE
        }
        if (lower.contains("remind") || lower.contains("note") || lower.contains("task") || lower.contains("todo") || lower.contains("remember") || lower.contains("memory") || lower.contains("my ")) {
            return ActionSensitivity.PERSONAL
        }
        return ActionSensitivity.PUBLIC
    }

    private suspend fun checkIdentityPolicy(sensitivity: ActionSensitivity, actionName: String): IdentityPolicyDecision {
        return voiceIdentityRepository.checkActionAccess(sensitivity, actionName)
    }

    private fun detectSpeechLanguageTag(text: String, fallback: String): String {
        for (ch in text) {
            if (ch in '\u0C80'..'\u0CFF') return "kn-IN"
            if (ch in '\u0900'..'\u097F') return "hi-IN"
            if (ch in '\u0B80'..'\u0BFF') return "ta-IN"
            if (ch in '\u0C00'..'\u0C7F') return "te-IN"
            if (ch in '\u0D00'..'\u0D7F') return "ml-IN"
        }
        return fallback.ifBlank { "en-US" }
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
                    is StreamChunk.Action -> {
                        val badge = when (chunk.intent) {
                            "CREATE_REMINDER" -> "Reminder scheduled"
                            "CREATE_NOTE" -> "Note saved"
                            "CREATE_TASK" -> "Task added"
                            "COMPLETE_TASK" -> "Task completed"
                            "SAVE_MEMORY" -> "Saved to memory"
                            else -> chunk.intent.lowercase().replace('_', ' ')
                        }
                        addAgentStep(badge)
                        onActionResult?.invoke(chunk.intent, chunk.actionJson)
                    }
                    is StreamChunk.Token -> {
                        voiceEngine.updateState(VoiceState.AI_STREAMING)
                        fullText.append(chunk.text)
                        currentSentence.append(chunk.text)

                        updateLastAssistantMessage(fullText.toString(), isStreaming = true)

                        if (chunk.text.contains(Regex("[.!?।\n]")) && currentSentence.length > 5) {
                            val sentence = currentSentence.toString().trim()
                            val ttsLang = detectSpeechLanguageTag(sentence, preferredLanguage.value)
                            voiceEngine.speak(sentence, ttsLang)
                            currentSentence.clear()
                        }
                    }
                    is StreamChunk.Done -> {
                        val final = fullText.toString()
                        updateLastAssistantMessage(final, isStreaming = false)
                        persistMessage("assistant", final)

                        if (currentSentence.isNotBlank()) {
                            val rem = currentSentence.toString().trim()
                            val ttsLang = detectSpeechLanguageTag(rem, preferredLanguage.value)
                            voiceEngine.speak(rem, ttsLang)
                        }
                        if (voiceEngine.state.value == VoiceState.AI_STREAMING ||
                            voiceEngine.state.value == VoiceState.SENDING
                        ) {
                            voiceEngine.updateState(VoiceState.IDLE)
                        }
                    }
                    is StreamChunk.Error -> {
                        updateLastAssistantMessage(
                            content = if (fullText.isNotEmpty()) fullText.toString() else chunk.message,
                            isStreaming = false,
                            isError = true
                        )
                        voiceEngine.updateState(VoiceState.IDLE)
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

enum class IdentityMode {
    PUBLIC,
    LIMITED,
    OWNER,
    STEP_UP_REQUIRED,
    DENIED,
    ERROR
}

expect fun generateSessionId(): String
expect fun generateMessageId(): String
