package com.swara.ai.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conversation: ConversationEntity): Long

    @Query("SELECT * FROM conversations WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun getBySession(sessionId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 50): List<ConversationEntity>

    @Query("SELECT * FROM conversations ORDER BY timestamp ASC")
    fun getAllFlow(): Flow<List<ConversationEntity>>

    @Query("DELETE FROM conversations WHERE timestamp < :cutoff")
    suspend fun pruneOlderThan(cutoff: Long)

    @Query("SELECT COUNT(*) FROM conversations")
    suspend fun count(): Int

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}

@Dao
interface MemoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: MemoryEntity): Long

    @Update
    suspend fun update(memory: MemoryEntity)

    @Delete
    suspend fun delete(memory: MemoryEntity)

    @Query("SELECT * FROM memories WHERE userId = :userId AND isDeleted = 0 ORDER BY pinned DESC, createdAt DESC")
    fun getAll(userId: Long): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE userId = :userId AND pinned = 1 AND isDeleted = 0 ORDER BY createdAt DESC")
    fun getPinned(userId: Long): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE userId = :userId AND isDeleted = 0 AND (content LIKE '%' || :query || '%' OR summary LIKE '%' || :query || '%') ORDER BY createdAt DESC LIMIT 10")
    suspend fun search(userId: Long, query: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE userId = :userId")
    suspend fun getAllMemoriesSnapshot(userId: Long): List<MemoryEntity>

    @Query("UPDATE memories SET pinned = :pinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPin(id: Long, pinned: Boolean, updatedAt: Long)

    @Query("UPDATE memories SET isDeleted = 1, status = 'DELETED', updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun softDelete(id: Long, userId: Long, updatedAt: Long): Int

    @Query("UPDATE memories SET isDeleted = 0, status = 'ACTIVE', updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun restore(id: Long, userId: Long, updatedAt: Long): Int

    @Query("DELETE FROM memories WHERE id = :id AND userId = :userId")
    suspend fun hardDelete(id: Long, userId: Long): Int

    @Query("UPDATE memories SET accessCount = accessCount + 1, lastAccessedAt = :now, updatedAt = :now WHERE id = :id AND userId = :userId")
    suspend fun incrementAccessCount(id: Long, userId: Long, now: Long): Int

    @Query("SELECT * FROM memories WHERE userId = :userId AND isDeleted = 0 AND (expiresAt > 0 AND expiresAt < :now) AND status = 'ACTIVE'")
    suspend fun getExpiredMemories(userId: Long, now: Long): List<MemoryEntity>

    @Query("UPDATE memories SET status = 'EXPIRED', updatedAt = :now WHERE userId = :userId AND (expiresAt > 0 AND expiresAt < :now) AND status = 'ACTIVE'")
    suspend fun markExpired(userId: Long, now: Long): Int

    @Query("SELECT * FROM memories WHERE userId = :userId AND isDeleted = 1")
    fun getDeleted(userId: Long): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE userId = :userId AND serverId = :serverId")
    suspend fun findByServerId(userId: Long, serverId: String): MemoryEntity?

    @Query("SELECT * FROM memories WHERE userId = :userId AND syncStatus != 0")
    fun getPendingSync(userId: Long): Flow<List<MemoryEntity>>

    @Query("UPDATE memories SET syncStatus = :syncStatus, lastSyncAttempt = :now, syncRetryCount = syncRetryCount + 1 WHERE id = :id AND userId = :userId")
    suspend fun updateSyncStatus(id: Long, userId: Long, syncStatus: Int, now: Long): Int

    @Query("UPDATE memories SET serverId = :serverId, serverVersion = :serverVersion, syncStatus = 0, updatedAt = :now WHERE id = :id AND userId = :userId")
    suspend fun markSynced(id: Long, userId: Long, serverId: String, serverVersion: Int, now: Long): Int

    @Query("SELECT * FROM memories WHERE userId = :userId AND isDeleted = 0 ORDER BY createdAt DESC LIMIT :limit OFFSET :offset")
    suspend fun getPaginated(userId: Long, limit: Int, offset: Int): List<MemoryEntity>

    @Query("SELECT COUNT(*) FROM memories WHERE userId = :userId AND isDeleted = 0")
    suspend fun count(userId: Long): Int

    @Transaction
    suspend fun insertWithSync(memory: MemoryEntity): Long {
        return insert(memory)
    }
}

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(device: DeviceEntity): Long

    @Update
    suspend fun update(device: DeviceEntity)

    @Delete
    suspend fun delete(device: DeviceEntity)

    @Query("SELECT * FROM devices WHERE userId = :userId ORDER BY isRevoked ASC, lastSeenAt DESC")
    fun getAll(userId: Long): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE userId = :userId AND isRevoked = 0 ORDER BY lastSeenAt DESC")
    fun getActive(userId: Long): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :id AND userId = :userId")
    suspend fun findById(id: Long, userId: Long): DeviceEntity?

    @Query("SELECT * FROM devices WHERE deviceId = :deviceId AND userId = :userId")
    suspend fun findByDeviceId(deviceId: String, userId: Long): DeviceEntity?

    @Query("SELECT * FROM devices WHERE deviceId = :deviceId")
    suspend fun findByDeviceIdGlobal(deviceId: String): DeviceEntity?

    @Query("UPDATE devices SET isRevoked = 1, revokedAt = :now, isTrusted = 0, updatedAt = :now WHERE id = :id AND userId = :userId")
    suspend fun revoke(id: Long, userId: Long, now: Long): Int

    @Query("UPDATE devices SET isRevoked = 1, revokedAt = :now, isTrusted = 0, updatedAt = :now WHERE userId = :userId AND deviceId != :currentDeviceId AND isRevoked = 0")
    suspend fun revokeOthers(userId: Long, currentDeviceId: String, now: Long): Int

    @Query("UPDATE devices SET isCurrent = CASE WHEN deviceId = :currentDeviceId THEN 1 ELSE 0 END, lastSeenAt = :now, updatedAt = :now WHERE userId = :userId")
    suspend fun updateLastSeen(userId: Long, currentDeviceId: String, now: Long): Int

    @Query("UPDATE devices SET deviceName = :name, updatedAt = :now WHERE id = :id AND userId = :userId")
    suspend fun updateName(id: Long, userId: Long, name: String, now: Long): Int

    @Query("UPDATE devices SET isTrusted = :trusted, updatedAt = :now WHERE id = :id AND userId = :userId")
    suspend fun updateTrusted(id: Long, userId: Long, trusted: Boolean, now: Long): Int

    @Query("SELECT * FROM devices WHERE userId = :userId AND syncStatus != 0")
    fun getPendingSync(userId: Long): Flow<List<DeviceEntity>>

    @Query("UPDATE devices SET syncStatus = :syncStatus, lastSyncAttempt = :now, syncRetryCount = syncRetryCount + 1 WHERE id = :id AND userId = :userId")
    suspend fun updateSyncStatus(id: Long, userId: Long, syncStatus: Int, now: Long): Int

    @Query("UPDATE devices SET serverId = :serverId, syncStatus = 0, updatedAt = :now WHERE id = :id AND userId = :userId")
    suspend fun markSynced(id: Long, userId: Long, serverId: String, now: Long): Int
}

@Dao
interface SyncQueueDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(op: SyncQueueEntity): Long

    @Update
    suspend fun update(op: SyncQueueEntity)

    @Delete
    suspend fun delete(op: SyncQueueEntity)

    @Query("SELECT * FROM sync_queue WHERE userId = :userId AND status IN (0, 1) ORDER BY nextRetryAt ASC")
    fun getPending(userId: Long): Flow<List<SyncQueueEntity>>

    @Query("SELECT * FROM sync_queue WHERE userId = :userId AND status IN (0, 1) AND nextRetryAt <= :now ORDER BY nextRetryAt ASC LIMIT :limit")
    suspend fun getReadyForRetry(userId: Long, now: Long, limit: Int = 50): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue WHERE userId = :userId AND idempotencyKey = :key AND status != 3")
    suspend fun findByIdempotencyKey(userId: Long, key: String): SyncQueueEntity?

    @Query("SELECT * FROM sync_queue WHERE userId = :userId AND status = 3 AND retryCount >= maxRetries")
    suspend fun getFailed(userId: Long): List<SyncQueueEntity>

    @Query("UPDATE sync_queue SET status = 1, updatedAt = :now WHERE id = :id")
    suspend fun markInProgress(id: Long, now: Long): Int

    @Query("UPDATE sync_queue SET status = 2, updatedAt = :now, serverResponse = :response WHERE id = :id")
    suspend fun markCompleted(id: Long, now: Long, response: String?): Int

    @Query("UPDATE sync_queue SET status = 3, updatedAt = :now, retryCount = retryCount + 1, lastError = :error, nextRetryAt = :nextRetry WHERE id = :id")
    suspend fun markFailed(id: Long, now: Long, error: String, nextRetry: Long): Int

    @Query("UPDATE sync_queue SET status = 4, updatedAt = :now WHERE id = :id")
    suspend fun markCancelled(id: Long, now: Long): Int

    @Query("DELETE FROM sync_queue WHERE userId = :userId AND status = 2 AND updatedAt < :cutoff")
    suspend fun pruneCompleted(userId: Long, cutoff: Long): Int

    @Query("SELECT COUNT(*) FROM sync_queue WHERE userId = :userId AND status IN (0, 1)")
    suspend fun countPending(userId: Long): Int
}

@Dao
interface SyncMetadataDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: SyncMetadataEntity)

    @Query("SELECT * FROM sync_metadata WHERE key = :key")
    suspend fun get(key: String): SyncMetadataEntity?

    @Query("SELECT * FROM sync_metadata")
    suspend fun getAll(): List<SyncMetadataEntity>

    @Query("DELETE FROM sync_metadata WHERE key = :key")
    suspend fun delete(key: String)
}
