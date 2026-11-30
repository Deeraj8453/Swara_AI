package com.swara.ai.presentation.memory

import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.MemorySearchResult
import com.swara.ai.domain.model.MemoryStats
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryViewModelTest {

    private lateinit var mockRepository: MemoryRepository
    private lateinit var viewModel: MemoryViewModel
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() = runTest(testDispatcher) {
        Dispatchers.setMain(testDispatcher)
        mockRepository = mock(MemoryRepository::class.java)
        `when`(mockRepository.getMemories(anyInt(), anyInt(), any(), any(), any()))
            .thenReturn(Result.success(MemorySearchResult(emptyList(), 0, 1, 50)))
        `when`(mockRepository.getStats())
            .thenReturn(Result.success(MemoryStats(0, emptyMap(), emptyMap(), null, null)))
        viewModel = MemoryViewModel(mockRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadMemories loads and updates state`() = runTest(testDispatcher) {
        val memories = listOf(
            Memory(id = "1", type = "SEMANTIC", content = "Memory 1", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z"),
            Memory(id = "2", type = "PREFERENCE", content = "Memory 2", importanceScore = 7, createdAt = "2024-01-15T11:30:00Z")
        )
        val searchResult = MemorySearchResult(memories, totalCount = 2, page = 1, pageSize = 50)

        `when`(mockRepository.getMemories(anyInt(), anyInt(), any(), any(), any()))
            .thenReturn(Result.success(searchResult))

        viewModel.loadMemories()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(2, state.memories.size)
        assertEquals(2, state.totalCount)
        assertEquals(1, state.currentPage)
        assertFalse(state.hasMorePages)
    }

    @Test
    fun `loadMemories handles error`() = runTest(testDispatcher) {
        `when`(mockRepository.getMemories(anyInt(), anyInt(), any(), any(), any()))
            .thenReturn(Result.failure(Exception("Network error")))

        viewModel.loadMemories()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.error)
        assertTrue(state.error!!.contains("Network error"))
    }

    @Test
    fun `searchMemories updates state with results`() = runTest(testDispatcher) {
        val memories = listOf(
            Memory(id = "1", type = "SEMANTIC", content = "Kotlin is great", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z")
        )

        `when`(mockRepository.searchMemories(anyString(), anyInt(), any(), any()))
            .thenReturn(Result.success(memories))

        viewModel.searchMemories("kotlin")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isSearching)
        assertEquals("kotlin", state.searchQuery)
        assertEquals(1, state.memories.size)
        assertEquals("Kotlin is great", state.memories[0].content)
    }

    @Test
    fun `deleteMemory removes from list on success`() = runTest(testDispatcher) {
        val memory = Memory(id = "1", type = "SEMANTIC", content = "Test", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z")
        `when`(mockRepository.getMemories(anyInt(), anyInt(), any(), any(), any()))
            .thenReturn(Result.success(MemorySearchResult(listOf(memory), 1, 1, 50)))
        `when`(mockRepository.deleteMemory("1", false))
            .thenReturn(Result.success(Unit))

        viewModel.loadMemories()
        viewModel.deleteMemory("1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.memories.isEmpty())
        assertEquals(0, state.totalCount)
    }

    @Test
    fun `loadStats updates stats state`() = runTest(testDispatcher) {
        val stats = MemoryStats(
            totalMemories = 25,
            byType = mapOf("SEMANTIC" to 15, "PREFERENCE" to 10),
            bySensitivity = mapOf("NORMAL" to 20, "SENSITIVE" to 5),
            oldestMemory = "2023-01-01T00:00:00Z",
            newestMemory = "2024-01-15T10:30:00Z"
        )

        `when`(mockRepository.getStats()).thenReturn(Result.success(stats))

        viewModel.loadStats()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.stats)
        assertEquals(25, state.stats!!.totalMemories)
    }
}
