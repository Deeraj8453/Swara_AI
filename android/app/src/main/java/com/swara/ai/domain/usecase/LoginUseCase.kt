package com.swara.ai.domain.usecase

import com.swara.ai.domain.repository.AuthRepository
import javax.inject.Inject

class LoginUseCase @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend operator fun invoke(email: String, password: String): Result<String> {
        if (email.isBlank() || password.isBlank()) {
            return Result.failure(Exception("Email or password cannot be empty"))
        }
        return authRepository.login(email, password)
    }
}
