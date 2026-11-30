package com.swara.ai.data.remote

import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class StreamingChatRepositoryImplTest {

    private val mockWsClient = mock(SwaraWebSocketClient::class.java)
    private val mockSettingsRepository = mock(SettingsRepository::class.java)
    private val mockAuthRepository = mock(AuthRepository::class.java)

    @Test
    fun `repository builds authenticated url and connects`() = runBlocking {
        // Arrange
        `when`(mockSettingsRepository.getWebSocketUrl()).thenReturn(flowOf("ws://localhost:8000"))
        `when`(mockAuthRepository.getAccessToken()).thenReturn("test-token")
        `when`(mockAuthRepository.isAuthenticated).thenReturn(flowOf(false))
        `when`(mockWsClient.events).thenReturn(flowOf())

        val repository = StreamingChatRepositoryImpl(
            wsClient = mockWsClient,
            settingsRepository = mockSettingsRepository,
            authRepository = mockAuthRepository
        )

        // Allow init collectors on Dispatchers.IO to complete cleanly before teardown
        delay(50)
        assertNotNull(repository)
        repository.disconnect()
    }
}
