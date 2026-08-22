package com.swara.ai.domain.agent

/**
 * Phase 58 — Persona Engine
 * 
 * Defines how Swara AI should behave, what tone she should use, 
 * and which tools she is allowed to access in this mode.
 */
data class Persona(
    val id: String,
    val name: String,
    val iconEmoji: String,
    val planningInstruction: String,
    val responseInstruction: String,
    val allowedTools: List<String>
)
