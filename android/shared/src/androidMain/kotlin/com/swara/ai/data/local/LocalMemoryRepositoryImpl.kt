package com.swara.ai.data.local

import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.MemorySearchResult
import com.swara.ai.domain.model.MemoryStats
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.SyncRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * LocalMemoryRepository - Local-first implementation of MemoryRepository.
 * 
 * This is the primary data source for the UI. It reads/writes to the local
 * Room database immediately, then queues sync operations for the background
 * SyncRepository to process.
 * 
 * Architecture:
 *   UI → LocalMemoryRepository → Room Database → SyncQueue → SyncRepository → Backend
 */
class LocalMemoryRepository(
    private val memoryDao: MemoryDao,
    private val syncQueueDao: SyncQueueDao,
    private val syncRepository: SyncRepository,
    private val userStore: UserStore
) : MemoryRepository {

    private suspend fun getUserId(): Long? = userStore.getUserId()

    override suspend fun getMemories(
        limit: Int = 100,
        page: Int = 1,
        type: String? = null,
        status: String? = null,
        sensitivity: String? = null
    ): Result<MemorySearchResult> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val offset = (page - 1) * limit

        val memories = if (type != null) {
            // Room doesn't support dynamic WHERE clauses easily, so we filter in memory
            memoryDao.getAll(userId).first()
                .filter { it.type.name == type }
                .take(limit)
        } else {
            memoryDao.getPaginated(userId, limit, offset)
        }

        val totalCount = memoryDao.count(userId)
        val mappedMemories = memories.map { entityToMemory(it) }

        Result.success(MemorySearchResult(
            memories = mappedMemories,
            totalCount = totalCount,
            page = page,
            pageSize = limit
        ))
    }

    override suspend fun getMemory(id: String): Result<Memory> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val serverId = id // In local DB, we look up by serverId
        val entity = memoryDao.findByServerId(userId, serverId)
            ?: return@withContext Result.failure(Exception("Memory not found"))

        Result.success(entityToMemory(entity))
    }

    override suspend fun searchMemories(
        query: String,
        limit: Int = 10,
        type: String? = null,
        sensitivity: String? = null
    ): Result<List<Memory>> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val results = memoryDao.search(userId, query)
            .take(limit)
            .map { entityToMemory(it) }
        Result.success(results)
    }

    override suspend fun createMemory(
        content: String,
        type: String = "SEMANTIC",
        sensitivity: String = "NORMAL",
        source: String = "USER_STATED",
        importanceScore: Int = 5,
        confidence: Float = 1.0f,
        keywords: List<String> = emptyList(),
        expiresAt: String? = null
    ): Result<Memory> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val now = System.currentTimeMillis()
        val serverId = UUID.randomUUID().toString() // Optimistic local ID

        val entity = MemoryEntity(
            userId = userId,
            serverId = serverId,
            content = content,
            summary = "",
            type = com.swara.ai.domain.memory.MemoryType.valueOf(type),
            sensitivity = com.swara.ai.domain.memory.MemorySensitivity.valueOf(sensitivity),
            source = com.swara.ai.domain.memory.MemorySource.valueOf(source),
            keywords = kotlinx.serialization.json.Json.encodeToString(keywords),
            importanceScore = importanceScore,
            confidence = confidence.toDouble(),
            status = MemoryStatus.ACTIVE,
            version = 1,
            expiresAt = expiresAt?.let { parseTimestamp(it) } ?: 0,
            createdAt = now,
            updatedAt = now,
            syncStatus = 1, // PENDING_CREATE
            serverVersion = 0
        )

        val id = memoryDao.insert(entity)

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.CREATE_MEMORY,
            entityId = id,
            serverId = serverId,
            payload = kotlinx.serialization.json.Json.encodeToString(
                com.swara.ai.domain.model.Memory(
                    id = serverId,
                    type = type,
                    content = content,
                    summary = "",
                    importanceScore = importanceScore,
                    confidence = confidence,
                    source = source,
                    keywords = keywords,
                    status = "ACTIVE",
                    version = 1,
                    expiresAt = expiresAt,
                    lastAccessedAt = null,
                    accessCount = 0,
                    createdAt = java.time.Instant.ofEpochMilli(now).toString(),
                    updatedAt = null
                )
            ),
            idempotencyKey = "create_memory_$serverId"
        )
        syncQueueDao.insert(op)

        // Trigger sync
        syncRepository.syncMemory(serverId)

        Result.success(entityToMemory(entity.copy(id = id)))
    }

    override suspend fun updateMemory(
        id: String,
        content: String? = null,
        summary: String? = null,
        importanceScore: Int? = null,
        confidence: Float? = null,
        keywords: List<String>? = null,
        expiresAt: String? = null,
        version: Int
    ): Result<Memory> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))

        // Find by serverId
        val existing = memoryDao.findByServerId(userId, id)
            ?: return@withContext Result.failure(Exception("Memory not found"))

        // Check version for optimistic locking
        if (existing.version != version) {
            return@withContext Result.failure(Exception("Version conflict: expected $version, found ${existing.version}"))
        }

        val now = System.currentTimeMillis()
        val updated = existing.copy(
            content = content ?: existing.content,
            summary = summary ?: existing.summary,
            importanceScore = importanceScore ?: existing.importanceScore,
            confidence = confidence?.toDouble() ?: existing.confidence,
            keywords = keywords?.let { kotlinx.serialization.json.Json.encodeToString(it) } ?: existing.keywords,
            expiresAt = expiresAt?.let { parseTimestamp(it) } ?: existing.expiresAt,
            version = existing.version + 1,
            updatedAt = now,
            syncStatus = if (existing.syncStatus == 0) 2 else existing.syncStatus, // PENDING_UPDATE unless already pending
            serverVersion = existing.serverVersion
        )

        memoryDao.update(updated)

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.UPDATE_MEMORY,
            entityId = existing.id,
            serverId = existing.serverId,
            payload = kotlinx.serialization.json.Json.encodeToString(
                com.swara.ai.domain.model.Memory(
                    id = existing.serverId!!,
                    type = existing.type.name,
                    content = updated.content,
                    summary = updated.summary,
                    importanceScore = updated.importanceScore,
                    confidence = updated.confidence.toFloat(),
                    source = existing.source.name,
                    keywords = kotlinx.serialization.json.Json.decodeFromString(existing.keywords),
                    status = existing.status.name,
                    version = updated.version,
                    expiresAt = if (updated.expiresAt > 0) java.time.Instant.ofEpochMilli(updated.expiresAt).toString() else null,
                    lastAccessedAt = if (updated.lastAccessedAt > 0) java.time.Instant.ofEpochMilli(updated.lastAccessedAt).toString() else null,
                    accessCount = updated.accessCount,
                    createdAt = java.time.Instant.ofEpochMilli(updated.createdAt).toString(),
                    updatedAt = java.time.Instant.ofEpochMilli(updated.updatedAt).toString()
                )
            ),
            idempotencyKey = "update_memory_${existing.serverId}_${updated.version}"
        )
        syncQueueDao.insert(op)

        // Trigger sync
        syncRepository.syncMemory(existing.serverId!!)

        Result.success(entityToMemory(updated))
    }

    override suspend fun deleteMemory(id: String, hardDelete: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val existing = memoryDao.findByServerId(userId, id)
            ?: return@withContext Result.failure(Exception("Memory not found"))

        if (hardDelete) {
            val deleted = memoryDao.hardDelete(existing.id, userId)
            if (deleted == 0) return@withContext Result.failure(Exception("Memory not found"))
        } else {
            val deleted = memoryDao.softDelete(existing.id, userId, System.currentTimeMillis())
            if (deleted == 0) return@withContext Result.failure(Exception("Memory not found"))
        }

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = if (hardDelete) SyncOperationType.HARD_DELETE_MEMORY else SyncOperationType.DELETE_MEMORY,
            entityId = existing.id,
            serverId = existing.serverId,
            payload = kotlinx.serialization.json.Json.encodeToString(
                mapOf("hardDelete" to hardDelete)
            ),
            idempotencyKey = "${if (hardDelete) "hard_delete" else "delete"}_memory_${existing.serverId}"
        )
        syncQueueDao.insert(op)

        // Trigger sync
        syncRepository.syncMemory(existing.serverId!!)

        Result.success(Unit)
    }

    override suspend fun restoreMemory(id: String): Result<Memory> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val existing = memoryDao.findByServerId(userId, id)
            ?: return@withContext Result.failure(Exception("Memory not found"))

        if (!existing.isDeleted) {
            return@withContext Result.failure(Exception("Memory is not deleted"))
        }

        val restored = memoryDao.restore(existing.id, userId, System.currentTimeMillis())
        if (restored == 0) return@withContext Result.failure(Exception("Restore failed"))

        val updated = existing.copy(
            isDeleted = false,
            status = MemoryStatus.ACTIVE,
            updatedAt = System.currentTimeMillis(),
            syncStatus = 2 // PENDING_UPDATE
        )
        memoryDao.update(updated)

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.RESTORE_MEMORY,
            entityId = existing.id,
            serverId = existing.serverId,
            payload = "{}",
            idempotencyKey = "restore_memory_${existing.serverId}"
        )
        syncQueueDao.insert(op)

        syncRepository.syncMemory(existing.serverId!!)

        Result.success(entityToMemory(updated))
    }

    override suspend fun deleteAllMemories(hardDelete: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        // This is a destructive operation - queue individual deletes for each memory
        val memories = memoryDao.getAllMemoriesSnapshot(userId)
        for (mem in memories) {
            if (!hardDelete && mem.isDeleted) continue
            val op = SyncQueueEntity(
                userId = userId,
                operationType = if (hardDelete) SyncOperationType.HARD_DELETE_MEMORY else SyncOperationType.DELETE_MEMORY,
                entityId = mem.id,
                serverId = mem.serverId,
                payload = kotlinx.serialization.json.Json.encodeToString(mapOf("hardDelete" to hardDelete)),
                idempotencyKey = "${if (hardDelete) "hard_delete" else "delete"}_memory_${mem.serverId}"
            )
            syncQueueDao.insert(op)
        }
        Result.success(Unit)
    }

    override suspend fun getStats(): Result<MemoryStats> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val memories = memoryDao.getAllMemoriesSnapshot(userId).filter { !it.isDeleted }
        
        val byType = memories.groupBy { it.type.name }.mapValues { it.value.size }
        val totalMemories = memories.size

        Result.success(MemoryStats(
            totalMemories = totalMemories,
            byType = byType,
            bySensitivity = mapOf("NORMAL" to totalMemories), // Simplified
            oldestMemory = memories.minByOrNull { it.createdAt }?.let { java.time.Instant.ofEpochMilli(it.createdAt).toString() },
            newestMemory = memories.maxByOrNull { it.createdAt }?.let { java.time.Instant.ofEpochMilli(it.createdAt).toString() }
        ))
    }

    override suspend fun incrementAccessCount(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val existing = memoryDao.findByServerId(userId, id)
            ?: return@withContext Result.failure(Exception("Memory not found"))

        memoryDao.incrementAccessCount(existing.id, userId, System.currentTimeMillis())
        Result.success(Unit)
    }

    // ─── Converters ────────────────────────────────────────────────────

    private fun entityToMemory(e: MemoryEntity): Memory {
        return Memory(
            id = e.serverId ?: "local_${e.id}",
            type = e.type.name,
            content = e.content,
            summary = e.summary.ifBlank { null },
            importanceScore = e.importanceScore,
            confidence = e.confidence.toFloat(),
            source = e.source.name,
            keywords = kotlinx.serialization.json.Json.decodeFromString(e.keywords),
            status = e.status.name,
            version = e.version,
            expiresAt = if (e.expiresAt > 0) java.time.Instant.ofEpochMilli(e.expiresAt).toString() else null,
            lastAccessedAt = if (e.lastAccessedAt > 0) java.time.Instant.ofEpochMilli(e.lastAccessedAt).toString() else null,
            accessCount = e.accessCount,
            createdAt = java.time.Instant.ofEpochMilli(e.createdAt).toString(),
            updatedAt = if (e.updatedAt > 0) java.time.Instant.ofEpochMilli(e.updatedAt).toString() else null
        )
    }

    private fun parseTimestamp(str: String?): Long {
        return try {
            java.time.Instant.parse(str!!).toEpochMilli()
        } catch (e: Exception) {
            0L
        }
    }
}