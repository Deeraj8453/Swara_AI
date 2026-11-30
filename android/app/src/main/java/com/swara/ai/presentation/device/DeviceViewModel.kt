package com.swara.ai.presentation.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.model.Device
import com.swara.ai.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DeviceUiState(
    val devices: List<Device> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val currentDeviceId: String? = null
)

class DeviceViewModel(
    private val deviceRepository: DeviceRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeviceUiState())
    val uiState: StateFlow<DeviceUiState> = _uiState.asStateFlow()

    init {
        loadDevices()
    }

    fun loadDevices() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val result = deviceRepository.getDevices()
            result.onSuccess { devices ->
                // Find current device (most recently seen)
                val currentDeviceId = devices.maxByOrNull { it.lastSeenAt?.toLongOrNull() ?: 0L }?.deviceId
                _uiState.value = _uiState.value.copy(isLoading = false, devices = devices, currentDeviceId = currentDeviceId)
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message)
            }
        }
    }

    fun registerDevice(
        deviceId: String,
        deviceName: String? = null,
        platform: String? = null,
        appVersion: String? = null,
        osVersion: String? = null
    ) {
        viewModelScope.launch {
            val result = deviceRepository.registerDevice(deviceId, deviceName, platform, appVersion, osVersion)
            result.onSuccess { device ->
                val state = _uiState.value
                val updated = state.devices.filter { it.deviceId != device.deviceId } + device
                _uiState.value = state.copy(devices = updated, currentDeviceId = device.deviceId)
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(error = "Failed to register device: ${e.message}")
            }
        }
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            val result = deviceRepository.revokeDevice(deviceId)
            result.onSuccess {
                val state = _uiState.value
                _uiState.value = state.copy(devices = state.devices.map { d ->
                    if (d.deviceId == deviceId) d.copy(isRevoked = true) else d
                })
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(error = "Failed to revoke device: ${e.message}")
            }
        }
    }

    fun revokeOtherDevices(currentDeviceId: String) {
        viewModelScope.launch {
            val result = deviceRepository.revokeOtherDevices(currentDeviceId)
            result.onSuccess { count ->
                val state = _uiState.value
                _uiState.value = state.copy(devices = state.devices.map { d ->
                    if (d.deviceId != currentDeviceId) d.copy(isRevoked = true) else d
                })
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(error = "Failed to revoke other devices: ${e.message}")
            }
        }
    }

    fun updateDevice(deviceId: String, deviceName: String? = null, isTrusted: Boolean? = null) {
        viewModelScope.launch {
            val result = deviceRepository.updateDevice(deviceId, deviceName, isTrusted)
            result.onSuccess { device ->
                val state = _uiState.value
                _uiState.value = state.copy(devices = state.devices.map {
                    if (it.deviceId == deviceId) device else it
                })
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(error = "Failed to update device: ${e.message}")
            }
        }
    }
}