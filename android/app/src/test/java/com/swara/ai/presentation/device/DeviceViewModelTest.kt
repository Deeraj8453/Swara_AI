package com.swara.ai.presentation.device

import com.swara.ai.domain.model.Device
import com.swara.ai.domain.repository.DeviceRepository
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
 * DeviceViewModelTest.kt
 *
 * Unit tests for DeviceViewModel.
 */
class DeviceViewModelTest {

    private lateinit var mockRepository: DeviceRepository
    private lateinit var viewModel: DeviceViewModel
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setup() {
        mockRepository = mock(DeviceRepository::class.java)
        viewModel = DeviceViewModel(mockRepository)
    }

    @Test
    fun `loadDevices loads and identifies current device`() = testScope.runTest {
        val devices = listOf(
            Device(
                id = "1",
                deviceId = "device-1",
                deviceName = "Pixel 8",
                platform = "android",
                isRevoked = false,
                lastSeenAt = "2024-01-15T10:30:00Z",
                registeredAt = "2024-01-10T10:30:00Z"
            ),
            Device(
                id = "2",
                deviceId = "device-2",
                deviceName = "iPhone 15",
                platform = "ios",
                isRevoked = false,
                lastSeenAt = "2024-01-14T10:30:00Z",
                registeredAt = "2024-01-12T10:30:00Z"
            )
        )

        `when`(mockRepository.getDevices(false))
            .thenReturn(kotlin.Result.success(devices))

        viewModel.loadDevices()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(2, state.devices.size)
        assertEquals("device-1", state.currentDeviceId) // Most recent
    }

    @Test
    fun `loadDevices handles error`() = testScope.runTest {
        `when`(mockRepository.getDevices(false))
            .thenReturn(kotlin.Result.failure(Exception("Network error")))

        viewModel.loadDevices()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.error)
    }

    @Test
    fun `registerDevice adds to list`() = testScope.runTest {
        val newDevice = Device(
            id = "new-1",
            deviceId = "device-3",
            deviceName = "New Device",
            platform = "android",
            isRevoked = false,
            lastSeenAt = "2024-01-15T10:30:00Z",
            registeredAt = "2024-01-15T10:30:00Z"
        )

        `when`(mockRepository.registerDevice(
            anyString(), any(), any(), any(), any()
        )).thenReturn(kotlin.Result.success(newDevice))

        viewModel.registerDevice("device-3", "New Device", "android", "1.0", "14")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.devices.size)
        assertEquals("New Device", state.devices[0].deviceName)
        assertEquals("device-3", state.currentDeviceId)
    }

    @Test
    fun `revokeDevice updates state`() = testScope.runTest {
        val device = Device(
            id = "1",
            deviceId = "device-1",
            deviceName = "Pixel 8",
            platform = "android",
            isRevoked = false,
            lastSeenAt = "2024-01-15T10:30:00Z",
            registeredAt = "2024-01-10T10:30:00Z"
        )

        viewModel.uiState.update { it.copy(devices = listOf(device)) }

        `when`(mockRepository.revokeDevice("device-1"))
            .thenReturn(kotlin.Result.success(Unit))

        viewModel.revokeDevice("device-1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.devices.size)
        assertTrue(state.devices[0].isRevoked)
    }

    @Test
    fun `revokeOtherDevices revokes all except current`() = testScope.runTest {
        val devices = listOf(
            Device(id = "1", deviceId = "current", deviceName = "Current", platform = "android", isRevoked = false, lastSeenAt = "2024-01-15T10:30:00Z", registeredAt = "2024-01-10T10:30:00Z"),
            Device(id = "2", deviceId = "other-1", deviceName = "Other 1", platform = "ios", isRevoked = false, lastSeenAt = "2024-01-14T10:30:00Z", registeredAt = "2024-01-12T10:30:00Z"),
            Device(id = "3", deviceId = "other-2", deviceName = "Other 2", platform = "android", isRevoked = false, lastSeenAt = "2024-01-13T10:30:00Z", registeredAt = "2024-01-11T10:30:00Z")
        )

        viewModel.uiState.update { it.copy(devices = devices, currentDeviceId = "current") }

        `when`(mockRepository.revokeOtherDevices("current"))
            .thenReturn(kotlin.Result.success(2))

        viewModel.revokeOtherDevices("current")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.devices.find { it.deviceId == "current" }!!.isRevoked)
        assertTrue(state.devices.find { it.deviceId == "other-1" }!!.isRevoked)
        assertTrue(state.devices.find { it.deviceId == "other-2" }!!.isRevoked)
    }

    @Test
    fun `updateDevice updates name`() = testScope.runTest {
        val device = Device(
            id = "1",
            deviceId = "device-1",
            deviceName = "Old Name",
            platform = "android",
            isRevoked = false,
            lastSeenAt = "2024-01-15T10:30:00Z",
            registeredAt = "2024-01-10T10:30:00Z"
        )

        viewModel.uiState.update { it.copy(devices = listOf(device)) }

        val updatedDevice = device.copy(deviceName = "New Name")
        `when`(mockRepository.updateDevice("device-1", "New Name", null))
            .thenReturn(kotlin.Result.success(updatedDevice))

        viewModel.updateDevice("device-1", deviceName = "New Name")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("New Name", state.devices[0].deviceName)
    }
}