package com.swara.ai.presentation.chat

import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.agent.PersonaEngine
import com.swara.ai.domain.repository.ChatMemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.StreamChunk
import com.swara.ai.domain.repository.StreamingChatRepository
import com.swara.ai.domain.voice.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class ChatPresenterTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val langFlow = MutableStateFlow("en-US")
    private val sttErrorFlow = MutableStateFlow<String?>(null)
    private val sttFinalFlow = MutableStateFlow("")
    private val sttPartialFlow = MutableStateFlow("")
    private val sttListeningFlow = MutableStateFlow(false)
    private val voiceStateFlow = MutableStateFlow(VoiceState.IDLE)

    private val voiceStatusFlow = MutableStateFlow<VoiceIdentityStatus>(VoiceIdentityStatus.NotEnrolled())
    private val ownerIdentityFlow = MutableStateFlow<OwnerIdentityState>(OwnerIdentityState.Unenrolled())

    private var lastSpokenLanguage: String? = null
    private var lastSpokenText: String? = null
    private var capturedActionIntent: String? = null
    private var capturedActionJson: String? = null

    private lateinit var presenterScope: CoroutineScope
    private lateinit var presenter: ChatPresenter

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        presenterScope = CoroutineScope(testDispatcher + SupervisorJob())

        val settingsRepo = object : SettingsRepository {
            override fun getPreferredLanguage(): Flow<String> = langFlow
            override suspend fun setPreferredLanguage(language: String) { langFlow.value = language }
            override fun getAutoDetectLanguage(): Flow<Boolean> = flowOf(true)
            override suspend fun setAutoDetectLanguage(enabled: Boolean) {}
            override fun getSpeechRate(): Flow<Float> = flowOf(1.0f)
            override suspend fun setSpeechRate(rate: Float) {}
            override fun getVoicePitch(): Flow<Float> = flowOf(1.0f)
            override suspend fun setVoicePitch(pitch: Float) {}
            override fun getWakeWordEnabled(): Flow<Boolean> = flowOf(false)
            override suspend fun setWakeWordEnabled(enabled: Boolean) {}
            override fun getWakeWordSensitivity(): Flow<Float> = flowOf(0.75f)
            override suspend fun setWakeWordSensitivity(sensitivity: Float) {}
            override fun getWebSocketUrl(): Flow<String> = flowOf("ws://10.0.2.2:8000/api/v1/chat/ws/stream")
            override suspend fun setWebSocketUrl(url: String) {}
            override fun getActivePersonaId(): Flow<String> = flowOf("default")
            override suspend fun setActivePersonaId(id: String) {}
        }

        val fakeVoiceEngine = object : VoiceEngine {
            override val state: StateFlow<VoiceState> = voiceStateFlow
            override val sttEngine = object : SpeechToTextEngine {
                override val partialText: StateFlow<String> = sttPartialFlow
                override val finalText: StateFlow<String> = sttFinalFlow
                override val isListening: StateFlow<Boolean> = sttListeningFlow
                override val error: StateFlow<String?> = sttErrorFlow
                override fun startListening(languageCode: String) {}
                override fun stopListening() {}
                override fun destroy() {}
            }
            override val ttsEngine = object : TextToSpeechEngine {
                override val isSpeaking = MutableStateFlow(false)
                override val error = MutableStateFlow<String?>(null)
                override fun speak(text: String, languageCode: String) {
                    lastSpokenText = text
                    lastSpokenLanguage = languageCode
                }
                override fun stop() {}
                override fun destroy() {}
            }
            override val audioFocusManager = object : AudioFocusManager {
                override fun requestFocus(): Boolean = true
                override fun abandonFocus() {}
            }
            override fun startListening() { voiceStateFlow.value = VoiceState.LISTENING }
            override fun stopListening() { voiceStateFlow.value = VoiceState.IDLE }
            override fun speak(text: String) {
                lastSpokenText = text
                lastSpokenLanguage = "en-US"
            }
            override fun speak(text: String, languageCode: String) {
                lastSpokenText = text
                lastSpokenLanguage = languageCode
            }
            override fun stopSpeaking() {}
            override fun updateState(newState: VoiceState) { voiceStateFlow.value = newState }
            override fun destroy() {}
        }

        val fakeStreamingRepo = object : StreamingChatRepository {
            override val isConnected: Flow<Boolean> = flowOf(true)
            override fun connect() {}
            override fun disconnect() {}
            override fun streamMessage(
                text: String,
                preferredLanguage: String,
                autoDetect: Boolean,
                includePersonalContext: Boolean
            ): Flow<StreamChunk> {
                return if (text.contains("ನೆನಪಿಸು")) {
                    flowOf(
                        StreamChunk.Action("CREATE_REMINDER", """{"type":"reminder_created","title":"Reminder"}"""),
                        StreamChunk.Token("ಸರಿ, ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನೆನಪಿಸುತ್ತೇನೆ."),
                        StreamChunk.Done
                    )
                } else {
                    flowOf(StreamChunk.Token("Hello!"), StreamChunk.Done)
                }
            }
        }

        val fakeChatMem = object : ChatMemoryRepository {
            override suspend fun saveMessage(sessionId: String, role: String, content: String, lang: String) {}
            override suspend fun clearHistory() {}
        }

        val mockVoiceId = mock(VoiceIdentityRepository::class.java)
        org.mockito.Mockito.`when`(mockVoiceId.voiceIdentityStatus).thenReturn(voiceStatusFlow)
        org.mockito.Mockito.`when`(mockVoiceId.verificationState).thenReturn(MutableStateFlow(VerificationState.Unverified("idle")))
        org.mockito.Mockito.`when`(mockVoiceId.ownerIdentityState).thenReturn(ownerIdentityFlow)
        kotlinx.coroutines.runBlocking {
            org.mockito.Mockito.doReturn(IdentityPolicyDecision.Allow("test"))
                .`when`(mockVoiceId).checkActionAccess(org.mockito.kotlin.any(), org.mockito.kotlin.any())
        }

        presenter = ChatPresenter(
            settingsRepository = settingsRepo,
            personaEngine = PersonaEngine(),
            agentOrchestrator = mock(AgentOrchestrator::class.java),
            memoryRepository = fakeChatMem,
            voiceEngine = fakeVoiceEngine,
            streamingChatRepository = fakeStreamingRepo,
            voiceIdentityRepository = mockVoiceId,
            scope = presenterScope,
            onActionResult = { intent, json ->
                capturedActionIntent = intent
                capturedActionJson = json
            }
        )
    }

    @After
    fun tearDown() {
        presenter.onCleared()
        presenterScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `selectLanguage updates preferredLanguage`() = runTest(testDispatcher) {
        presenter.selectLanguage("kn-IN")
        advanceUntilIdle()
        assertEquals("kn-IN", langFlow.value)
    }

    @Test
    fun `stt error resets state cleanly and sets voiceError`() = runTest(testDispatcher) {
        voiceStateFlow.value = VoiceState.PROCESSING
        sttErrorFlow.value = "No speech recognized"
        advanceUntilIdle()

        assertEquals("No speech recognized", presenter.voiceError.value)
        assertEquals(ConversationState.IDLE, presenter.conversationState.value)
    }

    @Test
    fun `permission denied sets helpful voiceError message`() {
        presenter.onMicrophonePermissionDenied()
        assertTrue(presenter.voiceError.value?.contains("Microphone permission") == true)
    }

    @Test
    fun `kannada reminder dispatches actionResult and speaks in kn-IN`() = runTest(testDispatcher) {
        presenter.sendQuickPrompt("ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನನಗೆ ನೆನಪಿಸು.")
        advanceUntilIdle()

        assertEquals("CREATE_REMINDER", capturedActionIntent)
        assertTrue(capturedActionJson?.contains("reminder_created") == true)
        assertEquals("kn-IN", lastSpokenLanguage)
        assertTrue(presenter.messages.value.any { it.role == "assistant" && it.content.contains("ನೆನಪಿಸುತ್ತೇನೆ") })
    }

    @Test
    fun `owner voice lock blocks unknown speaker when voice identity is enrolled`() = runTest(testDispatcher) {
        voiceStatusFlow.value = VoiceIdentityStatus.Enrolled(
            provider = "android_default",
            modelVersion = "1.0",
            enrollmentVersion = 1,
            qualityScore = 0.9f,
            sampleCount = 3,
            lastVerifiedAt = null
        )
        ownerIdentityFlow.value = OwnerIdentityState.UnknownSpeaker(
            confidence = 0.25f,
            sessionExpiresAt = System.currentTimeMillis() + 60_000
        )
        advanceUntilIdle()

        presenter.sendQuickPrompt("What is on my calendar today?")
        advanceUntilIdle()

        assertNull(capturedActionIntent)
        assertTrue(lastSpokenText?.contains("Only the verified phone owner") == true)
        assertTrue(presenter.messages.value.any { it.role == "assistant" && it.content.contains("Only the verified phone owner") })
    }

    @Test
    fun `verified phone owner passes owner voice lock cleanly`() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        voiceStatusFlow.value = VoiceIdentityStatus.Enrolled(
            provider = "android_default",
            modelVersion = "1.0",
            enrollmentVersion = 1,
            qualityScore = 0.9f,
            sampleCount = 3,
            lastVerifiedAt = now
        )
        ownerIdentityFlow.value = OwnerIdentityState.VerifiedOwner(
            confidence = 0.92f,
            verifiedAt = now,
            sessionExpiresAt = now + 600_000
        )
        advanceUntilIdle()

        presenter.sendQuickPrompt("Hello Swara")
        advanceUntilIdle()

        assertEquals("Hello!", lastSpokenText)
    }
}
