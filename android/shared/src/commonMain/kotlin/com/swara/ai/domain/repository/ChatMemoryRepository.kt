package com.swara.ai.domain.repository

interface ChatMemoryRepository {
    suspend fun clearHistory()
    suspend fun saveMessage(sessionId: String, role: String, content: String, lang: String = "en-US")
}
