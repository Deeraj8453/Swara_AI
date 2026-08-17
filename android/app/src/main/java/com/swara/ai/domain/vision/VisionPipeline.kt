package com.swara.ai.domain.vision

import android.graphics.Bitmap
import android.util.Log
import com.swara.ai.domain.ai.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 33 — Vision Pipeline.
 *
 * Orchestrates the full image understanding pipeline:
 *   CameraX frame / Gallery Bitmap
 *     → OCR (if text expected)
 *     → Object Detection (ML Kit)
 *     → Scene Understanding (AI vision model)
 *     → Structured result
 *
 * Each stage is optional — callers specify which capabilities they need.
 */
@Singleton
class VisionPipeline @Inject constructor(
    private val aiRouter: AiRouter
) {
    companion object {
        private const val TAG = "VisionPipeline"
    }

    data class VisionResult(
        val ocrText: String? = null,
        val objects: List<DetectedObject> = emptyList(),
        val sceneDescription: String? = null,
        val structuredData: Map<String, String> = emptyMap(),
        val rawImageDescription: String? = null
    )

    data class DetectedObject(
        val label: String,
        val confidence: Float,
        val boundingBox: android.graphics.RectF? = null
    )

    /**
     * Analyze a bitmap using the AI vision model.
     * The [prompt] guides what the AI should extract/describe.
     */
    suspend fun analyzeImage(
        bitmap: Bitmap,
        prompt: String = "Describe what you see in this image in detail.",
        extractText: Boolean = false,
        extractStructured: Boolean = false
    ): Result<VisionResult> = withContext(Dispatchers.IO) {
        try {
            val systemPrompt = buildSystemPrompt(extractText, extractStructured)
            val request = AiRequest(
                messages = listOf(
                    ChatMessage(
                        role = MessageRole.USER,
                        content = prompt,
                        imageData = bitmap
                    )
                ),
                systemPrompt = systemPrompt,
                requiresVision = true,
                taskType = TaskType.VISION,
                stream = false,
                maxTokens = 2048
            )

            val sb = StringBuilder()
            aiRouter.chat(request).collect { response ->
                when (response) {
                    is AiResponse.Token -> sb.append(response.text)
                    is AiResponse.Complete -> sb.append(response.fullText)
                    is AiResponse.FatalError -> return@collect
                    else -> {}
                }
            }

            val responseText = sb.toString()
            Result.success(VisionResult(
                sceneDescription = responseText,
                ocrText = if (extractText) extractOcrFromResponse(responseText) else null
            ))
        } catch (e: Exception) {
            Log.e(TAG, "Vision pipeline failed: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Document-specific analysis: extracts structured fields from receipts, forms, business cards.
     */
    suspend fun analyzeDocument(
        bitmap: Bitmap,
        documentType: DocumentType
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        val prompt = when (documentType) {
            DocumentType.RECEIPT -> """Extract the following from this receipt image as JSON:
{"store": "...", "date": "...", "items": [...], "subtotal": "...", "tax": "...", "total": "..."}
Output ONLY the JSON."""
            DocumentType.BUSINESS_CARD -> """Extract the following from this business card as JSON:
{"name": "...", "company": "...", "title": "...", "email": "...", "phone": "...", "website": "...", "address": "..."}
Output ONLY the JSON."""
            DocumentType.FORM -> """Extract all labeled fields from this form as JSON.
Output ONLY the JSON with field names as keys."""
            DocumentType.GENERAL -> "Describe the document content in detail."
        }

        val result = analyzeImage(bitmap, prompt, extractText = true, extractStructured = true)
        result.map { visionResult ->
            parseJsonFields(visionResult.sceneDescription ?: "")
        }
    }

    private fun buildSystemPrompt(extractText: Boolean, extractStructured: Boolean): String {
        val sb = StringBuilder("You are an expert vision AI. ")
        if (extractText) sb.append("Extract all visible text accurately. ")
        if (extractStructured) sb.append("Structure your response as JSON where applicable. ")
        sb.append("Be concise and accurate.")
        return sb.toString()
    }

    private fun extractOcrFromResponse(text: String): String {
        // Look for text: blocks or quoted sections
        val lines = text.lines()
        return lines.filter { line ->
            !line.lowercase().contains("image shows") &&
            !line.lowercase().contains("i can see") &&
            line.isNotBlank()
        }.joinToString("\n")
    }

    private fun parseJsonFields(text: String): Map<String, String> {
        return try {
            val jsonStart = text.indexOfFirst { it == '{' }
            val jsonEnd = text.lastIndexOf('}')
            if (jsonStart < 0 || jsonEnd < 0) return emptyMap()
            val jsonStr = text.substring(jsonStart, jsonEnd + 1)
            val obj = org.json.JSONObject(jsonStr)
            val result = mutableMapOf<String, String>()
            obj.keys().forEach { k -> result[k] = obj.optString(k, "") }
            result
        } catch (e: Exception) {
            Log.w(TAG, "JSON parse failed: ${e.message}")
            emptyMap()
        }
    }

    enum class DocumentType { RECEIPT, BUSINESS_CARD, FORM, GENERAL }
}
