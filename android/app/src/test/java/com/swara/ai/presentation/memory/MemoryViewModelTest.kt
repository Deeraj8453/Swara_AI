package com.swara.ai.presentation.memory

import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.MemorySearchResult
import com.swara.ai.domain.model.MemoryStats
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*

/**
 * MemoryViewModelTest.kt
 *
 * Unit tests for MemoryViewModel.
 */
class MemoryViewModelTest {

    private lateinit var mockRepository: MemoryRepository
    private lateinit var viewModel: MemoryViewModel
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setup() {
        mockRepository = mock(MemoryRepository::class.java)
        viewModel = MemoryViewModel(mockRepository)
    }

    @Test
    fun `loadMemories loads and updates state`() = testScope.runTest {
        val memories = listOf(
            Memory(id = "1", type = "SEMANTIC", content = "Memory 1", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z"),
            Memory(id = "2", type = "PREFERENCE", content = "Memory 2", importanceScore = 7, createdAt = "2024-01-15T11:30:00Z")
        )
        val searchResult = MemorySearchResult(memories, totalCount = 2, page = 1, pageSize = 50)

        `when`(mockRepository.getMemories(anyInt(), anyInt(), any(), any(), any()))
            .thenReturn(kotlin.Result.success(searchResult))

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
    fun `loadMemories handles error`() = testScope.runTest {
        val error = Exception("Network error")
        `when`(mockRepository.getMemories(anyInt(), anyInt(), any(), any(), any()))
            .thenReturn(kotlin.Result.failure(error))

        viewModel.loadMemories()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.error)
        assertTrue(state.error!!.contains("Network error"))
    }

    @Test
    fun `searchMemories updates state with results`() = testScope.runTest {
        val memories = listOf(
            Memory(id = "1", type = "SEMANTIC", content = "Kotlin is great", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z")
        )

        `when`(mockRepository.searchMemories(anyString(), anyInt(), any(), any()))
            .thenReturn(kotlin.Result.success(memories))

        viewModel.searchMemories("kotlin")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isSearching)
        assertEquals("kotlin", state.searchQuery)
        assertEquals(1, state.memories.size)
        assertEquals("Kotlin is great", state.memories[0].content)
    }

    @Test
    fun `filterByType triggers reload`() = testScope.runTest {
        `when`(mockRepository.getMemories(anyInt(), anyInt(), any(), any(), any()))
            .thenReturn(kotlin.Result.success(MemorySearchResult(emptyList(), 0, 1, 50)))

        viewModel.filterByType("PREFERENCE")
        advanceUntilIdle()

        verify(mockRepository).getMemories(
            eq(50), eq(1), eq("PREFERENCE"), any(), any()
        )
    }

    @Test
    fun `deleteMemory removes from list on success`() = testScope.runTest {
        val memory = Memory(id = "1", type = "SEMANTIC", content = "Test", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z")
        
        // Set initial state with memory
        viewModel.uiState.update { it.copy(memories = listOf(memory), totalCount = 1) }

        `when`(mockRepository.deleteMemory("1", false))
            .thenReturn(kotlin.Result.success(Unit))

        viewModel.deleteMemory("1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.memories.isEmpty())
        assertEquals(0, state.totalCount)
    }

    @Test
    fun `deleteMemory shows error on failure`() = testScope.runTest {
        `when`(mockRepository.deleteMemory("1", false))
            .thenReturn(kotlin.Result.failure(Exception("Delete failed")))

        viewModel.deleteMemory("1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.error)
        assertTrue(state.error!!.contains("Failed to delete"))
    }

    @Test
    fun `createMemory adds to list on success`() = testScope.runTest {
        val newMemory = Memory(id = "new-1", type = "PREFERENCE", content = "New memory", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z")

        `when`(mockRepository.createMemory(
            anyString(), anyString(), anyString(), anyString(), anyInt(), anyFloat(), anyList(), any()
        )).thenReturn(kotlin.Result.success(newMemory))

        viewModel.createMemory(
            content = "New memory",
            type = "PREFERENCE"
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.memories.size)
        assertEquals("New memory", state.memories[0].content)
    }

    @Test
    fun `loadMore appends to list`() = testScope.runTest {
        val existingMemory = Memory(id = "1", type = "SEMANTIC", content = "Existing", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z")
        val newMemory = Memory(id = "2", type = "SEMANTIC", content = "New page", importanceScore = 5, createdAt = "2024-01-15T11:30:00Z")

        // Initial load
        `when`(mockRepository.getMemories(50, 1, null, null, null))
            .thenReturn(kotlin.Result.success(MemorySearchResult(listOf(existingMemory), 10, 1, 50)))

        viewModel.loadMemories()
        advanceUntilIdle()

        // Load more
        `when`(mockRepository.getMemories(50, 2, null, null, null))
            .thenReturn(kotlin.Result.success(MemorySearchResult(listOf(newMemory), 10, 2, 50)))

        viewModel.loadMore()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.memories.size)
        assertEquals(2, state.currentPage)
    }

    @Test
    fun `loadStats updates stats state`() = testScope.runTest {
        val stats = MemoryStats(
            totalMemories = 25,
            byType = mapOf("SEMANTIC" to 15, "PREFERENCE" to 10),
            bySensitivity = mapOf("NORMAL" to 20, "SENSITIVE" to 5),
            oldestMemory = "2023-01-01T00:00:00Z",
            newestMemory = "2024-01-15T10:30:00Z"
        )

        `when`(mockRepository.getStats())
            .thenReturn(kotlin.Result.success(stats))

        viewModel.loadStats()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.stats)
        assertEquals(25, state.stats!!.totalMemories)
    }
}