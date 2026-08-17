package com.swara.ai.di

import android.content.Context
import com.swara.ai.data.remote.ai.*
import com.swara.ai.domain.ai.AiRouter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

/**
 * Phase 30 — Hilt DI module for the AI Brain layer.
 *
 * API keys are read from BuildConfig fields, which are set via:
 *   - `android/local.properties` (development):
 *       GEMINI_API_KEY=AIza...
 *       OPENAI_API_KEY=sk-...
 *       ANTHROPIC_API_KEY=sk-ant-...
 *       OLLAMA_BASE_URL=http://192.168.1.x:11434
 *   - CI environment variables (production).
 *
 * Keys are injected via @Named qualifiers to allow independent mocking in tests.
 */
@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    // ── API keys (sourced from BuildConfig → local.properties or CI env) ──────

    @Provides @Named("gemini_api_key")
    fun provideGeminiApiKey(@ApplicationContext ctx: Context): String =
        getBuildConfigString(ctx, "GEMINI_API_KEY")

    @Provides @Named("openai_api_key")
    fun provideOpenAiApiKey(@ApplicationContext ctx: Context): String =
        getBuildConfigString(ctx, "OPENAI_API_KEY")

    @Provides @Named("anthropic_api_key")
    fun provideAnthropicApiKey(@ApplicationContext ctx: Context): String =
        getBuildConfigString(ctx, "ANTHROPIC_API_KEY")

    @Provides @Named("ollama_base_url")
    fun provideOllamaBaseUrl(@ApplicationContext ctx: Context): String =
        getBuildConfigString(ctx, "OLLAMA_BASE_URL").ifBlank { "http://localhost:11434" }

    // ── HTTP clients ──────────────────────────────────────────────────────────

    @Provides
    @Singleton
    @Named("ai_http_client")
    fun provideAiHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)    // LLM streaming can take a while
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC // use BODY only for debugging
        })
        .build()

    // ── AI Clients ────────────────────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideGeminiClient(
        @Named("ai_http_client") client: OkHttpClient,
        @Named("gemini_api_key") key: String
    ): GeminiClient = GeminiClient(client, key)

    @Provides
    @Singleton
    fun provideOpenAiClient(
        @Named("ai_http_client") client: OkHttpClient,
        @Named("openai_api_key") key: String
    ): OpenAiClient = OpenAiClient(client, key)

    @Provides
    @Singleton
    fun provideClaudeClient(
        @Named("ai_http_client") client: OkHttpClient,
        @Named("anthropic_api_key") key: String
    ): ClaudeClient = ClaudeClient(client, key)

    @Provides
    @Singleton
    fun provideOllamaClient(
        @Named("ai_http_client") client: OkHttpClient,
        @Named("ollama_base_url") url: String
    ): OllamaClient = OllamaClient(client, url)

    // ── AI Router ─────────────────────────────────────────────────────────────

    @Provides
    @Singleton
    fun provideAiRouter(impl: AiRouterImpl): AiRouter = impl

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Read a string from BuildConfig via reflection.
     * Falls back to empty string if field is not defined (allows partial key setup).
     */
    private fun getBuildConfigString(ctx: Context, field: String): String = try {
        val clazz = Class.forName("${ctx.packageName}.BuildConfig")
        (clazz.getField(field).get(null) as? String) ?: ""
    } catch (_: Exception) { "" }
}
