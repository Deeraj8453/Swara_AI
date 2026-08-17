package com.swara.ai.domain.usecase

import com.swara.ai.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginUseCaseTest {

    private val fakeAuthRepository = object : AuthRepository {
        override suspend fun login(email: String, password: String): Result<String> {
            return Result.success("token")
        }
        override fun getAuthToken(): Flow<String?> = flowOf(null)
        override suspend fun logout() {}
    }

    private val loginUseCase = LoginUseCase(fakeAuthRepository)

    @Test
    fun `login with empty email returns failure`() = runBlocking {
        val result = loginUseCase("", "password")
        assertTrue(result.isFailure)
    }

    @Test
    fun `login with valid credentials returns success`() = runBlocking {
        val result = loginUseCase("test@test.com", "password")
        assertTrue(result.isSuccess)
    }
}
