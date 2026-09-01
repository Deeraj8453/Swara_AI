package com.swara.ai.data.remote

import androidx.test.core.app.ApplicationProvider
import com.swara.ai.data.local.*
import com.swara.ai.domain.repository.SyncRepository
import com.swara.ai.domain.repository.SyncState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*

/**
 * SyncRepositoryImplTest.kt
 * Unit tests for SyncRepositoryImpl.
 */
class SyncRepositoryImplTest {

    private lateinit var db: SwaraDatabase
    private lateinit var mockMemoryRepo: com.swara.ai.domain.repository.MemoryRepository
    private lateinit var mockDeviceRepo: com.swara.ai.domain.repository.DeviceRepository
    private lateinit var mockAuthRepo: com.swara.ai.domain.repository.AuthRepository
    private lateinit var mockUserStore: UserStore
    private lateinit var mockTokenStore: TokenStore
    private lateinit var mockHttpClient: okhttp3.OkHttpClient
    private lateinit var syncRepo: SyncRepositoryImpl
    private val testDispatcher = TestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setup() = testScope.runTest {
        val context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SwaraDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        mockMemoryRepo = mock(com.swara.ai.domain.repository.MemoryRepository::class.java)
        mockDeviceRepo = mock(com.swara.ai.domain.repository.DeviceRepository::class.java)
        mockAuthRepo = mock(com.swara.ai.domain.repository.AuthRepository::class.java)
        mockUserStore = mock(UserStore::class.java)
        mockTokenStore = mock(TokenStore::class.java)
        mockHttpClient = okhttp3.OkHttpClient()

        `when`(mockUserStore.getUserId()).thenReturn(1L)
        `when`(mockUserStore.getUserEmail()).thenReturn("test@example.com")
        `when`(mockTokenStore.hasTokens()).thenReturn(true)
        `when`(mockTokenStore.getAccessToken()).thenReturn("test-token")

        syncRepo = SyncRepositoryImpl(
            context = ApplicationProvider.getApplicationContext(),
            memoryDao = db.memoryDao(),
            deviceDao = db.deviceDao(),
            syncQueueDao = db.syncQueueDao(),
            syncMetadataDao = db.syncMetadataDao(),
            memoryRepository = mockMemoryRepo,
            deviceRepository = mockDeviceRepo,
            authRepository = mockAuthRepo,
            baseUrl = "http://10.0.2.2:8000",
            userStore = mockUserStore,
            tokenStore = mockTokenStore,
            httpClient = mockHttpClient
        )
    }

    @Test
    fun `syncMemory queues operation`() = testScope.runTest {
        val result = syncRepo.syncMemory("test-memory-id")
        assertTrue(result.isSuccess)

        // Verify operation was queued
        val pending = db.syncQueueDao.getPending(1L).first()
        assertEquals(1, pending.size)
        val op = pending.first()
        assertEquals(com.swara.ai.data.local.SyncOperationType.UPDATE_MEMORY, op.operationType)
    }

    @Test
    fun `syncDevice queues operation`() = testScope.runTest {
        val result = syncRepo.syncDevice("test-device-id")
        assertTrue(result.isSuccess)

        val pending = db.syncQueueDao.getPending(1L).first()
        assertEquals(1, pending.size)
        val op = pending.first()
        assertEquals(com.swara.ai.data.local.SyncOperationType.UPDATE_DEVICE, op.operationType)
    }

    @Test
    fun `getPendingCount returns queued count`() = testScope.runTest {
        // Queue some operations
        val op1 = SyncQueueEntity(
            userId = 1L,
            operationType = com.swara.ai.data.local.SyncOperationType.CREATE_MEMORY,
            entityId = 1,
            idempotencyKey = "key1"
        )
        val op2 = SyncQueueEntity(
            userId = 1L,
            operationType = com.swara.ai.data.local.SyncOperationType.UPDATE_MEMORY,
            entityId = 2,
            idempotencyKey = "key2"
        )
        db.syncQueueDao.insert(op1)
        db.syncQueueDao.insert(op2)

        val result = syncRepo.getPendingCount()
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrNull())
    }

    @Test
    fun `syncState flow emits initial idle state`() = testScope.runTest {
        val state = syncRepo.syncState.first()
        assertTrue(state is SyncState.Idle)
    }

    @Test
    fun `syncStatus flow provides initial status`() = testScope.runTest {
        val status = syncRepo.getSyncStatus().first()
        assertFalse(status.isSyncing)
        assertTrue(status.isOnline) // Default is online
        assertEquals(0, status.pendingCount)
    }
}