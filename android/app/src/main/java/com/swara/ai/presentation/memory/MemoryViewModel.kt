package com.swara.ai.presentation.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MemoryUiState(
    val memories: List<Memory> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

class MemoryViewModel(
    private val memoryRepository: MemoryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MemoryUiState())
    val uiState: StateFlow<MemoryUiState> = _uiState.asStateFlow()

    init {
        loadMemories()
    }

    fun loadMemories() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val result = memoryRepository.getMemories()
            result.onSuccess { memories ->
                _uiState.update { it.copy(isLoading = false, memories = memories) }
            }.onFailure { e ->
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            val result = memoryRepository.deleteMemory(id)
            if (result.isSuccess) {
                _uiState.update { state ->
                    state.copy(memories = state.memories.filter { it.id != id })
                }
            } else {
                _uiState.update { it.copy(error = "Failed to delete memory") }
            }
        }
    }

    fun deleteAllMemories() {
        viewModelScope.launch {
            val result = memoryRepository.deleteAllMemories()
            if (result.isSuccess) {
                _uiState.update { it.copy(memories = emptyList()) }
            } else {
                _uiState.update { it.copy(error = "Failed to delete all memories") }
            }
        }
    }
}
