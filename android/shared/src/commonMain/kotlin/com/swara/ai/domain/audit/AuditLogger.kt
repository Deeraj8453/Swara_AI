package com.swara.ai.domain.audit

import com.swara.ai.domain.tools.ToolRiskLevel

enum class AuditOutcome {
    SUCCESS,    // Tool executed and completed normally
    FAILURE,    // Tool threw an exception
    DENIED,     // User declined confirmation
    BLOCKED,    // Blocked by ToolRiskEngine (e.g., biometric failed, policy block)
    INJECTED    // Input blocked by PromptInjectionDetector
}

interface AuditLogger {
    fun log(
        action: String,
        toolName: String,
        riskLevel: ToolRiskLevel,
        confirmed: Boolean,
        outcome: AuditOutcome,
        failureReason: String? = null,
        injectionScore: Int = 0
    )

    fun logInjectionAttempt(
        rawInput: String,
        injectionScore: Int,
        triggeredPatterns: List<String>
    )
}
