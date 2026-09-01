package com.swara.ai.domain.repository

import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.Device
import kotlinx.coroutines.flow.Flow

/**
 * SyncRepository - Interface for synchronization operations.
 * Handles offline-first sync between local database and backend.
 */
interface SyncRepository {
    /**
     * Trigger a full synchronization for the current user.
     * Returns a flow of sync state updates.
     */
    fun sync(): Flow<SyncState>

    /**
     * Manually trigger sync for a specific memory.
     */
    suspend fun syncMemory(memoryId: String): Result<Unit>

    /**
     * Manually trigger sync for a specific device.
     */
    suspend fun syncDevice(deviceId: String): Result<Unit>

    /**
     * Get current sync status for UI display.
     */
    fun getSyncStatus(): Flow<SyncStatus>

    /**
     * Get pending sync count for badge display.
     */
    suspend fun getPendingCount(): Result<Int>

    /**
     * Cancel any in-progress sync.
     */
    suspend fun cancelSync()

    /**
     * Force re-sync from server (pull changes).
     */
    suspend fun pullFromServer(): Result<Unit>

    /**
     * Resolve a conflict by choosing local or server version.
     */
    suspend fun resolveConflict(
        entityType: String,
        entityId: String,
        resolution: ConflictResolution
    ): Result<Unit>
}

/**
 * Sync state machine for UI observation.
 */
sealed interface SyncState {
    data class Idle(val lastSyncAt: Long? = null) : SyncState
    data class WaitingForNetwork(val reason: String = "Waiting for network...") : SyncState
    data class Queued(val pendingCount: Int) : SyncState
    data class Syncing(val progress: Float, val currentOperation: String?) : SyncState
    data class Retrying(val attempt: Int, val maxRetries: Int, val nextRetryAt: Long) : SyncState
    data class Conflict(val entityType: String, val entityId: String, val localVersion: Int, val serverVersion: Int) : SyncState
    data class Success(val syncedCount: Int, val timestamp: Long) : SyncState
    data class Error(val message: String, val isRetryable: Boolean) : SyncState
    data class Paused(val reason: String) : SyncState
}

/**
 * Sync status for quick UI checks.
 */
data class SyncStatus(
    val isSyncing: Boolean = false,
    val isOnline: Boolean = true,
    val pendingCount: Int = 0,
    val lastSyncAt: Long? = null,
    val nextRetryAt: Long? = null,
    val currentError: String? = null
)

/**
 * Conflict resolution strategy.
 */
enum class ConflictResolution {
    SERVER_WINS,
    CLIENT_WINS,
    MERGE
}

/**
 * Connectivity state abstraction.
 */
sealed interface ConnectivityState {
    object Online : ConnectivityState
    object Offline : ConnectivityState
    object Connecting : ConnectivityState
    object Unknown : ConnectivityState
}