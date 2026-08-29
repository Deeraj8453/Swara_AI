package com.swara.ai.domain.repository

import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.MemorySearchResult
import com.swara.ai.domain.model.MemoryStats
import com.swara.ai.domain.memory.MemoryType
import com.swara.ai.domain.memory.MemoryStatus

interface MemoryRepository {
    suspend fun getMemories(
        limit: Int = 100,
        page: Int = 1,
        type: String? = null,
        status: String? = null,
        sensitivity: String? = null
    ): Result<MemorySearchResult>

    suspend fun getMemory(id: String): Result<Memory>

    suspend fun searchMemories(
        query: String,
        limit: Int = 10,
        type: String? = null,
        sensitivity: String? = null
    ): Result<List<Memory>>

    suspend fun createMemory(
        content: String,
        type: String = "SEMANTIC",
        sensitivity: String = "NORMAL",
        source: String = "USER_STATED",
        importanceScore: Int = 5,
        confidence: Float = 1.0f,
        keywords: List<String> = emptyList(),
        expiresAt: String? = null
    ): Result<Memory>

    suspend fun updateMemory(
        id: String,
        content: String? = null,
        summary: String? = null,
        importanceScore: Int? = null,
        confidence: Float? = null,
        keywords: List<String>? = null,
        expiresAt: String? = null,
        version: Int
    ): Result<Memory>

    suspend fun deleteMemory(id: String, hardDelete: Boolean = false): Result<Unit>

    suspend fun restoreMemory(id: String): Result<Memory>

    suspend fun deleteAllMemories(hardDelete: Boolean = false): Result<Unit>

    suspend fun getStats(): Result<MemoryStats>

    suspend fun incrementAccessCount(id: String): Result<Unit>
}
