package com.swara.ai.domain.repository

import com.swara.ai.data.local.MemoryEntity
import com.swara.ai.domain.memory.MemoryType
import kotlinx.coroutines.flow.Flow

interface MemoryRepository {
    fun getAllMemories(): Flow<List<MemoryEntity>>
    fun getPinnedMemories(): Flow<List<MemoryEntity>>
    suspend fun saveMemory(content: String, type: MemoryType = MemoryType.SEMANTIC): Long
    suspend fun pinMemory(id: Long, pinned: Boolean)
    suspend fun deleteMemory(memory: MemoryEntity)
    suspend fun searchMemories(query: String): List<MemoryEntity>
    suspend fun pruneOldMemories(keepDays: Int = 30)

    // Conversation history
    suspend fun saveMessage(sessionId: String, role: String, content: String, lang: String = "en-US")
    suspend fun getRecentHistory(limit: Int = 20): List<Pair<String, String>> // role to content
    suspend fun getSessionHistory(sessionId: String): Flow<List<com.swara.ai.data.local.ConversationEntity>>
    suspend fun clearHistory()
}
