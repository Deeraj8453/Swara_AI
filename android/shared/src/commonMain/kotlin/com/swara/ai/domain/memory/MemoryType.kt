package com.swara.ai.domain.memory

/**
 * Phase 53 — Memory Classification Types.
 *
 * Swara's memory system is structured into distinct types and sensitivity levels.
 * These classifications drive:
 *   • What gets stored automatically vs. requiring user approval
 *   • What gets included in LLM context (via [MemoryPrivacyFilter])
 *   • How long memories are retained
 *   • Whether memories can be inferred by the AI or only explicitly stated
 */

/**
 * Classifies the nature of a memory entry.
 *
 * Examples:
 *   PREFERENCE  → "I prefer dark mode" / "I like Kannada over Hindi"
 *   EPISODIC    → "Last week I went to Bangalore" / "I had a meeting with Rahul"
 *   SEMANTIC    → "The capital of Karnataka is Bengaluru" (factual knowledge)
 *   TASK        → "I have an interview at 10am tomorrow"
 *   PROFILE     → "My name is Deeraj" / "I'm a software engineer"
 *   WORKING     → Short-lived, session-scoped context (cleared after conversation)
 */
enum class MemoryType(
    val displayName: String,
    val defaultRetentionDays: Int,
    val requiresExplicitApproval: Boolean
) {
    WORKING(
        displayName = "Session Context",
        defaultRetentionDays = 1,
        requiresExplicitApproval = false
    ),
    EPISODIC(
        displayName = "Past Events",
        defaultRetentionDays = 90,
        requiresExplicitApproval = false
    ),
    SEMANTIC(
        displayName = "Factual Knowledge",
        defaultRetentionDays = 365,
        requiresExplicitApproval = false
    ),
    PREFERENCE(
        displayName = "Personal Preferences",
        defaultRetentionDays = 365,
        requiresExplicitApproval = false
    ),
    TASK(
        displayName = "Tasks & Reminders",
        defaultRetentionDays = 30,
        requiresExplicitApproval = false
    ),
    PROFILE(
        displayName = "Personal Profile",
        defaultRetentionDays = Int.MAX_VALUE,
        requiresExplicitApproval = true  // High-impact: name, location, contacts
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
enum class MemorySource {
    /** The user explicitly stated this fact ("My name is Deeraj"). */
    USER_STATED,
    /** The AI inferred this from context (less reliable, lower confidence). */
    AI_INFERRED,
    /** Imported from a structured source (contacts, calendar, etc.). */
    SYSTEM_IMPORTED
}
