package com.swara.ai.data.remote

import com.swara.ai.data.local.TokenStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AuthRepositoryImplTest {

    private val mockHttpClient = mock(OkHttpClient::class.java)
    private val mockTokenStore = mock(TokenStore::class.java)
    private val baseUrl = "http://localhost:8000"

    private val authRepository = AuthRepositoryImpl(
        httpClient = mockHttpClient,
        tokenStore = mockTokenStore,
        baseUrl = baseUrl
    )

    private fun mockHttpResponse(code: Int, bodyStr: String) {
        val mockCall = mock(Call::class.java)
        val mockResponse = Response.Builder()
            .request(Request.Builder().url(baseUrl).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("Mock Response")
            .body(bodyStr.toResponseBody("application/json".toMediaType()))
            .build()
            
        `when`(mockCall.execute()).thenReturn(mockResponse)
        `when`(mockHttpClient.newCall(any())).thenReturn(mockCall)
    }

    @Test
    fun `login returns success and saves tokens when HTTP 200`() = runBlocking {
        // Arrange
        mockHttpResponse(200, """{"access_token": "acc123", "refresh_token": "ref456"}""")

        // Act
        val result = authRepository.login("test@test.com", "password")

        // Assert
        assertTrue(result.isSuccess)
        val isAuthenticated = authRepository.isAuthenticated.first()
        assertTrue(isAuthenticated)
    }

    @Test
    fun `login returns failure when HTTP 400`() = runBlocking {
        // Arrange
        mockHttpResponse(400, """{"detail": "Incorrect username or password"}""")

        // Act
        val result = authRepository.login("wrong@test.com", "wrong")

        // Assert
        assertTrue(result.isFailure)
        assertEquals("Incorrect username or password", result.exceptionOrNull()?.message)
    }
}
