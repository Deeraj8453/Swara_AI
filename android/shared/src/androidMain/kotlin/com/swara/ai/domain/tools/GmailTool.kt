package com.swara.ai.domain.tools

import com.swara.ai.domain.integration.GoogleWorkspaceIntegration

class GmailTool (
    private val googleIntegration: GoogleWorkspaceIntegration
) : SwaraTool {
    override val name = "gmail_read"
    override val description = """
        Use this SwaraTool to read the user's recent emails from Gmail.
        Requires Google Workspace to be connected.
        Actions:
        - "read_unread": Fetches the subjects and senders of recent unread emails.
    """.trimIndent()
    private val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "action" to mapOf(
                "type" to "string",
                "enum" to listOf("read_unread"),
                "description" to "The action to perform."
            ),
            "max_results" to mapOf(
                "type" to "integer",
                "description" to "Max emails to fetch (default 5)"
            )
        ),
        "required" to listOf("action")
    )
    
    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to parameters
    )

    // Reading emails is highly sensitive. Requires user confirmation per  RiskEngine!
    override val riskLevel = ToolRiskLevel.HIGH

    override suspend fun execute(args: Map<String, String>): String {
        if (!googleIntegration.isAuthenticated()) {
            return "Error: User is not authenticated with Google Workspace. Ask them to connect their account."
        }

        val token = googleIntegration.getValidAccessToken()
            ?: return "Error: Failed to retrieve valid access token."

        val action = args["action"] ?: return "Error: Missing 'action' parameter."
        val maxResults = args["max_results"]?.toIntOrNull() ?: 5

        return when (action) {
            "read_unread" -> {
                // TODO: Perform actual HTTP GET to https://gmail.googleapis.com/gmail/v1/users/me/messages?q=is:unread
                // Parse the response using the 'token' in the Authorization: Bearer header.
                
                """
                    (MOCK DATA - Gmail Integration is stubbed for production without API Keys)
                    Fetched $maxResults unread emails:
                    1. From: "Boss" <boss@company.com> - Subject: "Urgent: Project Deadline"
                    2. From: "Mom" <mom@home.com> - Subject: "Call me when you are free"
                """.trimIndent()
            }
            else -> "Error: Unknown action '$action'."
        }
    }
}
