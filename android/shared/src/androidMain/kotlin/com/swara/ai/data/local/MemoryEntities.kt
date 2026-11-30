package com.swara.ai.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.swara.ai.domain.memory.MemorySensitivity
import com.swara.ai.domain.memory.MemorySource
import com.swara.ai.domain.memory.MemoryType

/**
 * MemoryEntities.kt
 * Room entities for local-first persistence with full Phase 10 metadata + sync support.
 */
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val role: String,          // "user" | "assistant"
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val languageCode: String = "en-US"
)

/** Memory status for soft-delete / expiration handling. */
enum class MemoryStatus {
    ACTIVE,
    ARCHIVED,
    DELETED,
    SUPERSEDED,
    EXPIRED
}

/** A memory entry — full Phase 10 metadata for local-first sync. */
@Entity(
    tableName = "memories",
    indices = [
        Index("userId", "status", "isDeleted"),
        Index("userId", "type"),
        Index("userId", "expiresAt"),
        Index("syncStatus"),
        Index("serverId", unique = true),
    ]
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Local user ID (FK to users table) */
    val userId: Long = 0,
    /** Server-side UUID for sync correlation (nullable for locally-created) */
    val serverId: String? = null,
    val content: String,
    val summary: String = "",
    val type: MemoryType = MemoryType.SEMANTIC,
    val sensitivity: MemorySensitivity = MemorySensitivity.NORMAL,
    val source: MemorySource = MemorySource.AI_INFERRED,
    val keywords: String = "",           // JSON array
    val importanceScore: Int = 5,
    val confidence: Double = 1.0,
    val pinned: Boolean = false,
    val status: MemoryStatus = MemoryStatus.ACTIVE,
    val version: Int = 1,
    val expiresAt: Long = 0,             // 0 = no expiration
    val lastAccessedAt: Long = 0,        // 0 = never accessed
    val accessCount: Int = 0,
    val isDeleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Sync status: 0=SYNCED, 1=PENDING_CREATE, 2=PENDING_UPDATE, 3=PENDING_DELETE, 4=CONFLICT */
    val syncStatus: Int = 0,
    /** Last sync attempt timestamp for exponential backoff */
    val lastSyncAttempt: Long = 0,
    /** Sync retry count */
    val syncRetryCount: Int = 0,
    /** ETag/version vector for conflict detection */
    val serverVersion: Int = 0,
    /** Serialised float array (base64 or JSON) for vector search */
    val embeddingBlob: String = ""
)

/** Device entity for multi-device management */
@Entity(
    tableName = "devices",
    indices = [
        Index("deviceId", unique = true),
        Index("userId", "isRevoked"),
    ]
)
data class DeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long = 0,
    val serverId: String? = null,
    val deviceId: String,
    val deviceName: String? = null,
    val platform: String? = null,
    val appVersion: String? = null,
    val osVersion: String? = null,
    val isTrusted: Boolean = true,
    val isRevoked: Boolean = false,
    val isCurrent: Boolean = false,
    val lastSeenAt: Long = 0,
    val registeredAt: Long = System.currentTimeMillis(),
    val revokedAt: Long = 0,
    val syncStatus: Int = 0,
    val lastSyncAttempt: Long = 0,
    val syncRetryCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

/** Sync operation type for the queue */
enum class SyncOperationType {
    CREATE_MEMORY,
    UPDATE_MEMORY,
    DELETE_MEMORY,
    RESTORE_MEMORY,
    HARD_DELETE_MEMORY,
    REGISTER_DEVICE,
    UPDATE_DEVICE,
    REVOKE_DEVICE,
    REVOKE_OTHERS,
    CREATE_CONVERSATION,
    UPDATE_CONVERSATION,
    DELETE_CONVERSATION
}

/** Sync queue entry for offline-first operations */
@Entity(
    tableName = "sync_queue",
    indices = [
        Index("userId", "status"),
        Index("operationType"),
        Index("entityId"),
        Index("nextRetryAt"),
    ]
)
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long = 0,
    val operationType: SyncOperationType = SyncOperationType.CREATE_MEMORY,
    val entityId: Long = 0,           // Local entity ID (or 0 for CREATE)
    var serverId: String? = null,     // Server entity ID (for updates/deletes)
    /** Serialized operation payload (JSON) */
    val payload: String = "",
    /** Current status: 0=PENDING, 1=IN_PROGRESS, 2=COMPLETED, 3=FAILED, 4=CANCELLED */
    val status: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Number of retry attempts */
    val retryCount: Int = 0,
    /** Max retry attempts before marking as failed */
    val maxRetries: Int = 5,
    /** Exponential backoff: next retry timestamp */
    val nextRetryAt: Long = System.currentTimeMillis(),
    /** Last error message if failed */
    val lastError: String? = null,
    /** Idempotency key for deduplication */
    val idempotencyKey: String = "",
    /** Server response (if any) */
    var serverResponse: String? = null
)

/** Sync metadata for tracking last sync state */
@Entity(tableName = "sync_metadata")
data class SyncMetadataEntity(
    @PrimaryKey val key: String,
    val value: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)
