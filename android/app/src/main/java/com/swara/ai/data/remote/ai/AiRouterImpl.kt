package com.swara.ai.data.remote.ai

import android.util.Log
import com.swara.ai.domain.ai.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 30 — AI Router Implementation.
 *
 * Routing algorithm:
 *   1. Check capability requirements (vision, function calling).
 *   2. Check runtime overrides (admin panel / settings).
 *   3. Score remaining providers by: latency (EMA) + cost + task affinity.
 *   4. Try providers in score order; fall back on [AiResponse.ProviderError].
 *   5. Emit [AiResponse.FatalError] only if all providers fail.
 *
 * Latency tracking: exponential moving average (α=0.3) per provider.
 * Updated on every [AiResponse.Complete] emission.
 */
@Singleton
class AiRouterImpl @Inject constructor(
    private val geminiClient: GeminiClient,
    private val openAiClient: OpenAiClient,
    private val claudeClient: ClaudeClient,
    private val ollamaClient: OllamaClient,
    private val telemetry: AiTelemetry
) : AiRouter {

    companion object {
        private const val TAG = "AiRouter"
        private const val EMA_ALPHA = 0.3f
        private const val DEFAULT_LATENCY_MS = 800f
        private const val MAX_RETRIES = 3
    }

    /** Exponential moving average latency per provider (ms) */
    private val latencyEma = ConcurrentHashMap<AiProvider, Float>().apply {
        AiProvider.entries.forEach { put(it, DEFAULT_LATENCY_MS) }
    }

    /** Runtime overrides: taskType → provider */
    private val overrides = ConcurrentHashMap<TaskType, AiProvider>()

    // ── AiRouter implementation ───────────────────────────────────────────────

    override fun chat(request: AiRequest): Flow<AiResponse> = flow {
        val chain = buildProviderChain(request)
        Log.d(TAG, "Provider chain for ${request.taskType}: ${chain.map { it.id }}")

        var lastError: AiResponse.ProviderError? = null

        for (provider in chain) {
            var succeeded = false
            var retries = 0

            while (retries < MAX_RETRIES) {
                val startMs = System.currentTimeMillis()
                var inputTokens = 0
                var outputTokens = 0
                var errorMsg: String? = null

                val providerFlow = getClient(provider, request)
                    .catch { e ->
                        Log.w(TAG, "Provider $provider exception: ${e.message}")
                        emit(AiResponse.ProviderError(provider, e.message ?: "Unknown"))
                    }

                var hitError = false
                providerFlow.collect { response ->
                    when (response) {
                        is AiResponse.ProviderError -> {
                            lastError = response
                            errorMsg = response.message
                            hitError = true
                            if (!response.retryable) retries = MAX_RETRIES
                        }
                        is AiResponse.Complete -> {
                            inputTokens = response.inputTokens
                            outputTokens = response.outputTokens
                            updateLatency(provider, response.latencyMs)
                            succeeded = true
                        }
                        else -> emit(response)
                    }
                }

                // Record telemetry
                val latencyMs = System.currentTimeMillis() - startMs
                if (outputTokens > 0 || succeeded) {
                    telemetry.record(
                        provider = provider,
                        model = request.model ?: provider.id,
                        taskType = request.taskType,
                        inputTokens = inputTokens,
                        outputTokens = outputTokens,
                        latencyMs = latencyMs,
                        success = succeeded,
                        userId = request.userId,
                        conversationId = request.conversationId,
                        errorMessage = errorMsg
                    )
                }

                if (succeeded) return@flow
                if (!hitError) break   // flow completed without error → success
                retries++
                Log.w(TAG, "Retry $retries/$MAX_RETRIES for provider ${provider.id}")
            }

            Log.w(TAG, "Provider ${provider.id} failed — trying next in chain")
        }

        emit(AiResponse.FatalError(
            lastError?.message ?: "All AI providers failed. Check network and API keys."
        ))
    }

    override suspend fun embed(text: String): Result<FloatArray> {
        // OpenAI text-embedding-3-small is the highest quality available
        val result = openAiClient.embed(text)
        if (result.isSuccess) return result
        // Could add Gemini embedding fallback here
        return result
    }

    override fun preferredProvider(taskType: TaskType): AiProvider {
        return overrides[taskType] ?: buildProviderChain(
            AiRequest(messages = emptyList(), taskType = taskType)
        ).first()
    }

    override fun overrideProvider(taskType: TaskType, provider: AiProvider) {
        overrides[taskType] = provider
        Log.i(TAG, "Provider override: $taskType → ${provider.id}")
    }

    override fun clearOverrides() {
        overrides.clear()
        Log.i(TAG, "Provider overrides cleared")
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun buildProviderChain(request: AiRequest): List<AiProvider> {
        // 1. Check override
        val override = overrides[request.taskType]
        if (override != null) return listOf(override) + defaultChain(request).filter { it != override }

        // 2. Filter by capability
        val capable = AiProvider.entries.filter { p ->
            (!request.requiresVision || p.supportsVision) &&
            (request.tools.isEmpty() || p.supportsFunctionCalling)
        }

        // 3. Task-affinity scoring + latency + cost
        return capable.sortedWith(compareBy(
            { taskAffinityScore(it, request.taskType) },  // lower = better
            { latencyEma[it] ?: DEFAULT_LATENCY_MS },
            { it.costPer1kOutputTokens }
        ))
    }

    private fun defaultChain(request: AiRequest): List<AiProvider> =
        AiProvider.DEFAULT_FALLBACK_CHAIN.filter { p ->
            (!request.requiresVision || p.supportsVision)
        }

    private fun taskAffinityScore(provider: AiProvider, taskType: TaskType): Int = when {
        taskType == TaskType.VISION  && provider == AiProvider.GEMINI_FLASH  -> 0
        taskType == TaskType.VISION  && provider == AiProvider.OPENAI_GPT4O  -> 1
        taskType == TaskType.CODING  && provider == AiProvider.CLAUDE_SONNET -> 0
        taskType == TaskType.CODING  && provider == AiProvider.OPENAI_GPT4O  -> 1
        taskType == TaskType.MATH    && provider == AiProvider.OPENAI_O1     -> 0
        taskType == TaskType.GENERAL && provider == AiProvider.GEMINI_FLASH  -> 0
        provider == AiProvider.OLLAMA_LOCAL -> 99   // always last (may not be running)
        else -> 50
    }

    private fun getClient(provider: AiProvider, request: AiRequest): Flow<AiResponse> =
        when (provider) {
            AiProvider.GEMINI_FLASH,
            AiProvider.GEMINI_PRO          -> geminiClient.chat(request.withProvider(provider))
            AiProvider.OPENAI_GPT4O,
            AiProvider.OPENAI_GPT4O_MINI,
            AiProvider.OPENAI_O1           -> openAiClient.chat(request.withProvider(provider))
            AiProvider.CLAUDE_SONNET,
            AiProvider.CLAUDE_HAIKU        -> claudeClient.chat(request.withProvider(provider))
            AiProvider.OLLAMA_LOCAL        -> ollamaClient.chat(request.withProvider(provider))
            AiProvider.SWARA_BACKEND       -> flow {
                emit(AiResponse.ProviderError(provider, "Swara backend not available", retryable = false))
            }
        }

    private fun updateLatency(provider: AiProvider, latencyMs: Long) {
        val prev = latencyEma[provider] ?: DEFAULT_LATENCY_MS
        latencyEma[provider] = EMA_ALPHA * latencyMs + (1 - EMA_ALPHA) * prev
    }

    private fun AiRequest.withProvider(p: AiProvider): AiRequest =
        copy(provider = p, model = p.id)
}
