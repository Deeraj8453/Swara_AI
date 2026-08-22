package com.swara.ai.domain.ai

/**
 * Phase 30 — AI Provider enumeration.
 *
 * Each provider has a unique [id] used for logging, cost tracking, and routing decisions.
 * [supportsStreaming] reflects whether the provider emits token-by-token SSE/WS responses.
 * [supportsVision] indicates image input capability (multimodal).
 */
enum class AiProvider(
    val id: String,
    val supportsStreaming: Boolean = true,
    val supportsVision: Boolean = false,
    val supportsEmbeddings: Boolean = false,
    val supportsFunctionCalling: Boolean = true,
    /** Approximate cost per 1k output tokens in USD */
    val costPer1kOutputTokens: Float = 0f
) {
    GEMINI_FLASH(
        id = "gemini-2.0-flash",
        supportsVision = true,
        supportsEmbeddings = false,
        costPer1kOutputTokens = 0.0006f
    ),
    GEMINI_EMBEDDING(
        id = "text-embedding-004",
        supportsVision = false,
        supportsStreaming = false,
        supportsEmbeddings = true,
        supportsFunctionCalling = false,
        costPer1kOutputTokens = 0.0f
    ),
    GEMINI_PRO(
        id = "gemini-2.0-pro",
        supportsVision = true,
        costPer1kOutputTokens = 0.003f
    ),
    OPENAI_GPT4O(
        id = "gpt-4o",
        supportsVision = true,
        costPer1kOutputTokens = 0.015f
    ),
    OPENAI_GPT4O_MINI(
        id = "gpt-4o-mini",
        supportsVision = true,
        costPer1kOutputTokens = 0.0006f
    ),
    OPENAI_O1(
        id = "o1",
        supportsVision = false,
        supportsStreaming = false,
        costPer1kOutputTokens = 0.06f
    ),
    CLAUDE_SONNET(
        id = "claude-3-5-sonnet-20241022",
        supportsVision = true,
        costPer1kOutputTokens = 0.015f
    ),
    CLAUDE_HAIKU(
        id = "claude-3-5-haiku-20241022",
        supportsVision = true,
        costPer1kOutputTokens = 0.001f
    ),
    OLLAMA_LOCAL(
        id = "ollama-local",
        supportsVision = false,
        supportsFunctionCalling = false,
        costPer1kOutputTokens = 0f
    ),
    SWARA_BACKEND(
        id = "swara-backend",
        supportsVision = true,
        costPer1kOutputTokens = 0f
    );

    companion object {
        fun fromId(id: String): AiProvider? = entries.firstOrNull { it.id == id }

        /** Default fallback chain — ordered by cost ascending, quality acceptable */
        val DEFAULT_FALLBACK_CHAIN = listOf(
            GEMINI_FLASH, OPENAI_GPT4O_MINI, CLAUDE_HAIKU, SWARA_BACKEND
        )

        /** Vision-capable providers */
        val VISION_PROVIDERS = entries.filter { it.supportsVision }

        /** Free/local providers (no API cost) */
        val FREE_PROVIDERS = entries.filter { it.costPer1kOutputTokens == 0f }
    }
}
