package com.swara.ai.domain.ai

import kotlinx.serialization.Serializable

/**
 * Phase 2 — KMP-compatible AI domain models.
 * Replaces android-specific types with pure Kotlin equivalents.
 */

// ─────────────────────────────────────────────────────────────────────────────
// Serializable Message types (shared via kotlinx.serialization)
// ─────────────────────────────────────────────────────────────────────────────

@Serializable
enum class MessageRole { SYSTEM, USER, ASSISTANT, TOOL }

// ─────────────────────────────────────────────────────────────────────────────
// Request / Response
// ─────────────────────────────────────────────────────────────────────────────

@Serializable
enum class TaskType {
    GENERAL, CODING, VISION, MATH, CREATIVE, ANALYSIS, PLANNING, EMBEDDING
}

@Serializable
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: Map<String, String>  // Simplified for KMP serialization
)
