package com.swara.ai.di

import com.swara.ai.domain.agent.*
import com.swara.ai.domain.tools.*
import com.swara.ai.domain.security.*
import com.swara.ai.domain.audit.*
import com.swara.ai.domain.repository.*
import com.swara.ai.data.local.*
import com.swara.ai.presentation.chat.ChatViewModel
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

/**
 * Phase 2 — KMP Migration: Koin DI Modules
 * Replaces Hilt.
 */

val appModule = module {
    // ── ViewModels ──
    viewModel { ChatViewModel(get(), get(), get(), get()) }
    // Other viewmodels...
    
    // ── Security & Core ──
    single { InputSanitizer() }
    single { PromptInjectionDetector() }
    single { AuditLogger(get()) }
    single { ToolRiskEngine(get()) }
    
    // ── Tools ──
    single { AppLauncherTool(get()) }
    single { ClipboardTool(get()) }
    single { GmailTool(get()) }
    single { KnowledgeVaultTool(get()) }
    single { ShareTool(get()) }
    single { SpotifyTool(get()) }
    single { ToolRegistry(get(), get(), get(), get(), get(), get()) }
    single { ToolDispatcher(get(), get(), get()) }
    
    // ── Agents ──
    single { PlannerAgent(get(), get(), get(), get()) }
    single { ToolAgent(get(), get(), get()) }
    single { AgentOrchestrator(get(), get(), get(), get(), get()) }
    single { PersonaEngine() }
    
    // ── Repositories ──
    single<SettingsRepository> { SettingsRepositoryImpl(get()) }
}
