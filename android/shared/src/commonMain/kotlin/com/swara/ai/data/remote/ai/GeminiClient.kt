package com.swara.ai.data.remote.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.swara.ai.domain.ai.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import javax.inject.Named

/**
 * Phase 30 — Google Gemini API client.
 *
 * Uses the Gemini REST API (generateContent + streamGenerateContent).
 * Supports:
 *   • Text and multimodal (inline image parts)
 *   • Streaming via Server-Sent Events
 *   • Function declarations
 *
 * Endpoint pattern:
 *   POST https://generativelanguage.googleapis.com/v1beta/models/{model}:streamGenerateContent
 */
class GeminiClient (
    private val httpClient: OkHttpClient,
    @Named("gemini_api_key") private val apiKey: String
) {
    companion object {
        private const val TAG = "GeminiClient"
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private const val DEFAULT_MODEL = "gemini-2.0-flash"
    }

    fun chat(request: AiRequest): Flow<AiResponse> = flow {
        if (apiKey.isBlank()) {
            emit(AiResponse.ProviderError(AiProvider.GEMINI_FLASH, "Gemini API key not configured"))
            return@flow
        }

        val model = request.model ?: when (request.taskType) {
            TaskType.VISION, TaskType.ANALYSIS -> "gemini-2.0-flash"
            TaskType.CODING, TaskType.MATH      -> "gemini-2.0-flash"
            else                                -> DEFAULT_MODEL
        }

        val startMs = System.currentTimeMillis()
        val contents = buildContents(request)
        val body = JSONObject().apply {
            put("contents", contents)
            request.systemPrompt?.let {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", it)
                )))
            }
            put("generationConfig", JSONObject().apply {
                put("temperature", request.temperature)
                put("maxOutputTokens", request.maxTokens)
            })
            if (request.tools.isNotEmpty()) {
                put("tools", JSONArray().put(JSONObject().put(
                    "functionDeclarations", buildFunctionDeclarations(request.tools)
                )))
            }
        }

        val endpoint = if (request.stream) "streamGenerateContent?alt=sse" else "generateContent"
        val url = "$BASE_URL/$model:$endpoint&key=$apiKey"

        val httpRequest = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val response = httpClient.newCall(httpRequest).execute()
        if (!response.isSuccessful) {
            val errorBody = response.body?.string() ?: "Unknown error"
            emit(AiResponse.ProviderError(AiProvider.GEMINI_FLASH, "HTTP ${response.code}: $errorBody"))
            return@flow
        }

        val fullText = StringBuilder()
        var inputTokens = 0
        var outputTokens = 0

        response.body!!.source().use { source ->
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (line.startsWith("data: ")) {
                    val data = line.removePrefix("data: ").trim()
                    if (data.isEmpty()) continue
                    try {
                        val json = JSONObject(data)
                        val candidates = json.optJSONArray("candidates") ?: continue
                        val content = candidates.getJSONObject(0).optJSONObject("content") ?: continue
                        val parts = content.optJSONArray("parts") ?: continue
                        for (i in 0 until parts.length()) {
                            val part = parts.getJSONObject(i)
                            val text = part.optString("text", "")
                            if (text.isNotEmpty()) {
                                fullText.append(text)
                                emit(AiResponse.Token(text))
                            }
                            // Function call
                            val fnCall = part.optJSONObject("functionCall")
                            if (fnCall != null) {
                                val args = fnCall.optJSONObject("args") ?: JSONObject()
                                val argsMap = mutableMapOf<String, String>()
                                args.keys().forEach { k -> argsMap[k] = args.getString(k) }
                                emit(AiResponse.FunctionCall(
                                    id = System.currentTimeMillis().toString(),
                                    name = fnCall.getString("name"),
                                    arguments = argsMap
                                ))
                            }
                        }
                        // Token usage
                        json.optJSONObject("usageMetadata")?.let { u ->
                            inputTokens = u.optInt("promptTokenCount")
                            outputTokens = u.optInt("candidatesTokenCount")
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Parse error: ${e.message}")
                    }
                }
            }
        }

        emit(AiResponse.Complete(
            fullText = fullText.toString(),
            provider = AiProvider.GEMINI_FLASH,
            model = model,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            latencyMs = System.currentTimeMillis() - startMs
        ))
    }.flowOn(Dispatchers.IO)

    private fun buildContents(request: AiRequest): JSONArray {
        val arr = JSONArray()
        for (msg in request.messages) {
            val role = when (msg.role) {
                MessageRole.USER      -> "user"
                MessageRole.ASSISTANT -> "model"
                MessageRole.TOOL      -> "tool"
                MessageRole.SYSTEM    -> continue   // system handled via systemInstruction
            }
            val parts = JSONArray()
            parts.put(JSONObject().put("text", msg.content))
            if (msg.imageData != null) {
                parts.put(JSONObject()
                    .put("inlineData", JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", bitmapToBase64(msg.imageData))))
            }
            arr.put(JSONObject().put("role", role).put("parts", parts))
        }
        return arr
    }

    private fun buildFunctionDeclarations(tools: List<ToolDefinition>): JSONArray {
        val arr = JSONArray()
        tools.forEach { tool ->
            arr.put(JSONObject()
                .put("name", tool.name)
                .put("description", tool.description)
                .put("parameters", JSONObject(tool.parameters)))
        }
        return arr
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    suspend fun embed(text: String): Result<FloatArray> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(Exception("Gemini API key not configured"))
        }

        val url = "$BASE_URL/text-embedding-004:embedContent?key=$apiKey"
        
        val body = JSONObject().apply {
            put("model", "models/text-embedding-004")
            put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        }

        val httpRequest = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            val response = httpClient.newCall(httpRequest).execute()
            if (!response.isSuccessful) {
                val errorBody = response.body?.string() ?: "Unknown error"
                return@withContext Result.failure(Exception("HTTP ${response.code}: $errorBody"))
            }

            val json = JSONObject(response.body!!.string())
            val values = json.getJSONObject("embedding").getJSONArray("values")
            val floatArray = FloatArray(values.length())
            for (i in 0 until values.length()) {
                floatArray[i] = values.getDouble(i).toFloat()
            }
            Result.success(floatArray)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
