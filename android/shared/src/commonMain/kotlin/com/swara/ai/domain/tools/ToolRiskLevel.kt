package com.swara.ai.domain.tools

/**
 * ToolRiskLevel.kt
 */
enum class ToolRiskLevel(
    val requiresConfirmation: Boolean,
    val requiresBiometric: Boolean,
    val requiresAuditLog: Boolean,
    val displayLabel: String
) {
    /** Read-only, non-destructive, no side-effects. */
    LOW(
        requiresConfirmation = false,
        requiresBiometric = false,
        requiresAuditLog = false,
        displayLabel = "🟢 Low Risk"
    ),

    /** Has side-effects but easily reversible. Ask for confirmation on ambiguous inputs. */
    MEDIUM(
        requiresConfirmation = true,
        requiresBiometric = false,
        requiresAuditLog = true,
        displayLabel = "🟡 Medium Risk"
    ),

    /** Irreversible or privacy-sensitive. Always requires explicit user confirmation. */
    HIGH(
        requiresConfirmation = true,
        requiresBiometric = false,
        requiresAuditLog = true,
        displayLabel = "🟠 High Risk"
    ),

    /** Financial, destructive, or security-critical. Requires confirmation + biometric. */
    CRITICAL(
        requiresConfirmation = true,
        requiresBiometric = true,
        requiresAuditLog = true,
        displayLabel = "🔴 Critical Risk"
    )
}

/**
 * Audit policy for each tool execution.
 */
enum class AuditPolicy {
    /** No audit entry generated. */
    NONE,

    /** Audit entry with metadata only (no argument values). */
    METADATA_ONLY,

    /** Full audit entry including arguments and result. */
    FULL
}
