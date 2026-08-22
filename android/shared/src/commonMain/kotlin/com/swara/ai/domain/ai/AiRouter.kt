package com.swara.ai.domain.ai

import kotlinx.coroutines.flow.Flow

/**
 * Phase 30 — AiRouter interface.
 *
 * The single entry point for all AI inference in Swara. Implementations:
 *   • Select the best [AiProvider] based on [AiRequest.taskType], cost, and latency.
 *   • Attempt fallback providers on [AiResponse.ProviderError].
 *   • Record telemetry via [AiTelemetry].
 *
 * Usage:
 * ```kotlin
 * aiRouter.chat(request).collect { response ->
 *     when (response) {
 *         is AiResponse.Token    -> appendToUi(response.text)
 *         is AiResponse.Complete -> saveToHistory(response)
 *         is AiResponse.FunctionCall -> toolDispatcher.execute(response)
 *         is AiResponse.FatalError   -> showError(response.message)
 *         else -> {}
 *     }
 * }
 * ```
 */
interface AiRouter {

    /**
     * Send a chat request. Returns a cold Flow that:
     *   1. Emits [AiResponse.Token] for each streamed token.
     *   2. Emits [AiResponse.Complete] once the full response is assembled.
     *   3. Emits [AiResponse.FunctionCall] if the model invokes a tool.
     *   4. Emits [AiResponse.ProviderError] + retries on transient failures.
     *   5. Emits [AiResponse.FatalError] and completes if all providers fail.
     */
    fun chat(request: AiRequest): Flow<AiResponse>

    /**
     * Generate a text embedding vector for [text].
     * Uses [AiProvider.supportsEmbeddings] to select provider.
     */
    suspend fun embed(text: String): Result<FloatArray>

    /**
     * Returns the currently preferred provider for [taskType] based on
     * the router's cost + latency scores. Useful for UI display.
     */
    fun preferredProvider(taskType: TaskType): AiProvider

    /**
     * Override the default provider for [taskType] until the next app restart.
     * Used by admin panel / settings screen.
     */
    fun overrideProvider(taskType: TaskType, provider: AiProvider)

    /** Reset all overrides, return to automatic routing. */
    fun clearOverrides()
}
