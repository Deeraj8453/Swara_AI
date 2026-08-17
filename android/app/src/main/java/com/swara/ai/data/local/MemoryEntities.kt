package com.swara.ai.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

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
    val type: MemoryType = MemoryType.LONG_TERM,
    val pinned: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    /** Serialised float array (base64) for future vector search. */
    val embeddingBlob: String = ""
)

enum class MemoryType { SHORT_TERM, LONG_TERM, PREFERENCE, EVENT }
