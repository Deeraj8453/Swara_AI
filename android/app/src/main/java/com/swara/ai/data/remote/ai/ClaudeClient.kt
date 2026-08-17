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
import javax.inject.Inject
import javax.inject.Named

/**
 * Phase 30 — Anthropic Claude API client.
 *
 * Uses the Messages API with streaming support.
 * Ref: https://docs.anthropic.com/en/api/messages
 *
 * Supports:
 *   • Multi-turn conversations
 *   • Vision (base64 image sources)
 *   • Tool use
 *   • SSE streaming
 */
class ClaudeClient @Inject constructor(
    private val httpClient: OkHttpClient,
    @Named("anthropic_api_key") private val apiKey: String
) {
    companion object {
        private const val TAG = "ClaudeClient"
        private const val BASE_URL = "https://api.anthropic.com/v1"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val DEFAULT_MODEL = "claude-3-5-haiku-20241022"
    }

    fun chat(request: AiRequest): Flow<AiResponse> = flow {
        if (apiKey.isBlank()) {
            emit(AiResponse.ProviderError(AiProvider.CLAUDE_HAIKU, "Anthropic API key not configured"))
            return@flow
        }

        val model = request.model ?: when (request.taskType) {
            TaskType.CODING, TaskType.ANALYSIS -> "claude-3-5-sonnet-20241022"
            else -> DEFAULT_MODEL
        }

        val startMs = System.currentTimeMillis()
        val body = JSONObject().apply {
            put("model", model)
            put("max_tokens", request.maxTokens)
            put("stream", request.stream)
            request.systemPrompt?.let { put("system", it) }
            put("messages", buildMessages(request))
            if (request.tools.isNotEmpty()) put("tools", buildTools(request.tools))
        }

        val httpRequest = Request.Builder()
            .url("$BASE_URL/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val response = httpClient.newCall(httpRequest).execute()
        if (!response.isSuccessful) {
            emit(AiResponse.ProviderError(
                AiProvider.CLAUDE_HAIKU,
                "HTTP ${response.code}: ${response.body?.string()}"
            ))
            return@flow
        }

        val fullText = StringBuilder()
        var inputTokens = 0
        var outputTokens = 0
        val provider = if (model.contains("sonnet")) AiProvider.CLAUDE_SONNET else AiProvider.CLAUDE_HAIKU

        if (!request.stream) {
            val json = JSONObject(response.body!!.string())
            val text = json.getJSONArray("content").getJSONObject(0).getString("text")
            json.optJSONObject("usage")?.let {
                inputTokens = it.optInt("input_tokens")
                outputTokens = it.optInt("output_tokens")
            }
            emit(AiResponse.Token(text))
            emit(AiResponse.Complete(text, provider, model, inputTokens, outputTokens,
                System.currentTimeMillis() - startMs))
            return@flow
        }

        // SSE streaming
        response.body!!.source().use { source ->
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                when {
                    line.startsWith("data: ") -> {
                        val data = line.removePrefix("data: ").trim()
                        if (data.isEmpty()) continue
                        try {
                            val json = JSONObject(data)
                            when (json.optString("type")) {
                                "content_block_delta" -> {
                                    val delta = json.optJSONObject("delta") ?: continue
                                    val text = delta.optString("text", "")
                                    if (text.isNotEmpty()) {
                                        fullText.append(text)
                                        emit(AiResponse.Token(text))
                                    }
                                    // Tool use delta
                                    if (delta.optString("type") == "input_json_delta") {
                                        fullText.append(delta.optString("partial_json", ""))
                                    }
                                }
                                "message_delta" -> {
                                    json.optJSONObject("usage")?.let { u ->
                                        outputTokens = u.optInt("output_tokens")
                                    }
                                }
                                "message_start" -> {
                                    json.optJSONObject("message")
                                        ?.optJSONObject("usage")?.let { u ->
                                            inputTokens = u.optInt("input_tokens")
                                        }
                                }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Parse error: ${e.message}")
                        }
                    }
                }
            }
        }

        emit(AiResponse.Complete(
            fullText = fullText.toString(),
            provider = provider,
            model = model,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            latencyMs = System.currentTimeMillis() - startMs
        ))
    }.flowOn(Dispatchers.IO)

    private fun buildMessages(request: AiRequest): JSONArray {
        val arr = JSONArray()
        for (msg in request.messages) {
            if (msg.role == MessageRole.SYSTEM) continue // Claude uses top-level system param
            val content: Any = if (msg.imageData != null) {
                JSONArray().apply {
                    put(JSONObject().put("type", "image").put("source", JSONObject()
                        .put("type", "base64")
                        .put("media_type", "image/jpeg")
                        .put("data", bitmapToBase64(msg.imageData))))
                    put(JSONObject().put("type", "text").put("text", msg.content))
                }
            } else {
                msg.content
            }
            arr.put(JSONObject()
                .put("role", msg.role.name.lowercase())
                .put("content", content))
        }
        return arr
    }

    private fun buildTools(tools: List<ToolDefinition>): JSONArray {
        val arr = JSONArray()
        tools.forEach { tool ->
            arr.put(JSONObject()
                .put("name", tool.name)
                .put("description", tool.description)
                .put("input_schema", JSONObject(tool.parameters)))
        }
        return arr
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }
}
