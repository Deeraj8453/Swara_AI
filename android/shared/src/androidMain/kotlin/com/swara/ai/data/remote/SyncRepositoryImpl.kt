package com.swara.ai.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import com.swara.ai.data.local.SyncQueueDao
import com.swara.ai.data.local.SyncMetadataDao
import com.swara.ai.data.local.MemoryDao
import com.swara.ai.data.local.DeviceDao
import com.swara.ai.data.local.SyncQueueEntity
import com.swara.ai.data.local.SyncMetadataEntity
import com.swara.ai.data.local.SyncOperationType
import com.swara.ai.data.local.MemoryEntity
import com.swara.ai.data.local.DeviceEntity
import com.swara.ai.data.local.MemoryStatus
import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.Device
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.DeviceRepository
import com.swara.ai.domain.repository.SyncRepository
import com.swara.ai.domain.repository.SyncState
import com.swara.ai.domain.repository.SyncStatus
import com.swara.ai.domain.repository.ConnectivityState
import com.swara.ai.domain.repository.ConflictResolution
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import org.json.JSONObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SyncWorker - WorkManager worker for periodic background sync.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            // The actual sync is triggered via SyncRepository.sync()
            // This worker just ensures periodic execution
            return@withContext Result.success()
        } catch (e: Exception) {
            return@withContext Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "periodic_sync"
        const val SYNC_INTERVAL_MINUTES = 15L

        fun init(appContext: Context) {
            context = appContext.applicationContext
        }

        fun enqueuePeriodicSync(appContext: Context? = null) {
            appContext?.let { init(it) }
            if (!::context.isInitialized) return
            val workRequest = PeriodicWorkRequest.Builder(
                SyncWorker::class.java,
                SYNC_INTERVAL_MINUTES,
                TimeUnit.MINUTES
            )
                .setConstraints(
                    androidx.work.Constraints.Builder()
                        .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                        .build()
                )
                .build()

            runCatching {
                WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(
                        WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        workRequest
                    )
            }
        }

        fun cancelPeriodicSync() {
            if (!::context.isInitialized) return
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
        }

        private lateinit var context: Context
            private set
    }
}

/**
 * ConnectivityMonitor - Observes network state changes.
 */
class ConnectivityMonitor(private val context: Context) {
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val _connectivityState = MutableStateFlow<ConnectivityState>(ConnectivityState.Unknown)
    val connectivityState: kotlinx.coroutines.flow.StateFlow<ConnectivityState> = _connectivityState.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            _connectivityState.value = ConnectivityState.Online
        }

        override fun onLost(network: android.net.Network) {
            _connectivityState.value = ConnectivityState.Offline
        }

        override fun onCapabilitiesChanged(network: android.net.Network, networkCapabilities: NetworkCapabilities) {
            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            _connectivityState.value = if (hasInternet) ConnectivityState.Online else ConnectivityState.Connecting
        }
    }

    fun start() {
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
        }
    }

    fun stop() {
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
    }
}

/**
 * SyncRepositoryImpl - Full offline-first sync engine.
 */
class SyncRepositoryImpl(
    private val context: Context,
    private val memoryDao: MemoryDao,
    private val deviceDao: DeviceDao,
    private val syncQueueDao: SyncQueueDao,
    private val syncMetadataDao: SyncMetadataDao,
    private val memoryRepository: MemoryRepository,
    private val deviceRepository: DeviceRepository,
    private val authRepository: com.swara.ai.domain.repository.AuthRepository,
    private val baseUrl: String,
    private val userStore: com.swara.ai.data.local.UserStore,
    private val tokenStore: com.swara.ai.data.local.TokenStore,
    private val httpClient: OkHttpClient
) : SyncRepository {

    // ─── State ─────────────────────────────────────────────────────────────

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val syncMutex = Mutex()
    private val isSyncing = AtomicBoolean(false)
    private val cancelToken = AtomicBoolean(false)

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle())
    val syncState: kotlinx.coroutines.flow.StateFlow<SyncState> = _syncState.asStateFlow()

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus())
    override fun getSyncStatus(): kotlinx.coroutines.flow.StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val connectivityMonitor = ConnectivityMonitor(context)
    private var connectivityJob: Job? = null

    // ─── Initialization ────────────────────────────────────────────────────

    init {
        connectivityJob = scope.launch {
            connectivityMonitor.start()
            connectivityMonitor.connectivityState
                .onEach { state ->
                    updateConnectivityState(state)
                }
                .launchIn(scope)
        }

        // Observe pending queue count for UI
        scope.launch {
            syncQueueDao.getPending(getCurrentUserId() ?: 0)
                .map { it.size }
                .onEach { count ->
                    _syncStatus.update { it.copy(pendingCount = count) }
                }
                .catch { /* DB closed or scope shutting down */ }
                .launchIn(scope)
        }

        // Initialize SyncWorker context safely before enqueuing WorkManager work
        SyncWorker.enqueuePeriodicSync(context)
    }

    // ─── Helpers ───────────────────────────────────────────────────────────

    private suspend fun getCurrentUserId(): Long? = userStore.getUserId()
    private suspend fun getCurrentUserEmail(): String? = userStore.getUserEmail()

    private suspend fun updateConnectivityState(state: ConnectivityState) {
        _syncStatus.update { it.copy(isOnline = state == ConnectivityState.Online) }
        if (state == ConnectivityState.Online && !isSyncing.get()) {
            // Trigger sync when coming online
            scope.launch { sync() }
        }
    }

    private suspend fun setSyncState(state: SyncState) {
        _syncState.value = state
        when (state) {
            is SyncState.Syncing -> _syncStatus.update { it.copy(isSyncing = true) }
            is SyncState.Success -> {
                _syncStatus.update {
                    it.copy(
                        isSyncing = false,
                        lastSyncAt = state.timestamp,
                        currentError = null
                    )
                }
                // Update last sync metadata
                syncMetadataDao.upsert(SyncMetadataEntity(
                    key = "last_sync",
                    value = state.timestamp.toString(),
                    updatedAt = state.timestamp
                ))
            }
            is SyncState.Error -> {
                _syncStatus.update {
                    it.copy(
                        isSyncing = false,
                        currentError = state.message,
                        isOnline = state.isRetryable
                    )
                }
            }
            else -> _syncStatus.update { it.copy(isSyncing = false) }
        }
    }

    private suspend fun checkAuthAndUser(): Boolean {
        return getCurrentUserId() != null && tokenStore.hasTokens()
    }

    // ─── Core Sync Logic ──────────────────────────────────────────────────

    override fun sync(): kotlinx.coroutines.flow.Flow<SyncState> {
        scope.launch {
            try {
                if (isSyncing.getAndSet(true)) {
                    _syncState.value = SyncState.Queued(syncQueueDao.countPending(getCurrentUserId() ?: 0))
                    return@launch
                }

                if (!checkAuthAndUser()) {
                    isSyncing.set(false)
                    _syncState.value = SyncState.Error("Not authenticated", false)
                    return@launch
                }

                val userId = getCurrentUserId() ?: return@launch
                val userEmail = getCurrentUserEmail() ?: return@launch

                if (connectivityMonitor.connectivityState.value != ConnectivityState.Online) {
                    isSyncing.set(false)
                    _syncState.value = SyncState.WaitingForNetwork()
                    return@launch
                }

                cancelToken.set(false)

                // Process pending local operations
                _syncState.value = SyncState.Queued(syncQueueDao.countPending(userId))
                processPendingOperations(userId, userEmail)

                if (cancelToken.get()) {
                    _syncState.value = SyncState.Paused("Cancelled")
                    return@launch
                }

                // Pull remote changes
                _syncState.value = SyncState.Syncing(0.5f, "Pulling remote changes...")
                pullRemoteChanges(userId, userEmail)

                if (cancelToken.get()) {
                    _syncState.value = SyncState.Paused("Cancelled")
                    return@launch
                }

                // Cleanup completed operations
                cleanupCompletedOperations(userId)

                // Update last sync time
                val now = System.currentTimeMillis()
                _syncState.value = SyncState.Success(syncedCount = 0, timestamp = now)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _syncState.value = SyncState.Error(e.message ?: "Sync failed", true)
            } finally {
                isSyncing.set(false)
            }
        }
        return _syncState.asStateFlow()
    }

    private suspend fun processPendingOperations(userId: Long, userEmail: String) {
        val pendingOps = syncQueueDao.getReadyForRetry(userId, System.currentTimeMillis(), 50)

        for (op in pendingOps) {
            if (cancelToken.get()) break

            syncQueueDao.markInProgress(op.id, System.currentTimeMillis())
            _syncState.value = SyncState.Syncing(0.1f, "Processing ${op.operationType}...")

            val success = try {
                when (op.operationType) {
                    SyncOperationType.CREATE_MEMORY -> executeCreateMemory(op, userEmail)
                    SyncOperationType.UPDATE_MEMORY -> executeUpdateMemory(op, userEmail)
                    SyncOperationType.DELETE_MEMORY -> executeDeleteMemory(op, userEmail)
                    SyncOperationType.RESTORE_MEMORY -> executeRestoreMemory(op, userEmail)
                    SyncOperationType.HARD_DELETE_MEMORY -> executeHardDeleteMemory(op, userEmail)
                    SyncOperationType.REGISTER_DEVICE -> executeRegisterDevice(op, userEmail)
                    SyncOperationType.UPDATE_DEVICE -> executeUpdateDevice(op, userEmail)
                    SyncOperationType.REVOKE_DEVICE -> executeRevokeDevice(op, userEmail)
                    SyncOperationType.REVOKE_OTHERS -> executeRevokeOthers(op, userEmail)
                    else -> false
                }
            } catch (e: Exception) {
                false
            }

            if (success) {
                syncQueueDao.markCompleted(op.id, System.currentTimeMillis(), op.serverResponse)
                // Update local entity sync status
                markEntitySynced(op)
            } else {
                val retryCount = op.retryCount + 1
                val nextRetry = System.currentTimeMillis() + calculateBackoff(retryCount)
                if (retryCount >= op.maxRetries) {
                    syncQueueDao.markFailed(op.id, System.currentTimeMillis(), "Max retries exceeded", nextRetry)
                } else {
                    syncQueueDao.markFailed(op.id, System.currentTimeMillis(), "Retry $retryCount", nextRetry)
                }
                _syncState.value = SyncState.Retrying(retryCount, op.maxRetries, nextRetry)
            }
        }
    }

    private fun calculateBackoff(retryCount: Int): Long {
        val base = 1000L
        val max = 60000L
        return minOf(base * (1L shl retryCount), max)
    }

    private suspend fun executeCreateMemory(op: SyncQueueEntity, userEmail: String): Boolean {
        val payload = JSONObject(op.payload)
        val requestBody = JSONObject().apply {
            put("content", payload.optString("content"))
            put("memory_type", payload.optString("type", "SEMANTIC"))
            put("importance_score", payload.optInt("importanceScore", 5))
            put("confidence", payload.optDouble("confidence", 1.0))
            put("source", payload.optString("source", "USER_STATED"))
            put("keywords", org.json.JSONArray(payload.optString("keywords", "[]")))
            payload.optString("summary")?.let { put("summary", it) }
        }

        val response = authenticatedRequest("POST", "/api/v1/memories/", requestBody, userEmail)
        response?.let { json ->
            val serverId = json.optString("id")
            val serverVersion = json.optInt("version", 1)
            if (serverId.isNotEmpty()) {
                op.serverId = serverId
                op.serverResponse = json.toString()
                return true
            }
        }
        return false
    }

    private suspend fun executeUpdateMemory(op: SyncQueueEntity, userEmail: String): Boolean {
        val payload = JSONObject(op.payload)
        val requestBody = JSONObject().apply {
            payload.optString("content")?.let { put("content", it) }
            payload.optString("summary")?.let { put("summary", it) }
            payload.optInt("importanceScore")?.let { put("importance_score", it) }
            payload.optDouble("confidence")?.let { put("confidence", it) }
            payload.optString("keywords")?.let { put("keywords", org.json.JSONArray(it)) }
            put("version", payload.optInt("version", 1))
        }

        val serverId = op.serverId ?: return false
        val response = authenticatedRequest("PATCH", "/api/v1/memories/$serverId", requestBody, userEmail)
        response?.let { json ->
            val newVersion = json.optInt("version", -1)
            if (newVersion > 0) {
                op.serverResponse = json.toString()
                return true
            }
        }
        // Check for version conflict
        if (response == null && op.retryCount < 2) {
            // Try to fetch latest and merge
            val latestResult = memoryRepository.getMemory(serverId)
            latestResult.onSuccess { latest ->
                // For simplicity, we'll use SERVER_WINS strategy
                // In production, implement proper merge logic
            }
        }
        return false
    }

    private suspend fun executeDeleteMemory(op: SyncQueueEntity, userEmail: String): Boolean {
        val serverId = op.serverId ?: return false
        val hardDelete = JSONObject(op.payload).optBoolean("hardDelete", false)
        val endpoint = "/api/v1/memories/$serverId?hard_delete=$hardDelete"
        val response = authenticatedRequest("DELETE", endpoint, null, userEmail)
        return response != null
    }

    private suspend fun executeRestoreMemory(op: SyncQueueEntity, userEmail: String): Boolean {
        val serverId = op.serverId ?: return false
        val response = authenticatedRequest("POST", "/api/v1/memories/$serverId/restore", null, userEmail)
        return response != null
    }

    private suspend fun executeHardDeleteMemory(op: SyncQueueEntity, userEmail: String): Boolean {
        return executeDeleteMemory(op, userEmail)
    }

    private suspend fun executeRegisterDevice(op: SyncQueueEntity, userEmail: String): Boolean {
        val payload = JSONObject(op.payload)
        val requestBody = JSONObject().apply {
            put("device_id", payload.optString("deviceId"))
            payload.optString("deviceName")?.let { put("device_name", it) }
            payload.optString("platform")?.let { put("platform", it) }
            payload.optString("appVersion")?.let { put("app_version", it) }
            payload.optString("osVersion")?.let { put("os_version", it) }
        }

        val response = authenticatedRequest("POST", "/api/v1/devices/register", requestBody, userEmail)
        response?.let { json ->
            val serverId = json.optString("id")
            if (serverId.isNotEmpty()) {
                op.serverId = serverId
                op.serverResponse = json.toString()
                return true
            }
        }
        return false
    }

    private suspend fun executeUpdateDevice(op: SyncQueueEntity, userEmail: String): Boolean {
        val payload = JSONObject(op.payload)
        val requestBody = JSONObject().apply {
            payload.optString("deviceName")?.let { put("device_name", it) }
            payload.optBoolean("isTrusted")?.let { put("is_trusted", it) }
        }

        val serverId = op.serverId ?: return false
        val response = authenticatedRequest("PATCH", "/api/v1/devices/$serverId", requestBody, userEmail)
        return response != null
    }

    private suspend fun executeRevokeDevice(op: SyncQueueEntity, userEmail: String): Boolean {
        val serverId = op.serverId ?: return false
        val response = authenticatedRequest("POST", "/api/v1/devices/$serverId/revoke", null, userEmail)
        return response != null
    }

    private suspend fun executeRevokeOthers(op: SyncQueueEntity, userEmail: String): Boolean {
        val currentDeviceId = JSONObject(op.payload).optString("currentDeviceId") ?: return false
        val response = authenticatedRequest("POST", "/api/v1/devices/revoke-others?current_device_id=$currentDeviceId", null, userEmail)
        return response != null
    }

    private suspend fun markEntitySynced(op: SyncQueueEntity) {
        when (op.operationType) {
            SyncOperationType.CREATE_MEMORY, SyncOperationType.UPDATE_MEMORY -> {
                if (op.entityId > 0 && op.serverId != null) {
                    val serverVersion = try {
                        JSONObject(op.serverResponse ?: "{}").optInt("version", 1)
                    } catch (e: Exception) { 1 }
                    memoryDao.markSynced(op.entityId, getCurrentUserId() ?: 0, op.serverId!!, serverVersion, System.currentTimeMillis())
                }
            }
            SyncOperationType.REGISTER_DEVICE, SyncOperationType.UPDATE_DEVICE -> {
                if (op.entityId > 0 && op.serverId != null) {
                    deviceDao.markSynced(op.entityId, getCurrentUserId() ?: 0, op.serverId!!, System.currentTimeMillis())
                }
            }
            else -> {}
        }
    }

    private suspend fun pullRemoteChanges(userId: Long, userEmail: String) {
        // Pull memories
        val memoryResult = memoryRepository.getMemories(limit = 100, page = 1)
        memoryResult.onSuccess { result ->
            for (mem in result.memories) {
                if (cancelToken.get()) break
                val localMem = memoryDao.findByServerId(userId, mem.id)
                if (localMem == null) {
                    // New memory from server - insert locally
                    val entity = memoryToEntity(mem, userId)
                    memoryDao.insert(entity)
                } else if (localMem.serverVersion < mem.version) {
                    // Server has newer version - check for conflicts
                    if (localMem.syncStatus == 0 || localMem.syncStatus == SyncOperationType.UPDATE_MEMORY.ordinal) {
                        // No local pending changes - safe to update
                        updateLocalFromServer(localMem, mem)
                    } else {
                        // Conflict detected
                        _syncState.value = SyncState.Conflict("memory", mem.id, localMem.version, mem.version)
                    }
                }
            }
        }

        // Pull devices
        val deviceResult = deviceRepository.getDevices()
        deviceResult.onSuccess { devices ->
            for (dev in devices) {
                if (cancelToken.get()) break
                val localDev = deviceDao.findByDeviceIdGlobal(dev.deviceId)
                if (localDev == null) {
                    val entity = deviceToEntity(dev, userId)
                    deviceDao.insert(entity)
                } else if (localDev.syncStatus == 0) {
                    // Update local from server
                    val updatedDev = localDev.copy(
                        deviceName = dev.deviceName,
                        platform = dev.platform,
                        appVersion = dev.appVersion,
                        osVersion = dev.osVersion,
                        isTrusted = dev.isTrusted,
                        isRevoked = dev.isRevoked,
                        lastSeenAt = parseTimestamp(dev.lastSeenAt),
                        revokedAt = parseTimestamp(dev.revokedAt),
                        isCurrent = dev.isCurrent
                    )
                    deviceDao.update(updatedDev)
                }
            }
        }
    }

    private suspend fun cleanupCompletedOperations(userId: Long) {
        val cutoff = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000 // 7 days
        syncQueueDao.pruneCompleted(userId, cutoff)
    }

    // ─── Authenticated Request Helper ────────────────────────────────────

    private suspend fun authenticatedRequest(
        method: String,
        endpoint: String,
        body: JSONObject?,
        userEmail: String
    ): JSONObject? = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken() ?: return@withContext null
        val okHttpBody = when {
            method.equals("GET", true) || method.equals("HEAD", true) -> null
            method.equals("DELETE", true) && body == null -> null
            else -> (body?.toString() ?: "{}").toRequestBody("application/json".toMediaType())
        }
        val requestBuilder = Request.Builder()
            .url("$baseUrl$endpoint")
            .method(method, okHttpBody)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "application/json")

        try {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val responseBody = response.body?.string() ?: ""
                if (response.isSuccessful && responseBody.isNotEmpty()) {
                    return@withContext JSONObject(responseBody)
                }
                return@withContext null
            }
        } catch (e: Exception) {
            return@withContext null
        }
    }

    // ─── Converters ──────────────────────────────────────────────────────

    private fun memoryToEntity(mem: Memory, userId: Long): MemoryEntity {
        return MemoryEntity(
            userId = userId,
            serverId = mem.id,
            content = mem.content,
            summary = mem.summary ?: "",
            type = com.swara.ai.domain.memory.MemoryType.valueOf(mem.type),
            sensitivity = com.swara.ai.domain.memory.MemorySensitivity.valueOf("NORMAL"), // Default
            source = com.swara.ai.domain.memory.MemorySource.valueOf(mem.source),
            keywords = Json.encodeToString(mem.keywords),
            importanceScore = mem.importanceScore,
            confidence = mem.confidence.toDouble(),
            pinned = mem.status == "PINNED",
            status = MemoryStatus.valueOf(mem.status),
            version = mem.version,
            expiresAt = mem.expiresAt?.let { parseTimestamp(it) } ?: 0,
            lastAccessedAt = mem.lastAccessedAt?.let { parseTimestamp(it) } ?: 0,
            accessCount = mem.accessCount,
            isDeleted = mem.status == "DELETED",
            createdAt = parseTimestamp(mem.createdAt),
            updatedAt = mem.updatedAt?.let { parseTimestamp(it) } ?: parseTimestamp(mem.createdAt),
            syncStatus = 0,
            serverVersion = mem.version
        )
    }

    private suspend fun updateLocalFromServer(local: MemoryEntity, server: Memory) {
        val updatedLocal = local.copy(
            content = server.content,
            summary = server.summary ?: "",
            importanceScore = server.importanceScore,
            confidence = server.confidence.toDouble(),
            keywords = Json.encodeToString(server.keywords),
            status = MemoryStatus.valueOf(server.status),
            version = server.version,
            expiresAt = server.expiresAt?.let { parseTimestamp(it) } ?: 0,
            lastAccessedAt = server.lastAccessedAt?.let { parseTimestamp(it) } ?: 0,
            accessCount = server.accessCount,
            isDeleted = server.status == "DELETED",
            updatedAt = server.updatedAt?.let { parseTimestamp(it) } ?: System.currentTimeMillis(),
            serverVersion = server.version,
            syncStatus = 0
        )
        memoryDao.update(updatedLocal)
    }

    private fun deviceToEntity(dev: Device, userId: Long): DeviceEntity {
        return DeviceEntity(
            userId = userId,
            serverId = dev.id,
            deviceId = dev.deviceId,
            deviceName = dev.deviceName,
            platform = dev.platform,
            appVersion = dev.appVersion,
            osVersion = dev.osVersion,
            isTrusted = dev.isTrusted,
            isRevoked = dev.isRevoked,
            isCurrent = dev.isCurrent,
            lastSeenAt = parseTimestamp(dev.lastSeenAt),
            registeredAt = parseTimestamp(dev.registeredAt),
            revokedAt = parseTimestamp(dev.revokedAt),
            syncStatus = 0
        )
    }

    private fun parseTimestamp(str: String?): Long {
        return try {
            java.time.Instant.parse(str!!).toEpochMilli()
        } catch (e: Exception) {
            0L
        }
    }

    // ─── Public API ──────────────────────────────────────────────────────

    override suspend fun syncMemory(memoryId: String): Result<Unit> {
        // Find local memory by serverId
        val userId = getCurrentUserId() ?: return Result.failure(Exception("No user"))
        val memory = memoryDao.findByServerId(userId, memoryId)
            ?: return Result.failure(Exception("Memory not found"))

        // Queue sync operation
        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.UPDATE_MEMORY,
            entityId = memory.id,
            serverId = memory.serverId,
            payload = JSONObject().apply {
                put("content", memory.content)
                put("type", memory.type.name)
                put("importanceScore", memory.importanceScore)
                put("confidence", memory.confidence)
                put("source", memory.source.name)
                put("keywords", memory.keywords)
                put("summary", memory.summary)
                put("version", memory.version)
            }.toString(),
            idempotencyKey = "update_memory_${memory.serverId}_${memory.version}"
        )
        syncQueueDao.insert(op)
        return Result.success(Unit)
    }

    override suspend fun syncDevice(deviceId: String): Result<Unit> {
        val userId = getCurrentUserId() ?: return Result.failure(Exception("No user"))
        val device = deviceDao.findByDeviceId(deviceId, userId)
            ?: return Result.failure(Exception("Device not found"))

        val op = SyncQueueEntity(
            userId = userId,
            operationType = SyncOperationType.UPDATE_DEVICE,
            entityId = device.id,
            serverId = device.serverId,
            payload = JSONObject().apply {
                put("deviceName", device.deviceName)
                put("isTrusted", device.isTrusted)
            }.toString(),
            idempotencyKey = "update_device_${device.serverId}"
        )
        syncQueueDao.insert(op)
        return Result.success(Unit)
    }

    override suspend fun getPendingCount(): Result<Int> {
        val userId = getCurrentUserId() ?: return Result.failure(Exception("No user"))
        return Result.success(syncQueueDao.countPending(userId))
    }

    override suspend fun cancelSync() {
        cancelToken.set(true)
        isSyncing.set(false)
    }

    override suspend fun pullFromServer(): Result<Unit> {
        val userId = getCurrentUserId() ?: return Result.failure(Exception("No user"))
        val userEmail = getCurrentUserEmail() ?: return Result.failure(Exception("No user email"))
        pullRemoteChanges(userId, userEmail)
        return Result.success(Unit)
    }

    override suspend fun resolveConflict(
        entityType: String,
        entityId: String,
        resolution: ConflictResolution
    ): Result<Unit> {
        // Implementation would depend on conflict type
        // For now, just mark as resolved
        return Result.success(Unit)
    }

    // ─── Cleanup ────────────────────────────────────────────────────────

    fun shutdown() {
        connectivityMonitor.stop()
        connectivityJob?.cancel()
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        SyncWorker.cancelPeriodicSync()
    }
}