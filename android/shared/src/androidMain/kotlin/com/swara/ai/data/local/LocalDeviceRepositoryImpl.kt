package com.swara.ai.data.local

import com.swara.ai.domain.model.Device
import com.swara.ai.domain.repository.DeviceRepository
import com.swara.ai.domain.repository.SyncRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * LocalDeviceRepository - Local-first implementation of DeviceRepository.
 * 
 * Reads/writes to local Room database, queues sync operations for background processing.
 */
class LocalDeviceRepository(
    private val deviceDao: DeviceDao,
    private val syncQueueDao: SyncQueueDao,
    private val syncRepository: SyncRepository,
    private val userStore: UserStore
) : DeviceRepository {

    private suspend fun getUserId(): Long? = userStore.getUserId()

    override suspend fun getDevices(includeRevoked: Boolean = false): Result<List<Device>> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val entities = if (includeRevoked) {
            deviceDao.getAll(userId).first()
        } else {
            deviceDao.getActive(userId).first()
        }
        Result.success(entities.map { entityToDevice(it) })
    }

    override suspend fun getDevice(deviceId: String): Result<Device> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val entity = deviceDao.findByDeviceId(deviceId, userId)
            ?: return@withContext Result.failure(Exception("Device not found"))
        Result.success(entityToDevice(entity))
    }

    override suspend fun registerDevice(
        deviceId: String,
        deviceName: String? = null,
        platform: String? = null,
        appVersion: String? = null,
        osVersion: String? = null
    ): Result<Device> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val now = System.currentTimeMillis()
        val serverId = UUID.randomUUID().toString()

        // Check if device already exists locally
        val existing = deviceDao.findByDeviceId(deviceId, userId)
        if (existing != null) {
            // Update existing
            val updated = existing.copy(
                deviceName = deviceName ?: existing.deviceName,
                platform = platform ?: existing.platform,
                appVersion = appVersion ?: existing.appVersion,
                osVersion = osVersion ?: existing.osVersion,
                isRevoked = false,
                revokedAt = 0,
                lastSeenAt = now,
                syncStatus = if (existing.syncStatus == 0) 2 else existing.syncStatus
            )
            deviceDao.update(updated)
            val op = SyncQueueEntity(
                userId = userId,
                operationType = SyncOperationType.UPDATE_DEVICE,
                entityId = existing.id,
                serverId = existing.serverId,
                payload = kotlinx.serialization.json.Json.encodeToString(mapOf(
                    "deviceName" to deviceName,
                    "isTrusted" to true
                )),
                idempotencyKey = "update_device_${existing.serverId}"
            )
            syncQueueDao.insert(op)
            syncRepository.syncDevice(existing.deviceId)
            return Result.success(entityToDevice(updated))
        }

        val entity = DeviceEntity(
            userId = userId,
            serverId = serverId,
            deviceId = deviceId,
            deviceName = deviceName,
            platform = platform,
            appVersion = appVersion,
            osVersion = osVersion,
            isTrusted = true,
            isRevoked = false,
            isCurrent = true,
            lastSeenAt = now,
            registeredAt = now,
            syncStatus = 1 // PENDING_CREATE
        )

        val id = deviceDao.insert(entity)

        // Update other devices to not be current
        deviceDao.updateLastSeen(userId, deviceId, now)

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.REGISTER_DEVICE,
            entityId = id,
            serverId = serverId,
            payload = kotlinx.serialization.json.Json.encodeToString(mapOf(
                "deviceId" to deviceId,
                "deviceName" to deviceName,
                "platform" to platform,
                "appVersion" to appVersion,
                "osVersion" to osVersion
            )),
            idempotencyKey = "register_device_$serverId"
        )
        syncQueueDao.insert(op)

        syncRepository.syncDevice(deviceId)

        Result.success(entityToDevice(entity.copy(id = id)))
    }

    override suspend fun updateDevice(
        deviceId: String,
        deviceName: String? = null,
        isTrusted: Boolean? = null
    ): Result<Device> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val existing = deviceDao.findByDeviceId(deviceId, userId)
            ?: return@withContext Result.failure(Exception("Device not found"))

        val updated = existing.copy(
            deviceName = deviceName ?: existing.deviceName,
            isTrusted = isTrusted ?: existing.isTrusted,
            updatedAt = System.currentTimeMillis(),
            syncStatus = if (existing.syncStatus == 0) 2 else existing.syncStatus
        )
        deviceDao.update(updated)

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.UPDATE_DEVICE,
            entityId = existing.id,
            serverId = existing.serverId,
            payload = kotlinx.serialization.json.Json.encodeToString(mapOf(
                "deviceName" to deviceName,
                "isTrusted" to isTrusted
            )),
            idempotencyKey = "update_device_${existing.serverId}"
        )
        syncQueueDao.insert(op)

        syncRepository.syncDevice(deviceId)

        Result.success(entityToDevice(updated))
    }

    override suspend fun revokeDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val existing = deviceDao.findByDeviceId(deviceId, userId)
            ?: return@withContext Result.failure(Exception("Device not found"))

        if (existing.isRevoked) {
            return@withContext Result.success(Unit) // Already revoked
        }

        val now = System.currentTimeMillis()
        val updated = existing.copy(
            isRevoked = true,
            revokedAt = now,
            isTrusted = false,
            updatedAt = now,
            syncStatus = 2 // PENDING_UPDATE
        )
        deviceDao.update(updated)

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.REVOKE_DEVICE,
            entityId = existing.id,
            serverId = existing.serverId,
            payload = "{}",
            idempotencyKey = "revoke_device_${existing.serverId}"
        )
        syncQueueDao.insert(op)

        syncRepository.syncDevice(deviceId)

        Result.success(Unit)
    }

    override suspend fun revokeOtherDevices(currentDeviceId: String): Result<Int> = withContext(Dispatchers.IO) {
        val userId = getUserId() ?: return@withContext Result.failure(Exception("No authenticated user"))
        val count = deviceDao.revokeOthers(userId, currentDeviceId, System.currentTimeMillis())

        if (count > 0) {
            // Queue sync for each revoked device
            val others = deviceDao.getAll(userId).first()
                .filter { it.deviceId != currentDeviceId && !it.isRevoked }
            
            for (dev in others) {
                val op = SyncQueueEntity(
                    userId = userId,
                    operationType = SyncOperationType.REVOKE_DEVICE,
                    entityId = dev.id,
                    serverId = dev.serverId,
                    payload = "{}",
                    idempotencyKey = "revoke_device_${dev.serverId}"
                )
                syncQueueDao.insert(op)
            }

            val op = SyncQueueEntity(
                userId = userId,
                operationType = SyncOperationType.REVOKE_OTHERS,
                entityId = 0,
                payload = kotlinx.serialization.json.Json.encodeToString(mapOf("currentDeviceId" to currentDeviceId)),
                idempotencyKey = "revoke_others_$currentDeviceId"
            )
            syncQueueDao.insert(op)
        }

        Result.success(count)
    }

    private fun entityToDevice(e: DeviceEntity): Device {
        return Device(
            id = e.serverId ?: "local_${e.id}",
            deviceId = e.deviceId,
            deviceName = e.deviceName,
            platform = e.platform,
            appVersion = e.appVersion,
            osVersion = e.osVersion,
            isTrusted = e.isTrusted,
            isRevoked = e.isRevoked,
            lastSeenAt = if (e.lastSeenAt > 0) java.time.Instant.ofEpochMilli(e.lastSeenAt).toString() else null,
            registeredAt = java.time.Instant.ofEpochMilli(e.registeredAt).toString(),
            revokedAt = if (e.revokedAt > 0) java.time.Instant.ofEpochMilli(e.revokedAt).toString() else null,
            isCurrent = e.isCurrent
        )
    }
}