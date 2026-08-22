package com.swara.ai.domain.tools

interface ToolDispatcher {
    suspend fun processResponse(response: String): String
    suspend fun execute(name: String, args: Map<String, String>): String
}
