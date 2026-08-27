package com.swara.ai.data.local

import com.swara.ai.data.local.ConversationEntity
import com.swara.ai.domain.repository.ChatMemoryRepository
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

class LocalChatMemoryRepositoryImpl (
    private val conversationDao: ConversationDao
) : ChatMemoryRepository {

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

    override suspend fun clearHistory() = conversationDao.deleteAll()
}
