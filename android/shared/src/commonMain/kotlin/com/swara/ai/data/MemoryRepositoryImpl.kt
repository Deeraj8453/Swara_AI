package com.swara.ai.data.local

import com.swara.ai.data.local.ConversationEntity
import com.swara.ai.data.local.MemoryEntity
import com.swara.ai.domain.ai.AiRouter
import com.swara.ai.domain.memory.CosineSimilarity
import com.swara.ai.domain.memory.MemoryType
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

class MemoryRepositoryImpl (
    private val memoryDao: MemoryDao,
    private val conversationDao: ConversationDao,
    private val aiRouter: AiRouter
) : MemoryRepository {

    override fun getAllMemories() = memoryDao.getAll()
    override fun getPinnedMemories() = memoryDao.getPinned()

    override suspend fun saveMemory(content: String, type: MemoryType): Long {
        val embedResult = aiRouter.embed(content)
        val embeddingBlob = if (embedResult.isSuccess) {
            CosineSimilarity.encodeToBase64(embedResult.getOrThrow())
        } else ""

        return memoryDao.insert(MemoryEntity(
            content = content,
            type = type,
            embeddingBlob = embeddingBlob
        ))
    }

    override suspend fun pinMemory(id: Long, pinned: Boolean) = memoryDao.setPin(id, pinned)

    override suspend fun deleteMemory(memory: MemoryEntity) = memoryDao.delete(memory)

    override suspend fun searchMemories(query: String): List<MemoryEntity> {
        val queryEmbedResult = aiRouter.embed(query)
        val allMemories = memoryDao.getAllMemoriesSnapshot()

        if (queryEmbedResult.isFailure) {
            // Fallback to lexical search if embedding fails
            return memoryDao.search(query)
        }

        val queryVector = queryEmbedResult.getOrThrow()
        val scoredMemories = allMemories.mapNotNull { memory ->
            val memVector = CosineSimilarity.decodeFromBase64(memory.embeddingBlob)
            if (memVector != null) {
                val score = CosineSimilarity.compute(queryVector, memVector)
                Pair(memory, score)
            } else null
        }

        // Return top 10 most similar memories, threshold > 0.5
        return scoredMemories
            .filter { it.second > 0.5f }
            .sortedByDescending { it.second }
            .take(10)
            .map { it.first }
    }

    override suspend fun pruneOldMemories(keepDays: Int) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(keepDays.toLong())
        memoryDao.pruneUnpinned(cutoff)
    }

    override suspend fun saveMessage(sessionId: String, role: String, content: String, lang: String) {
        conversationDao.insert(
            ConversationEntity(
                sessionId = sessionId,
                role = role,
                content = content,
                languageCode = lang
            )
        )
    }

    override suspend fun getRecentHistory(limit: Int): List<Pair<String, String>> =
        conversationDao.getRecent(limit).map { it.role to it.content }

    override suspend fun getSessionHistory(sessionId: String): Flow<List<ConversationEntity>> =
        conversationDao.getBySession(sessionId)

    override suspend fun clearHistory() = conversationDao.deleteAll()
}
