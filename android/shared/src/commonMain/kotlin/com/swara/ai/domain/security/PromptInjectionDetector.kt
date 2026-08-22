package com.swara.ai.domain.security

interface PromptInjectionDetector {
    enum class Verdict { SAFE, SUSPICIOUS, BLOCKED }

    data class DetectionResult(
        val verdict: Verdict,
        val score: Int,
        val triggeredPatterns: List<String>,
        val sanitizedInput: String
    )

    fun analyze(input: String): DetectionResult
}
