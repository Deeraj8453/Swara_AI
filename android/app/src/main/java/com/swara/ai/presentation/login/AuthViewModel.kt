package com.swara.ai.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.BackendHealth
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AuthState {
    object Idle : AuthState
    object Loading : AuthState
    object Authenticated : AuthState
    data class Error(val message: String) : AuthState
}

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val settingsRepository: SettingsRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthState>(AuthState.Idle)
    val uiState: StateFlow<AuthState> = _uiState.asStateFlow()

    private val _healthState = MutableStateFlow<BackendHealth?>(null)
    val healthState: StateFlow<BackendHealth?> = _healthState.asStateFlow()

    val backendUrl: StateFlow<String> = (settingsRepository?.getBackendBaseUrl()
        ?: kotlinx.coroutines.flow.flowOf("http://10.0.2.2:8000"))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "http://10.0.2.2:8000")

    init {
        checkBackendHealth()
    }

    fun checkBackendHealth() {
        viewModelScope.launch {
            _healthState.value = authRepository.checkHealth().getOrNull()
        }
    }

    fun updateServerUrl(url: String) {
        viewModelScope.launch {
            settingsRepository?.setBackendBaseUrl(url)
            checkBackendHealth()
        }
    }

    fun login(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.value = AuthState.Error("Email and password cannot be empty")
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthState.Loading
            val result = authRepository.login(email.trim(), password)
            if (result.isSuccess) {
                _uiState.value = AuthState.Authenticated
            } else {
                val errorMsg = result.exceptionOrNull()?.message ?: "Unknown login error"
                _uiState.value = AuthState.Error(errorMsg)
            }
        }
    }

    fun register(fullName: String, email: String, password: String, confirmPassword: String) {
        if (fullName.isBlank()) {
            _uiState.value = AuthState.Error("Please enter your full name")
            return
        }
        if (email.isBlank() || !email.contains("@")) {
            _uiState.value = AuthState.Error("Please enter a valid email address")
            return
        }
        if (password.length < 6) {
            _uiState.value = AuthState.Error("Password must be at least 6 characters")
            return
        }
        if (password != confirmPassword) {
            _uiState.value = AuthState.Error("Passwords do not match")
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthState.Loading
            val regResult = authRepository.register(email.trim(), password, fullName.trim())
            if (regResult.isFailure) {
                _uiState.value = AuthState.Error(regResult.exceptionOrNull()?.message ?: "Registration failed")
                return@launch
            }
            val loginResult = authRepository.login(email.trim(), password)
            if (loginResult.isSuccess) {
                _uiState.value = AuthState.Authenticated
            } else {
                _uiState.value = AuthState.Error(loginResult.exceptionOrNull()?.message ?: "Account created; please sign in.")
            }
        }
    }

    fun resetState() {
        _uiState.value = AuthState.Idle
    }
}
