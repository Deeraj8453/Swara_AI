package com.swara.ai.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.swara.ai.domain.memory.MemorySensitivity
import com.swara.ai.domain.memory.MemorySource
import com.swara.ai.domain.memory.MemoryType

/** A single conversation turn stored locally for history and memory retrieval. */
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val role: String,          // "user" | "assistant"
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val languageCode: String = "en-US"
)

/** A memory entry — can be a pinned fact, preference, or auto-generated summary. */
@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val summary: String = "",
    val type: MemoryType = MemoryType.SEMANTIC,
    val sensitivity: MemorySensitivity = MemorySensitivity.NORMAL,
    val source: MemorySource = MemorySource.AI_INFERRED,
    val pinned: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    /** Serialised float array (base64 or JSON) for future vector search. */
    val embeddingBlob: String = ""
)
