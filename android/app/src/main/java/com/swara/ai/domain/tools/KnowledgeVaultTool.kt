package com.swara.ai.domain.tools

import com.swara.ai.domain.memory.MemoryType
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.flow.firstOrNull

/**
 * Phase 55 — Knowledge Vault (RAG) Tool.
 * 
 * Allows the PlannerAgent to interact with the user's long-term memory via Semantic Search.
 */
class KnowledgeVaultTool (
    private val memoryRepository: MemoryRepository
) : Tool {
    override val name = "knowledge_vault"
    override val description = """
        Use this tool to save facts about the user or search their past memories using semantic search.
        Actions:
        - "search": Provide a 'query' to search for past memories (e.g. "What is my favorite color?").
        - "save": Provide 'content' to remember a new fact (e.g. "My favorite color is blue").
    """.trimIndent()
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "action" to mapOf(
                "type" to "string",
                "enum" to listOf("search", "save"),
                "description" to "The action to perform: 'search' or 'save'"
            ),
            "query" to mapOf(
                "type" to "string",
                "description" to "The search query (required if action is 'search')"
            ),
            "content" to mapOf(
                "type" to "string",
                "description" to "The fact to remember (required if action is 'save')"
            )
        ),
        "required" to listOf("action")
    )
    
    override val riskLevel = ToolRiskLevel.LOW

    override suspend fun execute(args: Map<String, String>): String {
        val action = args["action"] ?: return "Error: Missing 'action' parameter."
        
        return when (action) {
            "search" -> {
                val query = args["query"] ?: return "Error: Missing 'query' parameter for search."
                val results = memoryRepository.searchMemories(query)
                if (results.isEmpty()) {
                    "No relevant memories found."
                } else {
                    val sb = java.lang.StringBuilder("Retrieved memories:\n")
                    results.forEach { sb.append("- ${it.content}\n") }
                    sb.toString()
                }
            }
            "save" -> {
                val content = args["content"] ?: return "Error: Missing 'content' parameter for save."
                memoryRepository.saveMemory(content, MemoryType.SEMANTIC)
                "Successfully saved to Knowledge Vault."
            }
            else -> "Error: Unknown action '$action'."
        }
    }
}
