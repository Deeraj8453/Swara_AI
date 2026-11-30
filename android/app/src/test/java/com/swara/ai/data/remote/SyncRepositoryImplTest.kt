package com.swara.ai.data.remote

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.swara.ai.data.local.*
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.DeviceRepository
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.SyncState
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SyncRepositoryImplTest {

    private lateinit var db: SwaraDatabase
    private lateinit var mockMemoryRepo: MemoryRepository
    private lateinit var mockDeviceRepo: DeviceRepository
    private lateinit var mockAuthRepo: AuthRepository
    private lateinit var mockUserStore: UserStore
    private lateinit var mockTokenStore: TokenStore
    private lateinit var syncRepo: SyncRepositoryImpl
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directExecutor = Executor { it.run() }
        db = Room.inMemoryDatabaseBuilder(context, SwaraDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()

        mockMemoryRepo = mock(MemoryRepository::class.java)
        mockDeviceRepo = mock(DeviceRepository::class.java)
        mockAuthRepo = mock(AuthRepository::class.java)
        mockUserStore = mock(UserStore::class.java)
        mockTokenStore = mock(TokenStore::class.java)

        runBlocking {
            `when`(mockUserStore.getUserId()).thenReturn(1L)
            `when`(mockUserStore.getUserEmail()).thenReturn("test@example.com")
            `when`(mockTokenStore.hasTokens()).thenReturn(true)
            `when`(mockTokenStore.getAccessToken()).thenReturn("test-token")
        }

        syncRepo = SyncRepositoryImpl(
            context = context,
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
            httpClient = OkHttpClient()
        )
    }

    @After
    fun tearDown() {
        if (::syncRepo.isInitialized) syncRepo.shutdown()
        testDispatcher.scheduler.advanceUntilIdle()
        if (::db.isInitialized) db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `syncMemory queues operation`() = runTest(testDispatcher) {
        db.memoryDao().insert(
            MemoryEntity(
                userId = 1L,
                serverId = "test-memory-id",
                content = "Sample",
                summary = "",
                type = com.swara.ai.domain.memory.MemoryType.SEMANTIC,
                sensitivity = com.swara.ai.domain.memory.MemorySensitivity.NORMAL,
                source = com.swara.ai.domain.memory.MemorySource.USER_STATED,
                keywords = "[]",
                importanceScore = 5,
                confidence = 1.0,
                pinned = false,
                status = MemoryStatus.ACTIVE,
                version = 1,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        val result = syncRepo.syncMemory("test-memory-id")
        assertTrue(result.isSuccess)

        val pending = db.syncQueueDao().getPending(1L).first()
        assertEquals(1, pending.size)
        assertEquals(SyncOperationType.UPDATE_MEMORY, pending.first().operationType)
    }

    @Test
    fun `getPendingCount returns queued count`() = runTest(testDispatcher) {
        db.syncQueueDao().insert(
            SyncQueueEntity(
                userId = 1L,
                operationType = SyncOperationType.CREATE_MEMORY,
                entityId = 1,
                idempotencyKey = "key1"
            )
        )
        db.syncQueueDao().insert(
            SyncQueueEntity(
                userId = 1L,
                operationType = SyncOperationType.UPDATE_MEMORY,
                entityId = 2,
                idempotencyKey = "key2"
            )
        )

        val result = syncRepo.getPendingCount()
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrNull())
    }

    @Test
    fun `syncState flow emits initial idle state`() = runTest(testDispatcher) {
        val state = syncRepo.syncState.first()
        assertTrue(state is SyncState.Idle)
    }
}
