package com.swara.ai.domain.smarthome

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

// ─────────────────────────────────────────────────────────────────────────────
// Phase 41 — Smart Home domain models & provider interface
// ─────────────────────────────────────────────────────────────────────────────

enum class DeviceType { LIGHT, THERMOSTAT, LOCK, PLUG, CAMERA, SPEAKER, FAN, TV }
enum class DeviceState { ON, OFF, LOCKED, UNLOCKED, UNKNOWN }

data class SmartHomeDevice(
    val id: String,
    val name: String,
    val room: String,
    val type: DeviceType,
    val state: DeviceState,
    val brightness: Int? = null,        // 0–100, lights only
    val temperature: Double? = null,    // Celsius, thermostat only
    val online: Boolean = true
)

data class SmartHomeCommand(
    val deviceId: String,
    val action: String,                 // "turn_on" | "turn_off" | "set_brightness" | "set_temperature"
    val value: String? = null
)

/**
 * Abstract provider interface for a smart home platform.
 *
 * Implementations may connect to Google Home SDK, Matter, or any custom hub.
 * The current [StubSmartHomeProvider] supplies in-memory test data so the
 * rest of the app can be built and tested without real hardware.
 */
interface SmartHomeProvider {
    fun getDevices(): Flow<List<SmartHomeDevice>>
    suspend fun sendCommand(command: SmartHomeCommand): Result<Unit>
    suspend fun refresh()
}

/**
 * Stub implementation — uses in-memory state for development/testing.
 * Replace with a real SDK integration (Google Home, Matter) for production.
 */
@Singleton
class StubSmartHomeProvider @Inject constructor() : SmartHomeProvider {

    private val _devices = MutableStateFlow(
        listOf(
            SmartHomeDevice("dev_001", "Living Room Light", "Living Room", DeviceType.LIGHT, DeviceState.ON, brightness = 80),
            SmartHomeDevice("dev_002", "Bedroom Light", "Bedroom", DeviceType.LIGHT, DeviceState.OFF, brightness = 0),
            SmartHomeDevice("dev_003", "Front Door Lock", "Entrance", DeviceType.LOCK, DeviceState.LOCKED),
            SmartHomeDevice("dev_004", "Living Room Thermostat", "Living Room", DeviceType.THERMOSTAT, DeviceState.ON, temperature = 22.0),
            SmartHomeDevice("dev_005", "Smart Plug (Kitchen)", "Kitchen", DeviceType.PLUG, DeviceState.OFF),
        )
    )

    override fun getDevices(): Flow<List<SmartHomeDevice>> = _devices.asStateFlow()

    override suspend fun sendCommand(command: SmartHomeCommand): Result<Unit> {
        val current = _devices.value.toMutableList()
        val index = current.indexOfFirst { it.id == command.deviceId }
        if (index == -1) return Result.failure(IllegalArgumentException("Device not found: ${command.deviceId}"))

        val device = current[index]
        val updated = when (command.action) {
            "turn_on" -> device.copy(state = if (device.type == DeviceType.LOCK) DeviceState.UNLOCKED else DeviceState.ON)
            "turn_off" -> device.copy(state = if (device.type == DeviceType.LOCK) DeviceState.LOCKED else DeviceState.OFF)
            "set_brightness" -> device.copy(brightness = command.value?.toIntOrNull()?.coerceIn(0, 100))
            "set_temperature" -> device.copy(temperature = command.value?.toDoubleOrNull())
            else -> return Result.failure(UnsupportedOperationException("Unknown action: ${command.action}"))
        }

        current[index] = updated
        _devices.value = current
        return Result.success(Unit)
    }

    override suspend fun refresh() { /* No-op for stub */ }
}
