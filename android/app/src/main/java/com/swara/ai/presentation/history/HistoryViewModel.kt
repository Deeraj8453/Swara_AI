package com.swara.ai.presentation.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.repository.ConversationRepository
import com.swara.ai.domain.repository.ConversationSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface HistoryState {
    object Loading : HistoryState
    data class Success(val conversations: List<ConversationSummary>) : HistoryState
    data class Error(val message: String) : HistoryState
}

class HistoryViewModel(
    private val conversationRepository: ConversationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<HistoryState>(HistoryState.Loading)
    val uiState: StateFlow<HistoryState> = _uiState.asStateFlow()

    init {
        loadConversations()
    }

    fun loadConversations() {
        viewModelScope.launch {
            _uiState.value = HistoryState.Loading
            val result = conversationRepository.listConversations()
            if (result.isSuccess) {
                _uiState.value = HistoryState.Success(result.getOrDefault(emptyList()))
            } else {
                _uiState.value = HistoryState.Error(result.exceptionOrNull()?.message ?: "Failed to load conversations")
            }
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            conversationRepository.deleteConversation(id)
            // Reload list after delete
            loadConversations()
        }
    }
}
