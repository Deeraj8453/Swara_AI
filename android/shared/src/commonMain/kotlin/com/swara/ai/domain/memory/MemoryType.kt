package com.swara.ai.domain.memory

import kotlinx.serialization.Serializable

/**
 * MemoryType.kt
 */

@Serializable
enum class MemoryType(
    val displayName: String,
    val defaultRetentionDays: Int,
    val requiresExplicitApproval: Boolean,
    val defaultSensitivity: MemorySensitivity = MemorySensitivity.NORMAL
) {
    WORKING(
        displayName = "Session Context",
        defaultRetentionDays = 1,
        requiresExplicitApproval = false,
        defaultSensitivity = MemorySensitivity.NORMAL
    ),
    EPISODIC(
        displayName = "Past Events",
        defaultRetentionDays = 90,
        requiresExplicitApproval = false,
        defaultSensitivity = MemorySensitivity.NORMAL
    ),
    SEMANTIC(
        displayName = "Factual Knowledge",
        defaultRetentionDays = 365,
        requiresExplicitApproval = false,
        defaultSensitivity = MemorySensitivity.NORMAL
    ),
    PREFERENCE(
        displayName = "Personal Preferences",
        defaultRetentionDays = 365,
        requiresExplicitApproval = false,
        defaultSensitivity = MemorySensitivity.NORMAL
    ),
    TASK(
        displayName = "Tasks & Reminders",
        defaultRetentionDays = 30,
        requiresExplicitApproval = false,
        defaultSensitivity = MemorySensitivity.SENSITIVE
    ),
    PROFILE(
        displayName = "Personal Profile",
        defaultRetentionDays = Int.MAX_VALUE,
        requiresExplicitApproval = true,  // High-impact: name, location, contacts
        defaultSensitivity = MemorySensitivity.SENSITIVE
    ),
    RELATIONSHIP(
        displayName = "Relationships",
        defaultRetentionDays = 365,
        requiresExplicitApproval = true,
        defaultSensitivity = MemorySensitivity.SENSITIVE
    ),
    HEALTH(
        displayName = "Health Information",
        defaultRetentionDays = 365,
        requiresExplicitApproval = true,
        defaultSensitivity = MemorySensitivity.RESTRICTED
    ),
    FINANCIAL(
        displayName = "Financial Information",
        defaultRetentionDays = 365,
        requiresExplicitApproval = true,
        defaultSensitivity = MemorySensitivity.RESTRICTED
    )
}

/**
 * Sensitivity level of a memory entry.
 *
 * This is the core input to [MemoryPrivacyFilter]:
 *   NORMAL     → included in LLM context freely
 *   SENSITIVE  → included only if user has opted in per-session
 *   RESTRICTED → NEVER included in any LLM prompt automatically
 *
 * The user can always query their memories directly by asking
 * "Swara, what do you remember about me?" — this bypasses the filter
 * and shows everything.
 */
@Serializable
enum class MemorySensitivity(val displayLabel: String) {
    /** General, non-sensitive information. Freely shared with the LLM. */
    NORMAL("Normal"),
    /** Personal but not critical. Requires explicit opt-in to include in prompts. */
    SENSITIVE("Sensitive"),
    /** Health, financial, biometric, or legal info. Never auto-included in prompts. */
    RESTRICTED("Restricted — never auto-shared with AI")
}

/**
 * How the memory entry was created.
 */
@Serializable
enum class MemorySource {
    /** The user explicitly stated this fact ("My name is Deeraj"). */
    USER_STATED,
    /** The AI inferred this from context (less reliable, lower confidence). */
    AI_INFERRED,
    /** Imported from a structured source (contacts, calendar, etc.). */
    SYSTEM_IMPORTED
}

/**
 * Status of a memory entry.
 */
@Serializable
enum class MemoryStatus {
    ACTIVE,
    ARCHIVED,
    DELETED,
    SUPERSEDED,
    EXPIRED
}
