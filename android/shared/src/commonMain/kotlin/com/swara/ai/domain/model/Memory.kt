package com.swara.ai.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Memory(
    val id: String,
    val type: String,
    val content: String,
    val summary: String? = null,
    val importanceScore: Int,
    val confidence: Float = 1.0f,
    val source: String = "USER_STATED",
    val keywords: List<String> = emptyList(),
    val status: String = "ACTIVE",
    val version: Int = 1,
    val expiresAt: String? = null,
    val lastAccessedAt: String? = null,
    val accessCount: Int = 0,
    val createdAt: String,
    val updatedAt: String? = null
) {
    companion object {
        fun generateId(): String = UUID.randomUUID().toString()
    }
}

@Serializable
data class MemorySearchResult(
    val memories: List<Memory>,
    val totalCount: Int,
    val page: Int,
    val pageSize: Int
)

@Serializable
data class MemoryStats(
    val totalMemories: Int,
    val byType: Map<String, Int>,
    val bySensitivity: Map<String, Int>,
    val oldestMemory: String?,
    val newestMemory: String?
)

@Serializable
data class MemoryConflict(
    val existingMemoryId: String,
    val existingContent: String,
    val newContent: String,
    val conflictType: String // "CONTRADICTION" | "DUPLICATE" | "UPDATE"
)
