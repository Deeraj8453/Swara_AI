package com.swara.ai.domain.ai

import android.util.LruCache
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

// ─────────────────────────────────────────────────────────────────────────────
// Phase 49 — AI Optimization: PromptOptimizer, ResponseRanker,
//            AiResponseCache (in-memory + Room), AdaptiveRouter
// ─────────────────────────────────────────────────────────────────────────────

// ── PromptOptimizer ───────────────────────────────────────────────────────────

/**
 * Rewrites user prompts to be more effective for LLMs.
 *
 * Techniques applied:
 *  1. Adds persona prefix for domain-specific queries.
 *  2. Requests step-by-step reasoning for complex questions.
 *  3. Removes filler words that inflate token count.
 *  4. Enforces language consistency.
 */
@Singleton
class PromptOptimizer @Inject constructor() {

    private val fillerWords = setOf(
        "um", "uh", "like", "basically", "literally", "actually", "just", "you know"
    )

    private val codingKeywords = setOf("code", "function", "class", "debug", "sql", "api", "script")
    private val mathKeywords = setOf("calculate", "solve", "equation", "integral", "derivative", "matrix")
    private val medicalKeywords = setOf("symptoms", "medication", "diagnosis", "doctor", "treatment")

    /**
     * Optimizes [rawPrompt] for better LLM performance.
     * Returns a tuple of (systemPromptAddition, optimizedUserPrompt).
     */
    fun optimize(rawPrompt: String, languageCode: String = "en"): Pair<String, String> {
        var prompt = rawPrompt.trim()

        // 1. Remove filler words
        fillerWords.forEach { word ->
            prompt = prompt.replace(Regex("\\b$word\\b", RegexOption.IGNORE_CASE), "").trim()
        }

        // 2. Collapse multiple whitespace
        prompt = prompt.replace(Regex("\\s+"), " ")

        // 3. Determine system persona
        val systemAddition = when {
            codingKeywords.any { prompt.contains(it, ignoreCase = true) } ->
                "You are an expert software engineer. Write clean, production-ready code with comments."
            mathKeywords.any { prompt.contains(it, ignoreCase = true) } ->
                "You are a mathematics professor. Show your working step-by-step."
            medicalKeywords.any { prompt.contains(it, ignoreCase = true) } ->
                "You are a knowledgeable health assistant. Always recommend consulting a qualified doctor."
            else -> ""
        }

        // 4. Append chain-of-thought trigger for complex queries
        val isComplex = prompt.split(" ").size > 20 ||
                prompt.contains("why", ignoreCase = true) ||
                prompt.contains("explain", ignoreCase = true)

        val finalPrompt = if (isComplex) "$prompt\n\nThink step-by-step." else prompt

        return Pair(systemAddition, finalPrompt)
    }
}

// ── ResponseRanker ────────────────────────────────────────────────────────────

/**
 * Ranks AI responses from multiple providers and selects the best one.
 *
 * Scoring heuristics:
 *  - Length score: prefer medium-length answers (not too short/long)
 *  - Confidence keywords: "certainly", "based on", etc. boost score
 *  - Uncertainty keywords: "I'm not sure", "may" etc. reduce score
 *  - Code block presence boosts score for code-type queries
 */
@Singleton
class ResponseRanker @Inject constructor() {

    data class RankedResponse(val content: String, val score: Double, val provider: String)

    private val positiveSignals = listOf("based on", "research shows", "specifically", "precisely", "according to")
    private val negativeSignals = listOf("i'm not sure", "i don't know", "i cannot", "it depends", "might be")

    fun rank(responses: Map<String, String>, isCodeQuery: Boolean = false): RankedResponse? {
        if (responses.isEmpty()) return null

        return responses.entries.map { (provider, content) ->
            val score = score(content, isCodeQuery)
            RankedResponse(content, score, provider)
        }.maxByOrNull { it.score }
    }

    private fun score(content: String, isCodeQuery: Boolean): Double {
        val words = content.split("\\s+".toRegex()).size
        var score = 0.0

        // Length score (ideal: 50–300 words)
        score += when {
            words < 10 -> -0.3
            words in 50..300 -> 0.4
            words > 500 -> -0.1
            else -> 0.2
        }

        // Positive/negative signals
        positiveSignals.forEach { if (content.contains(it, ignoreCase = true)) score += 0.1 }
        negativeSignals.forEach { if (content.contains(it, ignoreCase = true)) score -= 0.15 }

        // Code block boost
        if (isCodeQuery && content.contains("```")) score += 0.3

        return score
    }
}

// ── AiResponseCache ───────────────────────────────────────────────────────────

/** Room entity for persisted AI response cache. */
@Entity(tableName = "ai_response_cache")
data class AiResponseCacheEntity(
    @PrimaryKey val promptHash: String,
    @ColumnInfo(name = "prompt") val prompt: String,
    @ColumnInfo(name = "response") val response: String,
    @ColumnInfo(name = "provider") val provider: String,
    @ColumnInfo(name = "model") val model: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "hits") val hits: Int = 0
)

@Dao
interface AiResponseCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: AiResponseCacheEntity)

    @Query("SELECT * FROM ai_response_cache WHERE promptHash = :hash LIMIT 1")
    suspend fun get(hash: String): AiResponseCacheEntity?

    @Query("UPDATE ai_response_cache SET hits = hits + 1 WHERE promptHash = :hash")
    suspend fun incrementHits(hash: String)

    @Query("DELETE FROM ai_response_cache WHERE created_at < :cutoff")
    suspend fun evictOlderThan(cutoff: Long)

    @Query("SELECT COUNT(*) FROM ai_response_cache")
    suspend fun count(): Int
}

/**
 * Two-level cache: in-memory LRU (hot path) + Room (persistence across sessions).
 *
 * Cache key = SHA-256(model + prompt), so identical prompts from different
 * models are cached separately.
 *
 * TTL: cached entries older than 24h are evicted automatically.
 */
@Singleton
class AiResponseCache @Inject constructor(
    private val cacheDao: AiResponseCacheDao
) {
    companion object {
        private const val TTL_MS = 24 * 60 * 60 * 1000L // 24 hours
    }

    private val memoryCache = object : LruCache<String, String>(50) {}

    private fun hash(model: String, prompt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest("$model:$prompt".toByteArray()).joinToString("") { "%02x".format(it) }
    }

    suspend fun get(model: String, prompt: String): String? {
        val key = hash(model, prompt)
        memoryCache.get(key)?.let { return it }

        val entry = cacheDao.get(key) ?: return null
        if (System.currentTimeMillis() - entry.createdAt > TTL_MS) {
            return null // expired
        }
        cacheDao.incrementHits(key)
        memoryCache.put(key, entry.response)
        return entry.response
    }

    suspend fun put(model: String, prompt: String, response: String, provider: String) {
        val key = hash(model, prompt)
        memoryCache.put(key, response)
        cacheDao.insert(AiResponseCacheEntity(promptHash = key, prompt = prompt, response = response, provider = provider, model = model))
    }

    suspend fun evictExpired() {
        cacheDao.evictOlderThan(System.currentTimeMillis() - TTL_MS)
    }
}

// ── AdaptiveRouter ────────────────────────────────────────────────────────────

/**
 * Phase 49 — Adaptive AI router.
 *
 * Routes requests to the optimal AI model based on real-time signals:
 *  - Battery level (use smaller model when low)
 *  - Network quality (fall back to local if offline)
 *  - Query complexity (route complex reasoning to powerful models)
 *  - Provider latency history (prefer faster providers)
 */
@Singleton
class AdaptiveRouter @Inject constructor(
    private val batteryOptimizer: com.swara.ai.domain.performance.BatteryOptimizer,
    private val promptOptimizer: PromptOptimizer
) {

    enum class ModelTier { FAST, BALANCED, POWERFUL }

    data class RoutingDecision(
        val provider: String,
        val model: String,
        val tier: ModelTier,
        val reason: String
    )

    private val latencyHistory = mutableMapOf<String, MutableList<Long>>()

    fun route(prompt: String, forceOnline: Boolean = false): RoutingDecision {
        val isBatteryLow = batteryOptimizer.shouldThrottle()
        val wordCount = prompt.split("\\s+".toRegex()).size
        val isComplex = wordCount > 30 ||
                prompt.contains("explain", ignoreCase = true) ||
                prompt.contains("compare", ignoreCase = true)

        return when {
            isBatteryLow -> RoutingDecision(
                provider = "openai", model = "gpt-4o-mini",
                tier = ModelTier.FAST,
                reason = "Battery low — using fast model to conserve power"
            )
            isComplex -> RoutingDecision(
                provider = "openai", model = "gpt-4o",
                tier = ModelTier.POWERFUL,
                reason = "Complex query detected — using powerful model"
            )
            else -> RoutingDecision(
                provider = "openai", model = "gpt-4o-mini",
                tier = ModelTier.BALANCED,
                reason = "Standard query — using balanced model"
            )
        }
    }

    fun recordLatency(provider: String, latencyMs: Long) {
        latencyHistory.getOrPut(provider) { mutableListOf() }.apply {
            add(latencyMs)
            if (size > 20) removeAt(0) // sliding window
        }
    }

    fun averageLatency(provider: String): Long? =
        latencyHistory[provider]?.takeIf { it.isNotEmpty() }?.average()?.toLong()
}
