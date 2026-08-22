package com.swara.ai.domain.agent

/**
 * Persona.kt
 */
data class Persona(
    val id: String,
    val name: String,
    val iconEmoji: String,
    val planningInstruction: String,
    val responseInstruction: String,
    val allowedTools: List<String>
)
