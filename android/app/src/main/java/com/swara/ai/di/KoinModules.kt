package com.swara.ai.di

import android.content.Context
import com.swara.ai.domain.agent.*
import com.swara.ai.domain.tools.*
import com.swara.ai.domain.security.*
import com.swara.ai.domain.audit.*
import com.swara.ai.domain.repository.*
import com.swara.ai.domain.voice.AndroidVoiceEngine
import com.swara.ai.domain.voice.VoiceEngine
import com.swara.ai.data.local.*
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SystemIntentsRepository
import com.swara.ai.presentation.chat.ChatViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

/**
 * KoinModules.kt
 */
val appModule = module {
    // ── ViewModels ──
    viewModel {
        ChatViewModel(
            settingsRepository = get(),
            personaEngine = get(),
            agentOrchestrator = get(),
            memoryRepository = get(),
            voiceEngine = get()
        )
    }

    // ── Voice Engine (Android implementation) ──
    single<VoiceEngine> { AndroidVoiceEngine(androidContext(), get()) }

    // ── Security & Core ──
    single { InputSanitizer() }
    single<PromptInjectionDetector> { PromptInjectionDetectorImpl() }
    single<AuditLogger> { AuditLoggerImpl(get()) }
    single { ToolRiskEngine(get()) }

    // ── Tools ──
    single { AppLauncherTool(get()) }
    single { ClipboardTool(get()) }
    single { GmailTool(get()) }
    single { KnowledgeVaultTool(get()) }
    single { ShareTool(get()) }
    single { SpotifyTool(get()) }
    single { ToolRegistry(get(), get(), get(), get(), get(), get()) }
    single<ToolDispatcher> { ToolDispatcherImpl(get(), get(), get()) }

    // ── Agents ──
    single { PlannerAgent(get(), get(), get(), get()) }
    single { ToolAgent(get(), get(), get(), get()) }
    single { AgentOrchestrator(get(), get(), get(), get(), get()) }
    single { PersonaEngine() }

    // ── Repositories ──
    single<SettingsRepository> { SettingsRepositoryImpl(get()) }
    single { BillingRepository(androidContext()) }
    single { SystemIntentsRepository(androidContext()) }
}
