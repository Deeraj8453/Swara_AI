package com.swara.ai.domain.repository

import com.swara.ai.domain.model.Memory

interface MemoryRepository {
    suspend fun getMemories(limit: Int = 100): Result<List<Memory>>
    suspend fun deleteMemory(id: String): Result<Unit>
    suspend fun deleteAllMemories(): Result<Unit>
}
