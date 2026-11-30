package com.swara.ai.presentation.device

import com.swara.ai.domain.model.Device
import com.swara.ai.domain.repository.DeviceRepository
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
class DeviceViewModelTest {

    private lateinit var mockRepository: DeviceRepository
    private lateinit var viewModel: DeviceViewModel
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() = runTest(testDispatcher) {
        Dispatchers.setMain(testDispatcher)
        mockRepository = mock(DeviceRepository::class.java)
        `when`(mockRepository.getDevices(false)).thenReturn(Result.success(emptyList()))
        viewModel = DeviceViewModel(mockRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadDevices loads and identifies devices`() = runTest(testDispatcher) {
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

        `when`(mockRepository.getDevices(false)).thenReturn(Result.success(devices))

        viewModel.loadDevices()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(2, state.devices.size)
    }

    @Test
    fun `loadDevices handles error`() = runTest(testDispatcher) {
        `when`(mockRepository.getDevices(false)).thenReturn(Result.failure(Exception("Network error")))

        viewModel.loadDevices()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.error)
    }

    @Test
    fun `revokeDevice updates state`() = runTest(testDispatcher) {
        val device = Device(
            id = "1",
            deviceId = "device-1",
            deviceName = "Pixel 8",
            platform = "android",
            isRevoked = false,
            lastSeenAt = "2024-01-15T10:30:00Z",
            registeredAt = "2024-01-10T10:30:00Z"
        )
        `when`(mockRepository.getDevices(false)).thenReturn(Result.success(listOf(device)))
        `when`(mockRepository.revokeDevice("device-1")).thenReturn(Result.success(Unit))

        viewModel.loadDevices()
        viewModel.revokeDevice("device-1")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.devices.size)
        assertTrue(state.devices[0].isRevoked)
    }

    @Test
    fun `updateDevice updates name`() = runTest(testDispatcher) {
        val device = Device(
            id = "1",
            deviceId = "device-1",
            deviceName = "Old Name",
            platform = "android",
            isRevoked = false,
            lastSeenAt = "2024-01-15T10:30:00Z",
            registeredAt = "2024-01-10T10:30:00Z"
        )
        `when`(mockRepository.getDevices(false)).thenReturn(Result.success(listOf(device)))
        `when`(mockRepository.updateDevice("device-1", "New Name", null))
            .thenReturn(Result.success(device.copy(deviceName = "New Name")))

        viewModel.loadDevices()
        viewModel.updateDevice("device-1", deviceName = "New Name")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("New Name", state.devices[0].deviceName)
    }
}
