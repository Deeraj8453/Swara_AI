package com.swara.ai.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.swara.ai.domain.repository.SyncRepository
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LocalMemoryRepositoryImplTest.kt
 * Unit tests for LocalMemoryRepository against an in-memory Room DB.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class LocalMemoryRepositoryImplTest {

    private lateinit var db: SwaraDatabase
    private lateinit var mockSyncRepo: SyncRepository
    private lateinit var mockUserStore: UserStore
    private lateinit var repo: LocalMemoryRepository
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

        mockSyncRepo = mock(SyncRepository::class.java)
        mockUserStore = mock(UserStore::class.java)

        runBlocking {
            `when`(mockUserStore.getUserId()).thenReturn(1L)
            `when`(mockSyncRepo.syncMemory(anyString())).thenReturn(Result.success(Unit))
        }

        repo = LocalMemoryRepository(
            memoryDao = db.memoryDao(),
            syncQueueDao = db.syncQueueDao(),
            syncRepository = mockSyncRepo,
            userStore = mockUserStore
        )
    }

    @After
    fun tearDown() {
        testDispatcher.scheduler.advanceUntilIdle()
        if (::db.isInitialized) db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `createMemory inserts locally and queues sync`() = runTest(testDispatcher) {
        val result = repo.createMemory(
            content = "Test memory",
            type = "SEMANTIC",
            sensitivity = "NORMAL",
            source = "USER_STATED",
            importanceScore = 5,
            confidence = 1.0f,
            keywords = listOf("test"),
            expiresAt = null
        )

        assertTrue(result.isSuccess)
        val memory = result.getOrNull()
        assertNotNull(memory)
        assertEquals("Test memory", memory?.content)
        assertEquals("SEMANTIC", memory?.type)
        verify(mockSyncRepo).syncMemory(anyString())
    }

    @Test
    fun `updateMemory increments version and queues sync`() = runTest(testDispatcher) {
        val createResult = repo.createMemory(
            content = "Original content",
            type = "SEMANTIC",
            sensitivity = "NORMAL",
            source = "USER_STATED",
            importanceScore = 5,
            confidence = 1.0f,
            keywords = emptyList(),
            expiresAt = null
        )
        assertTrue(createResult.isSuccess)
        val created = createResult.getOrNull()!!

        val updateResult = repo.updateMemory(
            id = created.id,
            content = "Updated content",
            version = 1
        )

        assertTrue(updateResult.isSuccess)
        val updated = updateResult.getOrNull()!!
        assertEquals("Updated content", updated.content)
        assertEquals(2, updated.version)
        verify(mockSyncRepo, times(2)).syncMemory(anyString())
    }

    @Test
    fun `updateMemory with stale version fails`() = runTest(testDispatcher) {
        val createResult = repo.createMemory(
            content = "Original",
            type = "SEMANTIC",
            sensitivity = "NORMAL",
            source = "USER_STATED",
            importanceScore = 5,
            confidence = 1.0f,
            keywords = emptyList(),
            expiresAt = null
        )
        assertTrue(createResult.isSuccess)
        val created = createResult.getOrNull()!!

        val updateResult = repo.updateMemory(
            id = created.id,
            content = "Updated",
            version = 999
        )

        assertFalse(updateResult.isSuccess)
        assertTrue(updateResult.exceptionOrNull()?.message?.contains("Version conflict") == true)
    }

    @Test
    fun `deleteMemory soft deletes and queues sync`() = runTest(testDispatcher) {
        val createResult = repo.createMemory(
            content = "To be deleted",
            type = "SEMANTIC",
            sensitivity = "NORMAL",
            source = "USER_STATED",
            importanceScore = 5,
            confidence = 1.0f,
            keywords = emptyList(),
            expiresAt = null
        )
        assertTrue(createResult.isSuccess)
        val serverId = createResult.getOrNull()!!.id

        val deleteResult = repo.deleteMemory(serverId, hardDelete = false)
        assertTrue(deleteResult.isSuccess)
        verify(mockSyncRepo, atLeastOnce()).syncMemory(serverId)
    }
}
