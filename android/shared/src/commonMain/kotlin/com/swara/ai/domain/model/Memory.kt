package com.swara.ai.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class Memory(
    val id: String,
    val type: String,
    val content: String,
    val summary: String? = null,
    val importanceScore: Int,
    val createdAt: String
)
