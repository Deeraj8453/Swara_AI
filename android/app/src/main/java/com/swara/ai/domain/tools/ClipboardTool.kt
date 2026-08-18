package com.swara.ai.domain.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClipboardTool @Inject constructor(
    @ApplicationContext private val context: Context
) : SwaraTool {

    override val name = "clipboard"
    override val description = "Copy text to the system clipboard."
    // Writing to clipboard is HIGH risk — it can silently replace user's clipboard content
    override val riskLevel = ToolRiskLevel.HIGH
    override val auditPolicy = AuditPolicy.FULL

    override fun schema(): Map<String, Any> = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "text" to mapOf(
                    "type" to "string",
                    "description" to "The text to copy to the clipboard."
                )
            ),
            "required" to listOf("text")
        )
    )

    override suspend fun execute(args: Map<String, String>): String = withContext(Dispatchers.Main) {
        val text = args["text"] ?: return@withContext "Error: Missing text to copy."
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Swara AI", text)
            clipboard.setPrimaryClip(clip)
            "Successfully copied to clipboard."
        } catch (e: Exception) {
            "Error copying to clipboard: ${e.message}"
        }
    }
}
