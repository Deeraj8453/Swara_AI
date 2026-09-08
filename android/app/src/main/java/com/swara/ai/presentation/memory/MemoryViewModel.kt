package com.swara.ai.presentation.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.MemorySearchResult
import com.swara.ai.domain.model.MemoryStats
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MemoryUiState(
    val memories: List<Memory> = emptyList(),
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val searchQuery: String = "",
    val selectedTypeFilter: String? = null,
    val selectedStatusFilter: String? = null,
    val selectedSensitivityFilter: String? = null,
    val currentPage: Int = 1,
    val totalCount: Int = 0,
    val hasMorePages: Boolean = false,
    val error: String? = null,
    val stats: MemoryStats? = null,
    val showDeleted: Boolean = false
)

sealed interface MemoryAction {
    data class LoadMemories(val page: Int = 1, val append: Boolean = false) : MemoryAction
    data class SearchMemories(val query: String) : MemoryAction
    data class FilterByType(val type: String?) : MemoryAction
    data class FilterByStatus(val status: String?) : MemoryAction
    data class FilterBySensitivity(val sensitivity: String?) : MemoryAction
    data class ToggleShowDeleted(val show: Boolean) : MemoryAction
    object Refresh : MemoryAction
    object LoadStats : MemoryAction
}

class MemoryViewModel(
    private val memoryRepository: MemoryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MemoryUiState())
    val uiState: StateFlow<MemoryUiState> = _uiState.asStateFlow()

    // Derived state
    val filteredMemories: StateFlow<List<Memory>> = combine(
        uiState.map { it.memories },
        uiState.map { it.searchQuery }
    ) { memories, query ->
        if (query.isBlank()) memories
        else memories.filter { it.content.lowercase().contains(query.lowercase()) }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), emptyList())

    val availableTypes: StateFlow<List<String>> = uiState.map { state ->
        state.memories.map { it.type }.distinct().sorted()
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        loadMemories()
        loadStats()
    }

    // Public API
    fun loadMemories(page: Int = 1, append: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, currentPage = page) }
            val result = memoryRepository.getMemories(
                limit = 50,
                page = page,
                type = _uiState.value.selectedTypeFilter,
                status = _uiState.value.selectedStatusFilter,
                sensitivity = _uiState.value.selectedSensitivityFilter
            )
            result.onSuccess { searchResult ->
                val newMemories = if (append) {
                    _uiState.value.memories + searchResult.memories
                } else {
                    searchResult.memories
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        memories = newMemories,
                        currentPage = searchResult.page,
                        totalCount = searchResult.totalCount,
                        hasMorePages = searchResult.page * searchResult.pageSize < searchResult.totalCount
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun searchMemories(query: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, searchQuery = query, error = null) }
            val result = memoryRepository.searchMemories(query = query, limit = 20)
            result.onSuccess { memories ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        memories = memories,
                        totalCount = memories.size,
                        hasMorePages = false
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(isSearching = false, error = e.message) }
            }
        }
    }

    fun filterByType(type: String?) {
        _uiState.update { it.copy(selectedTypeFilter = type, currentPage = 1) }
        loadMemories()
    }

    fun filterByStatus(status: String?) {
        _uiState.update { it.copy(selectedStatusFilter = status, currentPage = 1) }
        loadMemories()
    }

    fun filterBySensitivity(sensitivity: String?) {
        _uiState.update { it.copy(selectedSensitivityFilter = sensitivity, currentPage = 1) }
        loadMemories()
    }

    fun toggleShowDeleted(show: Boolean) {
        _uiState.update { it.copy(showDeleted = show, currentPage = 1) }
        loadMemories()
    }

    fun refresh() {
        loadMemories()
        loadStats()
    }

    fun loadMore() {
        if (!_uiState.value.isLoading && _uiState.value.hasMorePages) {
            loadMemories(page = _uiState.value.currentPage + 1, append = true)
        }
    }

    fun createMemory(
        content: String,
        type: String = "SEMANTIC",
        sensitivity: String = "NORMAL",
        source: String = "USER_STATED",
        importanceScore: Int = 5,
        confidence: Float = 1.0f,
        keywords: List<String> = emptyList(),
        expiresAt: String? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(error = null) }
            val result = memoryRepository.createMemory(
                content = content,
                type = type,
                sensitivity = sensitivity,
                source = source,
                importanceScore = importanceScore,
                confidence = confidence,
                keywords = keywords,
                expiresAt = expiresAt
            )
            result.onSuccess { memory ->
                _uiState.update { state ->
                    state.copy(memories = listOf(memory) + state.memories, totalCount = state.totalCount + 1)
                }
            }.onFailure { e ->
                _uiState.update { it.copy(error = "Failed to create memory: ${e.message}") }
            }
        }
    }

    fun updateMemory(
        id: String,
        content: String? = null,
        summary: String? = null,
        importanceScore: Int? = null,
        confidence: Float? = null,
        keywords: List<String>? = null,
        expiresAt: String? = null,
        version: Int
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(error = null) }
            val result = memoryRepository.updateMemory(
                id = id,
                content = content,
                summary = summary,
                importanceScore = importanceScore,
                confidence = confidence,
                keywords = keywords,
                expiresAt = expiresAt,
                version = version
            )
            result.onSuccess { memory ->
                _uiState.update { state ->
                    state.copy(
                        memories = state.memories.map { if (it.id == id) memory else it }
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(error = "Failed to update memory: ${e.message}") }
            }
        }
    }

    fun deleteMemory(id: String, hardDelete: Boolean = false) {
        viewModelScope.launch {
            val result = memoryRepository.deleteMemory(id, hardDelete)
            if (result.isSuccess) {
                _uiState.update { state ->
                    state.copy(memories = state.memories.filter { it.id != id }, totalCount = state.totalCount - 1)
                }
            } else {
                _uiState.update { it.copy(error = "Failed to delete memory") }
            }
        }
    }

    fun restoreMemory(id: String) {
        viewModelScope.launch {
            val result = memoryRepository.restoreMemory(id)
            result.onSuccess { memory ->
                _uiState.update { state ->
                    state.copy(memories = listOf(memory) + state.memories.filter { it.id != id }, totalCount = state.totalCount + 1)
                }
            }.onFailure { e ->
                _uiState.update { it.copy(error = "Failed to restore memory: ${e.message}") }
            }
        }
    }

    fun deleteAllMemories(hardDelete: Boolean = false) {
        viewModelScope.launch {
            val result = memoryRepository.deleteAllMemories(hardDelete)
            if (result.isSuccess) {
                _uiState.update { it.copy(memories = emptyList(), totalCount = 0) }
            } else {
                _uiState.update { it.copy(error = "Failed to delete all memories") }
            }
        }
    }

    fun loadStats() {
        viewModelScope.launch {
            val result = memoryRepository.getStats()
            result.onSuccess { stats ->
                _uiState.update { it.copy(stats = stats) }
            }.onFailure { e ->
                // Stats loading failure is non-critical
            }
        }
    }
}