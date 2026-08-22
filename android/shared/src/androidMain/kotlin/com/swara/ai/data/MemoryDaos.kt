package com.swara.ai.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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

    @Query("SELECT * FROM memories ORDER BY pinned DESC, timestamp DESC")
    fun getAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE pinned = 1 ORDER BY timestamp DESC")
    fun getPinned(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE content LIKE '%' || :query || '%' OR summary LIKE '%' || :query || '%' ORDER BY timestamp DESC LIMIT 10")
    suspend fun search(query: String): List<MemoryEntity>

    @Query("SELECT * FROM memories")
    suspend fun getAllMemoriesSnapshot(): List<MemoryEntity>

    @Query("UPDATE memories SET pinned = :pinned WHERE id = :id")
    suspend fun setPin(id: Long, pinned: Boolean)

    @Query("DELETE FROM memories WHERE pinned = 0 AND timestamp < :cutoff")
    suspend fun pruneUnpinned(cutoff: Long)
}
