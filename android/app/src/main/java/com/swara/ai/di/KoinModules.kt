package com.swara.ai.di

import com.swara.ai.BuildConfig
import com.swara.ai.data.local.*
import com.swara.ai.data.remote.*
import com.swara.ai.domain.agent.*
import com.swara.ai.domain.audit.*
import com.swara.ai.domain.auth.AndroidStepUpAuthManager
import com.swara.ai.domain.auth.StepUpAuthManager
import com.swara.ai.domain.productivity.AndroidReminderScheduler
import com.swara.ai.domain.productivity.ReminderAlarmCoordinator
import com.swara.ai.domain.repository.*
import com.swara.ai.domain.security.*
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SwaraNotificationManager
import com.swara.ai.domain.system.SystemIntentsRepository
import com.swara.ai.domain.tools.*
import com.swara.ai.domain.voice.*
import com.swara.ai.presentation.chat.ChatViewModel
import com.swara.ai.presentation.device.DeviceViewModel
import com.swara.ai.presentation.history.HistoryViewModel
import com.swara.ai.presentation.login.AuthViewModel
import com.swara.ai.presentation.memory.MemoryViewModel
import com.swara.ai.presentation.productivity.NotesViewModel
import com.swara.ai.presentation.productivity.RemindersViewModel
import com.swara.ai.presentation.productivity.TasksViewModel
import com.swara.ai.presentation.profile.ProfileViewModel
import com.swara.ai.presentation.settings.SettingsViewModel
import com.swara.ai.presentation.settings.WakeWordViewModel
import com.swara.ai.presentation.splash.SplashViewModel
import com.swara.ai.presentation.voiceidentity.VoiceIdentityViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * KoinModules.kt
 *
 * Clean Dependency Injection graph for SWARA AI Android.
 * Local-first repositories are bound as default interfaces while remote REST repositories
 * are qualified with named("remote") so SyncRepositoryImpl has no circular dependencies.
 */
val appModule = module {

    // ── Backend Base URL ──────────────────────────────────────────────────────
    single<String>(named("backend_base_url")) {
        BuildConfig.BACKEND_BASE_URL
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
            voiceIdentityRepository = get(),
            productivityRepository = get(),
            authRepository = get()
        )
    }
    viewModel { AuthViewModel(authRepository = get(), settingsRepository = get()) }
    viewModel { SplashViewModel(authRepository = get()) }
    viewModel { HistoryViewModel(conversationRepository = get()) }
    viewModel { MemoryViewModel(memoryRepository = get()) }
    viewModel { VoiceIdentityViewModel(voiceIdentityRepository = get()) }
    viewModel { DeviceViewModel(deviceRepository = get()) }
    viewModel {
        SettingsViewModel(
            settingsRepository = get(),
            authRepository = get(),
            voiceEngine = get(),
            memoryRepository = get()
        )
    }
    viewModel { WakeWordViewModel(context = androidContext(), settingsRepository = get()) }
    viewModel {
        ProfileViewModel(
            authRepository = get(),
            memoryRepository = get(),
            userStore = get()
        )
    }
    viewModel { NotesViewModel(productivityRepository = get(), settingsRepository = get()) }
    viewModel { TasksViewModel(productivityRepository = get(), settingsRepository = get()) }
    viewModel { RemindersViewModel(productivityRepository = get(), settingsRepository = get()) }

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

    // ── Voice Identity Session & Security ─────────────────────────────────────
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

    // ── Settings & System Services ────────────────────────────────────────────
    single<SettingsRepository> {
        SettingsRepositoryImpl(
            context = androidContext(),
            defaultBackendBaseUrl = BuildConfig.BACKEND_BASE_URL
        )
    }
    single { BillingRepository(androidContext()) }
    single { SystemIntentsRepository(androidContext()) }
    single { SwaraNotificationManager(androidContext()) }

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
    single { get<SwaraDatabase>().noteDao() }
    single { get<SwaraDatabase>().todoDao() }
    single { get<SwaraDatabase>().reminderDao() }
    single { get<SwaraDatabase>().aiUsageDao() }

    // ── Secure Storage ────────────────────────────────────────────────────────
    single { TokenStore(androidContext()) }
    single { UserStore(androidContext()) }

    // ── Network (OkHttp) ──────────────────────────────────────────────────────
    single { SwaraCertificatePinner().buildClient() }

    // ── Auth ──────────────────────────────────────────────────────────────────
    single<AuthRepository> {
        AuthRepositoryImpl(
            httpClient = get(),
            tokenStore = get(),
            baseUrl = get(named("backend_base_url")),
            userStore = get(),
            settingsRepository = get()
        )
    }

    // ── Streaming Chat (WebSocket + HTTP Fallback) ────────────────────────────
    single { SwaraWebSocketClient(okHttpClient = get()) }
    single<StreamingChatRepository> {
        StreamingChatRepositoryImpl(
            wsClient = get(),
            settingsRepository = get(),
            authRepository = get(),
            httpClient = get()
        )
    }

    // ── Conversation REST ─────────────────────────────────────────────────────
    single<ConversationRepository> {
        ConversationRepositoryImpl(
            httpClient = get(),
            authRepository = get(),
            baseUrl = get(named("backend_base_url")),
            settingsRepository = get()
        )
    }

    // ── Productivity & Reminders ──────────────────────────────────────────────
    single<ReminderAlarmCoordinator> {
        AndroidReminderScheduler(
            context = androidContext(),
            reminderDao = get()
        )
    }
    single<ProductivityRepository> {
        ProductivityRepositoryImpl(
            noteDao = get(),
            todoDao = get(),
            reminderDao = get(),
            httpClient = get(),
            authRepository = get(),
            settingsRepository = get(),
            alarmCoordinator = get()
        )
    }

    // ── AI Clients (direct fallback stubs — keys reside on backend) ───────────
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

    // ── Remote Repositories (for SyncEngine) ──────────────────────────────────
    single<MemoryRepository>(named("remote")) {
        MemoryRepositoryImpl(
            client = get(),
            baseUrl = get(named("backend_base_url")),
            tokenStore = get(),
            settingsRepository = get(),
            authRepository = get()
        )
    }
    single<DeviceRepository>(named("remote")) {
        DeviceRepositoryImpl(
            client = get(),
            baseUrl = get(named("backend_base_url")),
            tokenStore = get(),
            settingsRepository = get(),
            authRepository = get()
        )
    }

    // ── Sync Engine ───────────────────────────────────────────────────────────
    single<SyncRepository> {
        SyncRepositoryImpl(
            context = androidContext(),
            memoryDao = get(),
            deviceDao = get(),
            syncQueueDao = get(),
            syncMetadataDao = get(),
            memoryRepository = get(named("remote")),
            deviceRepository = get(named("remote")),
            authRepository = get(),
            baseUrl = get(named("backend_base_url")),
            userStore = get(),
            tokenStore = get(),
            httpClient = get()
        )
    }

    // ── Local-First Memory & Device Repositories (UI source of truth) ─────────
    single<MemoryRepository> {
        LocalMemoryRepository(
            memoryDao = get(),
            syncQueueDao = get(),
            syncRepository = get(),
            userStore = get()
        )
    }
    single<ChatMemoryRepository> { LocalChatMemoryRepositoryImpl(get()) }

    single<DeviceRepository> {
        LocalDeviceRepository(
            deviceDao = get(),
            syncQueueDao = get(),
            syncRepository = get(),
            userStore = get()
        )
    }

    // ── Wake Word, Anti-Spoofing & Step-Up Auth ───────────────────────────────
    single { WakeWordDetector(androidContext()) }
    single<VoiceAntiSpoofingEngine> { TfliteAntiSpoofingEngine(androidContext()) }
    single<StepUpAuthManager> { AndroidStepUpAuthManager(androidContext()) }
}
