package com.swara.ai.di

import android.content.Context
import com.swara.ai.domain.agent.*
import com.swara.ai.domain.tools.*
import com.swara.ai.domain.security.*
import com.swara.ai.domain.audit.*
import com.swara.ai.domain.repository.*
import com.swara.ai.domain.voice.*
import com.swara.ai.data.local.*
import com.swara.ai.data.remote.*
import com.swara.ai.data.local.LocalChatMemoryRepositoryImpl
import com.swara.ai.data.local.LocalMemoryRepositoryImpl
import com.swara.ai.data.local.LocalDeviceRepositoryImpl
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SystemIntentsRepository
import com.swara.ai.presentation.splash.SplashViewModel
import com.swara.ai.presentation.login.AuthViewModel
import com.swara.ai.presentation.chat.ChatViewModel
import com.swara.ai.presentation.memory.MemoryViewModel
import com.swara.ai.presentation.voiceidentity.VoiceIdentityViewModel
import com.swara.ai.presentation.device.DeviceViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * KoinModules.kt
 *
 * Dependency injection for the Swara Android application.
 *
 * Architecture:
 *   ChatPresenter → StreamingChatRepository → SwaraWebSocketClient
 *                                                 ↓
 *                                   Swara Backend (FastAPI, JWT auth)
 *                                                 ↓
 *                                        GeminiProvider (server-side)
 *
 * API keys for AI providers live ONLY on the backend server.
 * The Android client authenticates via JWT and routes through the backend.
 */
val appModule = module {

    // ── Backend base URL ──────────────────────────────────────────────────────
    // Read from SettingsRepository at runtime. Default targets emulator localhost.
    // For production: update via settings screen or build config.
    single<String>(named("backend_base_url")) {
        com.swara.ai.BuildConfig.BACKEND_BASE_URL
    }

    // ── ViewModels ────────────────────────────────────────────────────────────
    viewModel {
        ChatViewModel(
            settingsRepository = get(),
            personaEngine = get(),
            agentOrchestrator = get(),
            memoryRepository = get(),
            voiceEngine = get(),
            streamingChatRepository = get(),
            voiceIdentityRepository = get()
        )
    }
    viewModel { AuthViewModel(authRepository = get()) }
    viewModel { SplashViewModel(authRepository = get()) }
    viewModel { com.swara.ai.presentation.history.HistoryViewModel(conversationRepository = get()) }
    viewModel { MemoryViewModel(memoryRepository = get()) }
    viewModel { VoiceIdentityViewModel(voiceIdentityRepository = get()) }
    viewModel { DeviceViewModel(deviceRepository = get()) }

    // ── Voice Engine ──────────────────────────────────────────────────────────
    single<AudioSessionCoordinator> { AndroidAudioSessionCoordinator() }
    single<VoiceEngine> { AndroidVoiceEngine(androidContext(), get(), get()) }

    // ── Voice Identity ────────────────────────────────────────────────────────
    single<SpeakerEmbeddingProvider> {
        TfliteSpeakerEmbeddingProvider(androidContext(), VerificationConfig.DEFAULT)
    }
    single<AudioPreprocessor> {
        AndroidAudioPreprocessor(PreprocessorConfig.DEFAULT)
    }
    single<AndroidSpeakerVerificationEngine> {
        AndroidSpeakerVerificationEngine(
            context = androidContext(),
            embeddingProvider = get(),
            config = VerificationConfig.DEFAULT,
            audioPreprocessor = get()
        )
    }
    single<AndroidVoiceEnrollmentEngine> {
        AndroidVoiceEnrollmentEngine(
            context = androidContext(),
            verificationEngine = get(),
            embeddingProvider = get(),
            audioPreprocessor = get(),
            config = VerificationConfig.DEFAULT
        )
    }
    single<VoiceIdentityRepository> {
        VoiceIdentityRepositoryImpl(
            context = androidContext(),
            httpClient = get(),
            authRepository = get(),
            baseUrl = get(named("backend_base_url")),
            verificationEngine = get(),
            enrollmentEngine = get(),
            embeddingProvider = get(),
            audioPreprocessor = get(),
            sessionManager = get(),
            deviceLockListener = get(),
            auditLogger = get(),
            tokenStore = get()
        )
    }

    // ── Voice Identity Session & Security ────────────────────────────────────────
    single<VerificationSessionManager> {
        DefaultVerificationSessionManager(
            config = SessionConfig.DEFAULT,
            scope = CoroutineScope(Dispatchers.Main + Job()),
            deviceLockListener = get()
        )
    }
    single<DeviceLockListener> {
        AndroidDeviceLockListener(androidContext())
    }
    single<VoiceIdentityAuditLogger> {
        AndroidVoiceIdentityAuditLogger(
            context = androidContext(),
            auditLogger = get()
        )
    }

    // ── Security & Core ───────────────────────────────────────────────────────
    single { InputSanitizer() }
    single<PromptInjectionDetector> { PromptInjectionDetectorImpl() }
    single<AuditLogger> { AuditLoggerImpl(get()) }
    single { ToolRiskEngine(get()) }

    // ── Tools ─────────────────────────────────────────────────────────────────
    single { AppLauncherTool(get()) }
    single { ClipboardTool(get()) }
    single { GmailTool(get()) }
    single { KnowledgeVaultTool(get()) }
    single { ShareTool(get()) }
    single { SpotifyTool(get()) }
    single { ToolRegistry(get(), get(), get(), get(), get(), get()) }
    single<DefaultRiskClassifier> { DefaultRiskClassifier() }
    single<IdentityPolicyEngine> { DefaultIdentityPolicyEngine() }
    single<ToolAuthorizationLayer> {
        DefaultToolAuthorizationLayer(
            riskClassifier = get(),
            identityPolicyEngine = get(),
            voiceIdentityRepository = get()
        )
    }
    single<ToolDispatcher> { ToolDispatcherImpl(get(), get(), get(), get()) }

    // ── Agents ────────────────────────────────────────────────────────────────
    single { PlannerAgent(get(), get(), get(), get()) }
    single { ToolAgent(get(), get(), get(), get()) }
    single { AgentOrchestrator(get(), get(), get(), get(), get()) }
    single { PersonaEngine() }

    // ── Repositories (non-network) ────────────────────────────────────────────
    single<SettingsRepository> { SettingsRepositoryImpl(get()) }
    single { BillingRepository(androidContext()) }
    single { SystemIntentsRepository(androidContext()) }

    // ── Database & DAOs ───────────────────────────────────────────────────────
    single<SwaraDatabase> {
        androidx.room.Room.databaseBuilder(
            androidContext(),
            SwaraDatabase::class.java,
            "swara.db"
        ).fallbackToDestructiveMigration().build()
    }
    single { get<SwaraDatabase>().memoryDao() }
    single { get<SwaraDatabase>().conversationDao() }
    single { get<SwaraDatabase>().deviceDao() }
    single { get<SwaraDatabase>().syncQueueDao() }
    single { get<SwaraDatabase>().syncMetadataDao() }
    single { get<SwaraDatabase>().aiUsageDao() }

    // ── Secure Storage ────────────────────────────────────────────────────────
    single { TokenStore(androidContext()) }
    single { UserStore(androidContext()) }

    // ── Network (OkHttp) ─────────────────────────────────────────────────────
    // The OkHttpClient is configured with certificate pinning and timeouts.
    // It is shared across AuthRepositoryImpl and ConversationRepositoryImpl.
    single { com.swara.ai.domain.security.SwaraCertificatePinner().buildClient() }

    // ── Auth ──────────────────────────────────────────────────────────────────
    single<AuthRepository> {
        AuthRepositoryImpl(
            httpClient = get(),
            tokenStore = get(),
            baseUrl = get(named("backend_base_url"))
        )
    }

    // ── Streaming Chat (WebSocket → Backend) ──────────────────────────────────
    single { SwaraWebSocketClient(okHttpClient = get()) }
    single<StreamingChatRepository> {
        StreamingChatRepositoryImpl(
            wsClient = get(),
            settingsRepository = get(),
            authRepository = get()
        )
    }

    // ── Conversation REST ─────────────────────────────────────────────────────
    single<ConversationRepository> {
        ConversationRepositoryImpl(
            httpClient = get(),
            authRepository = get(),
            baseUrl = get(named("backend_base_url"))
        )
    }

    // ── AI Clients (direct provider — retained for future use / fallback) ─────
    // NOTE: API keys are intentionally left blank here.
    // Primary chat routes through the Swara backend (above).
    // These clients are kept for future direct-mode or offline use.
    single { com.swara.ai.domain.ai.AiTelemetry(get()) }
    single { com.swara.ai.data.remote.ai.GeminiClient(get(), "") }
    single { com.swara.ai.data.remote.ai.OpenAiClient(get(), "") }
    single { com.swara.ai.data.remote.ai.ClaudeClient(get(), "") }
    single { com.swara.ai.data.remote.ai.OllamaClient(get(), "http://10.0.2.2:11434") }

    single<com.swara.ai.domain.ai.AiRouter> {
        com.swara.ai.data.remote.ai.AiRouterImpl(
            geminiClient = get(),
            openAiClient = get(),
            claudeClient = get(),
            ollamaClient = get(),
            telemetry = get()
        )
    }

    // ── Memory & Device (LOCAL-FIRST) ─────────────────────────────────────────
    // LocalMemoryRepositoryImpl: writes to local DB, queues sync, triggers background sync
    single<MemoryRepository> { LocalMemoryRepositoryImpl(
        memoryDao = get(),
        syncQueueDao = get(),
        syncRepository = get(),
        userStore = get()
    ) }
    single<ChatMemoryRepository> { LocalChatMemoryRepositoryImpl(get()) }

    // LocalDeviceRepositoryImpl: writes to local DB, queues sync, triggers background sync
    single<DeviceRepository> { LocalDeviceRepositoryImpl(
        deviceDao = get(),
        syncQueueDao = get(),
        syncRepository = get(),
        userStore = get()
    ) }

    // SyncRepository: background sync engine with WorkManager + exponential backoff
    single<SyncRepository> { SyncRepositoryImpl(
        context = androidContext(),
        memoryDao = get(),
        deviceDao = get(),
        syncQueueDao = get(),
        syncMetadataDao = get(),
        memoryRepository = get(), // Remote repository for push/pull
        deviceRepository = get(), // Remote repository for push/pull
        authRepository = get(),
        baseUrl = get(named("backend_base_url")),
        userStore = get(),
        tokenStore = get(),
        httpClient = get()
    ) }

    // ── Voice & Audio ─────────────────────────────────────────────────────────
    single { com.swara.ai.domain.voice.WakeWordDetector(androidContext()) }
    single<com.swara.ai.domain.voice.VoiceAntiSpoofingEngine> { com.swara.ai.domain.voice.TfliteAntiSpoofingEngine(androidContext()) }
    single<com.swara.ai.domain.auth.StepUpAuthManager> { com.swara.ai.domain.auth.AndroidStepUpAuthManager(androidContext()) }
}
