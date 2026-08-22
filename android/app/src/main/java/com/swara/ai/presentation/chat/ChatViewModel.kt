package com.swara.ai.presentation.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.agent.AgentEvent
import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.agent.Persona
import com.swara.ai.domain.agent.PersonaEngine
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.voice.VoiceEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

// ──────────────────────────────────────────────────────────────────────────────
// Domain models
// ──────────────────────────────────────────────────────────────────────────────

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,          // "user" | "assistant"
    val content: String,
    val isStreaming: Boolean = false,
    val agentSteps: List<String> = emptyList() // To show tool usage in UI
)

enum class ConversationState {
    IDLE,       // Waiting for input
    LISTENING,  // Microphone open, VAD running
    THINKING,   // Request sent, waiting for first token
    SPEAKING,   // TTS playing back AI response
    ERROR
}

// ──────────────────────────────────────────────────────────────────────────────
// ViewModel
// ──────────────────────────────────────────────────────────────────────────────

class ChatViewModel (
    private val settingsRepository: SettingsRepository,
    private val personaEngine: PersonaEngine,
    private val agentOrchestrator: AgentOrchestrator,
    private val memoryRepository: MemoryRepository,
    private val voiceEngine: VoiceEngine
) : ViewModel() {

    // ── Exposed state ──────────────────────────────────────────────────────────

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _conversationState = MutableStateFlow(ConversationState.IDLE)
    val conversationState: StateFlow<ConversationState> = _conversationState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    val preferredLanguage = settingsRepository.getPreferredLanguage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "en-US")

    val autoDetect = settingsRepository.getAutoDetectLanguage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val activePersonaId = settingsRepository.getActivePersonaId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "default")
        
    val availablePersonas: List<Persona> = personaEngine.personas

    // ── Private state ─────────────────────────────────────────────────────────

    private val sessionId = UUID.randomUUID().toString()
    private var currentTaskId: String? = null
    
    // Track streaming state per task
    private val taskAccumulator = mutableMapOf<String, StringBuilder>()
    private val taskSentenceBuffer = mutableMapOf<String, StringBuilder>()

    // ── Init ──────────────────────────────────────────────────────────────────

    init {
        observeVoiceEngine()
        observeAgentEvents()
    }

    // ── Public API ────────────────────────────────────────────────────────────

    fun onInputTextChanged(text: String) { _inputText.value = text }

    fun selectPersona(id: String) {
        viewModelScope.launch {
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
            ConversationState.THINKING -> Unit
        }
    }

    fun onWakeWordTriggered() {
        if (_conversationState.value == ConversationState.IDLE) startListening()
    }

    fun interrupt() {
        currentTaskId?.let {
            viewModelScope.launch { agentOrchestrator.cancel(it) }
        }
        voiceEngine.stopListening()
        voiceEngine.speak("")
        _conversationState.value = ConversationState.IDLE
    }

    override fun onCleared() {
        voiceEngine.stopListening()
        viewModelScope.launch { agentOrchestrator.cancelAll() }
        super.onCleared()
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
            viewModelScope.launch { agentOrchestrator.cancel(it) }
        }
        voiceEngine.speak("")
        startListening()
    }

    private fun observeVoiceEngine() {
        viewModelScope.launch {
            voiceEngine.partialText.collect { partial ->
                if (_conversationState.value == ConversationState.LISTENING) {
                    _partialTranscript.value = partial
                }
            }
        }
        viewModelScope.launch {
            voiceEngine.finalText.collect { text ->
                if (text.isNotBlank() && _conversationState.value == ConversationState.LISTENING) {
                    _partialTranscript.value = ""
                    dispatchMessage(text)
                }
            }
        }
        viewModelScope.launch {
            voiceEngine.isSpeaking.collect { speaking ->
                if (speaking) {
                    _conversationState.value = ConversationState.SPEAKING
                } else if (_conversationState.value == ConversationState.SPEAKING) {
                    _conversationState.value = ConversationState.IDLE
                }
            }
        }
        viewModelScope.launch {
            voiceEngine.isListening.collect { listening ->
                if (!listening && _conversationState.value == ConversationState.LISTENING) {
                    _conversationState.value = ConversationState.IDLE
                }
            }
        }
    }

    private fun observeAgentEvents() {
        viewModelScope.launch {
            agentOrchestrator.events.collect { event ->
                when (event) {
                    is AgentEvent.StepStarted -> {
                        if (event.taskId == currentTaskId) {
                            val msg = "Tool: ${event.step.toolName ?: "Thinking..."}"
                            addAgentStep(msg)
                        }
                    }
                    is AgentEvent.AiToken -> {
                        if (event.taskId == currentTaskId) {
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
                            val finalResult = event.task.finalResult ?: taskAccumulator[event.task.id]?.toString() ?: ""
                            updateLastAssistantMessage(finalResult, isStreaming = false)
                            persistMessage("assistant", finalResult)
                            
                            val buffer = taskSentenceBuffer[event.task.id]
                            if (buffer != null && buffer.isNotEmpty()) {
                                voiceEngine.speak(buffer.toString())
                            }
                            
                            taskAccumulator.remove(event.task.id)
                            taskSentenceBuffer.remove(event.task.id)
                            currentTaskId = null
                        }
                    }
                    is AgentEvent.TaskFailed -> {
                        if (event.task.id == currentTaskId) {
                            updateLastAssistantMessage("Task failed: ${event.reason}", isStreaming = false)
                            _conversationState.value = ConversationState.ERROR
                            kotlinx.coroutines.delay(1500)
                            _conversationState.value = ConversationState.IDLE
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
        val userMsg = ChatMessage(role = "user", content = text)
        _messages.value = _messages.value + userMsg
        persistMessage("user", text)

        val assistantMsg = ChatMessage(role = "assistant", content = "", isStreaming = true)
        _messages.value = _messages.value + assistantMsg
        _conversationState.value = ConversationState.THINKING

        // Submit to Agent Framework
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
            val steps = msg.agentSteps.toMutableList()
            steps.add(stepStr)
            list[idx] = msg.copy(agentSteps = steps)
            _messages.value = list
        }
    }

    private fun persistMessage(role: String, content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            memoryRepository.saveMessage(sessionId, role, content, preferredLanguage.value)
        }
    }
}

