package com.swara.ai.domain.tools

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ShareTool @Inject constructor(
    @ApplicationContext private val context: Context
) : SwaraTool {

    override val name = "share_text"
    override val description = "Share text using the Android Share Sheet. Use this when the user asks to share a message, link, or generated content."
    // MEDIUM risk — Android Share Sheet gives user control before sending
    override val riskLevel = ToolRiskLevel.MEDIUM
    override val auditPolicy = AuditPolicy.METADATA_ONLY

    override fun schema(): Map<String, Any> = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "text" to mapOf(
                    "type" to "string",
                    "description" to "The text to share."
                )
            ),
            "required" to listOf("text")
        )
    )

    override suspend fun execute(args: Map<String, String>): String = withContext(Dispatchers.Main) {
        val text = args["text"] ?: return@withContext "Error: Missing text to share."
        try {
            val sendIntent: Intent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, text)
                type = "text/plain"
            }
            val shareIntent = Intent.createChooser(sendIntent, null).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(shareIntent)
            "Successfully opened share sheet."
        } catch (e: Exception) {
            "Error sharing text: ${e.message}"
        }
    }
}
