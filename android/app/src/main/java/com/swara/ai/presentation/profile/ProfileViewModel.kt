package com.swara.ai.presentation.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.data.local.UserStore
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.BackendHealth
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.UserProfileDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val fullName: String = "",
    val email: String = "",
    val preferredLanguage: String = "en-US",
    val timezone: String = "Asia/Kolkata",
    val health: BackendHealth? = null,
    val statusMessage: String? = null,
    val isLoading: Boolean = false,
    val loggedOut: Boolean = false
)

class ProfileViewModel(
    private val authRepository: AuthRepository,
    private val memoryRepository: MemoryRepository,
    private val userStore: UserStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        loadProfile()
    }

    fun loadProfile() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    fullName = userStore.getUserName().orEmpty(),
                    email = userStore.getUserEmail().orEmpty(),
                    preferredLanguage = userStore.getPreferredLanguage(),
                    timezone = userStore.getTimezone()
                )
            }
            val health = authRepository.checkHealth().getOrNull()
            val me: UserProfileDto? = authRepository.fetchCurrentUser().getOrNull()
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    health = health,
                    fullName = me?.fullName ?: state.fullName,
                    email = me?.email ?: state.email,
                    preferredLanguage = me?.preferredLanguage ?: state.preferredLanguage,
                    timezone = me?.timezone ?: state.timezone
                )
            }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            val res = memoryRepository.deleteAllMemories(hardDelete = false)
            _uiState.update {
                it.copy(
                    statusMessage = if (res.isSuccess) "All personal memories cleared." else "Could not clear memories."
                )
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
            _uiState.update { it.copy(loggedOut = true) }
        }
    }

    fun deleteAccount() {
        viewModelScope.launch {
            val res = authRepository.deleteAccount()
            if (res.isSuccess) {
                _uiState.update { it.copy(loggedOut = true) }
            } else {
                _uiState.update { it.copy(statusMessage = res.exceptionOrNull()?.message ?: "Account deletion failed") }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
