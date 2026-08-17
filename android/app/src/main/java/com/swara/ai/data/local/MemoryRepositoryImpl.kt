package com.swara.ai.data.local

import com.swara.ai.data.local.ConversationEntity
import com.swara.ai.data.local.MemoryEntity
import com.swara.ai.data.local.MemoryType
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryRepositoryImpl @Inject constructor(
    private val memoryDao: MemoryDao,
    private val conversationDao: ConversationDao
) : MemoryRepository {

    override fun getAllMemories() = memoryDao.getAll()
    override fun getPinnedMemories() = memoryDao.getPinned()

    override suspend fun saveMemory(content: String, type: MemoryType): Long =
        memoryDao.insert(MemoryEntity(content = content, type = type))

    override suspend fun pinMemory(id: Long, pinned: Boolean) = memoryDao.setPin(id, pinned)

    override suspend fun deleteMemory(memory: MemoryEntity) = memoryDao.delete(memory)

    override suspend fun searchMemories(query: String): List<MemoryEntity> =
        memoryDao.search(query)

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
