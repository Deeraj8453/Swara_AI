package com.swara.ai.domain.memory

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 53 — Memory Privacy Firewall.
 *
 * Enforces a strict separation between what Swara knows and what it is allowed
 * to automatically include in an LLM context window.
 *
 * Architecture:
 *   Memory Store
 *       ↓
 *   MemoryPrivacyFilter     ← This class
 *       ↓
 *   Relevance Scorer        ← Topic matching
 *       ↓
 *   LLM Context Builder     ← Formatted prompt injection
 *
 * Rules:
 *   1. [MemorySensitivity.RESTRICTED] memories → NEVER included automatically.
 *      User can request them explicitly ("What do you know about my health?")
 *
 *   2. [MemorySensitivity.SENSITIVE] memories → Only included if:
 *      a. The user has enabled "Include personal context" in settings, AND
 *      b. The memory is topically relevant to the current query
 *
 *   3. [MemorySensitivity.NORMAL] memories → Included if relevant to query.
 *
 *   4. Regardless of sensitivity, each LLM context gets at most [MAX_MEMORIES_PER_CONTEXT]
 *      memory entries to prevent token bloat.
 *
 *   5. [MemoryType.WORKING] memories are always included (they are the session context).
 */
@Singleton
class MemoryPrivacyFilter @Inject constructor() {

    companion object {
        private const val TAG = "MemoryPrivacyFilter"
        const val MAX_MEMORIES_PER_CONTEXT = 10
    }

    /**
     * A simplified memory representation for filtering.
     * Maps to the existing [MemoryEntity] + new metadata fields.
     */
    data class FilterableMemory(
        val id: String,
        val content: String,
        val type: MemoryType,
        val sensitivity: MemorySensitivity,
        val source: MemorySource,
        val importance: Int,        // 1–10
        val confidence: Float,      // 0.0–1.0
        val keywords: List<String> = emptyList()
    )

    data class FilterResult(
        val allowed: List<FilterableMemory>,
        val blocked: Int,               // Count of memories blocked by policy
        val truncated: Boolean          // True if MAX_MEMORIES_PER_CONTEXT was hit
    )

    /**
     * Filters [memories] for inclusion in an LLM context for [currentQuery].
     *
     * @param memories     All candidate memories from the store.
     * @param currentQuery The user's current query (used for relevance scoring).
     * @param sensitiveContextEnabled Whether the user has opted into sensitive memory sharing.
     */
    fun filter(
        memories: List<FilterableMemory>,
        currentQuery: String,
        sensitiveContextEnabled: Boolean = false
    ): FilterResult {
        val queryTokens = currentQuery.lowercase().split("\\s+".toRegex()).toSet()
        var blockedCount = 0

        val eligible = memories.filter { memory ->
            when (memory.sensitivity) {
                MemorySensitivity.RESTRICTED -> {
                    // Hard block — log for transparency
                    blockedCount++
                    Log.d(TAG, "RESTRICTED memory blocked: ${memory.id}")
                    false
                }
                MemorySensitivity.SENSITIVE -> {
                    if (!sensitiveContextEnabled) {
                        blockedCount++
                        false
                    } else true
                }
                MemorySensitivity.NORMAL -> true
            }
        }

        // Working memory always has highest priority — include all of it first
        val working = eligible.filter { it.type == MemoryType.WORKING }
        val nonWorking = eligible.filter { it.type != MemoryType.WORKING }

        // Score non-working memories by relevance + importance + confidence
        val scored = nonWorking.map { memory ->
            val relevance = scoreRelevance(memory, queryTokens)
            Pair(memory, relevance)
        }.filter { (_, relevance) ->
            relevance > 0.0  // Only include topically relevant memories
        }.sortedByDescending { (memory, relevance) ->
            // Combined score: 60% relevance, 30% importance, 10% confidence
            relevance * 0.6 + (memory.importance / 10.0) * 0.3 + memory.confidence * 0.1
        }

        val remaining = (MAX_MEMORIES_PER_CONTEXT - working.size).coerceAtLeast(0)
        val selected = scored.take(remaining).map { it.first }
        val truncated = scored.size > remaining

        val allowed = working + selected

        Log.d(TAG, "Memory filter: ${memories.size} total → ${allowed.size} allowed, $blockedCount blocked")

        return FilterResult(
            allowed = allowed,
            blocked = blockedCount,
            truncated = truncated
        )
    }

    /**
     * Formats filtered memories into an LLM-ready context string.
     */
    fun formatForContext(filterResult: FilterResult): String {
        if (filterResult.allowed.isEmpty()) return ""
        val sb = StringBuilder("Relevant context from memory:\n")
        filterResult.allowed.forEach { memory ->
            val sourceLabel = when (memory.source) {
                MemorySource.USER_STATED -> "stated by user"
                MemorySource.AI_INFERRED -> "inferred (confidence: ${"%.0f".format(memory.confidence * 100)}%)"
                MemorySource.SYSTEM_IMPORTED -> "from system"
            }
            sb.appendLine("• [${memory.type.displayName}] ${memory.content} ($sourceLabel)")
        }
        if (filterResult.truncated) {
            sb.appendLine("(${filterResult.blocked} sensitive memories not shown)")
        }
        return sb.toString().trim()
    }

    private fun scoreRelevance(memory: FilterableMemory, queryTokens: Set<String>): Double {
        val memoryTokens = (memory.content.lowercase().split("\\s+".toRegex()) + memory.keywords)
            .map { it.trim('.', ',', '?', '!') }
            .toSet()

        val overlap = queryTokens.intersect(memoryTokens).size
        return if (memoryTokens.isEmpty()) 0.0
        else overlap.toDouble() / memoryTokens.size.toDouble()
    }
}
