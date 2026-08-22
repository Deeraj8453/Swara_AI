package com.swara.ai.domain.tools

/**
 * Phase 53 — Tool Risk Classification.
 *
 * Every [SwaraTool] declares its [ToolRiskLevel]. This determines:
 *   • Whether user confirmation is required before execution
 *   • Whether an audit log entry is generated
 *   • Whether biometric re-authentication is needed
 *
 * Risk table:
 * ┌──────────────────────────────────────────────────────────────────┐
 * │ Action                      │ Risk Level │ Confirmation Required │
 * ├──────────────────────────────────────────────────────────────────┤
 * │ Answer question             │ LOW        │ Never                 │
 * │ Weather / Wiki / Dictionary │ LOW        │ Never                 │
 * │ Calculator / Converter      │ LOW        │ Never                 │
 * │ Read clipboard              │ LOW        │ Never                 │
 * │ Create note / todo          │ LOW        │ Never                 │
 * │ Set alarm / timer           │ MEDIUM     │ On ambiguity          │
 * │ Open app                    │ MEDIUM     │ Never (reversible)    │
 * │ Delete note / todo          │ MEDIUM     │ Confirm               │
 * │ Share content               │ MEDIUM     │ Preview + confirm      │
 * │ Send SMS                    │ HIGH       │ Always                │
 * │ Send email                  │ HIGH       │ Always                │
 * │ Write to clipboard          │ HIGH       │ Always                │
 * │ Camera / screen capture     │ HIGH       │ Always                │
 * │ Make payment                │ CRITICAL   │ Always + Biometric    │
 * │ Delete files                │ CRITICAL   │ Always + Biometric    │
 * │ Change account security     │ CRITICAL   │ Always + Biometric    │
 * └──────────────────────────────────────────────────────────────────┘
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
