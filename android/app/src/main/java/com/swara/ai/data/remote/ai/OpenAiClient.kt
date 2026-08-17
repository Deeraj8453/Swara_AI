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
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named

/**
 * Phase 30 — OpenAI API client adapter.
 *
 * Supports:
 *   • Chat completions with streaming (SSE)
 *   • Vision: base64-encoded images in message content array
 *   • Function calling (tools)
 *   • Text embeddings (text-embedding-3-small)
 *
 * Endpoints:
 *   • POST /v1/chat/completions
 *   • POST /v1/embeddings
 */
class OpenAiClient @Inject constructor(
    private val httpClient: OkHttpClient,
    @Named("openai_api_key") private val apiKey: String
) {
    companion object {
        private const val TAG = "OpenAiClient"
        private const val BASE_URL = "https://api.openai.com/v1"
        private const val DEFAULT_MODEL = "gpt-4o-mini"
        private const val EMBED_MODEL = "text-embedding-3-small"
        private const val TIMEOUT_MINUTES = 5L
    }

    fun chat(request: AiRequest): Flow<AiResponse> = flow {
        if (apiKey.isBlank()) {
            emit(AiResponse.ProviderError(AiProvider.OPENAI_GPT4O_MINI, "OpenAI API key not configured"))
            return@flow
        }

        val model = request.model ?: when (request.taskType) {
            TaskType.CODING -> "gpt-4o"
            TaskType.VISION -> "gpt-4o"
            TaskType.MATH   -> "gpt-4o"
            else            -> DEFAULT_MODEL
        }

        val startMs = System.currentTimeMillis()
        val messagesJson = buildMessagesJson(request)
        val body = JSONObject().apply {
            put("model", model)
            put("messages", messagesJson)
            put("temperature", request.temperature)
            put("max_tokens", request.maxTokens)
            put("stream", request.stream)
            if (request.tools.isNotEmpty()) put("tools", buildToolsJson(request.tools))
        }

        val httpRequest = Request.Builder()
            .url("$BASE_URL/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        if (!request.stream) {
            // Non-streaming response
            val response = httpClient.newCall(httpRequest).execute()
            if (!response.isSuccessful) {
                emit(AiResponse.ProviderError(
                    AiProvider.OPENAI_GPT4O_MINI,
                    "HTTP ${response.code}: ${response.body?.string()}"
                ))
                return@flow
            }
            val json = JSONObject(response.body!!.string())
            val text = json.getJSONArray("choices")
                .getJSONObject(0).getJSONObject("message").getString("content")
            val usage = json.optJSONObject("usage")
            emit(AiResponse.Token(text))
            emit(AiResponse.Complete(
                fullText = text,
                provider = AiProvider.OPENAI_GPT4O_MINI,
                model = model,
                inputTokens = usage?.optInt("prompt_tokens") ?: 0,
                outputTokens = usage?.optInt("completion_tokens") ?: 0,
                latencyMs = System.currentTimeMillis() - startMs
            ))
            return@flow
        }

        // SSE streaming
        val latch = CountDownLatch(1)
        val fullText = StringBuilder()
        var inputTokens = 0
        var outputTokens = 0
        var providerError: AiResponse.ProviderError? = null

        val factory = EventSources.createFactory(httpClient)
        factory.newEventSource(httpRequest, object : EventSourceListener() {
            override fun onEvent(source: EventSource, id: String?, type: String?, data: String) {
                if (data == "[DONE]") { latch.countDown(); return }
                try {
                    val json = JSONObject(data)
                    val choices = json.optJSONArray("choices") ?: return
                    if (choices.length() == 0) return
                    val delta = choices.getJSONObject(0).optJSONObject("delta") ?: return

                    // Tool call
                    val toolCalls = delta.optJSONArray("tool_calls")
                    if (toolCalls != null) {
                        val tc = toolCalls.getJSONObject(0)
                        val fn = tc.optJSONObject("function")
                        if (fn != null) {
                            // Accumulate — tool calls arrive fragmented
                            fullText.append(fn.optString("arguments", ""))
                        }
                    }

                    // Text delta
                    val content = delta.optString("content", "")
                    if (content.isNotEmpty()) {
                        fullText.append(content)
                        // NOTE: emitting via channel in SSE callback requires careful threading
                        // For simplicity here we accumulate and emit Complete at the end
                        // Production: use Channel<AiResponse> + produce
                    }

                    // Usage (some models send this in the last chunk)
                    json.optJSONObject("usage")?.let { u ->
                        inputTokens = u.optInt("prompt_tokens")
                        outputTokens = u.optInt("completion_tokens")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "SSE parse error: ${e.message}")
                }
            }

            override fun onFailure(source: EventSource, t: Throwable?, response: okhttp3.Response?) {
                providerError = AiResponse.ProviderError(
                    AiProvider.OPENAI_GPT4O_MINI,
                    t?.message ?: "SSE failure ${response?.code}"
                )
                latch.countDown()
            }

            override fun onClosed(source: EventSource) { latch.countDown() }
        })

        latch.await(TIMEOUT_MINUTES, TimeUnit.MINUTES)

        providerError?.let { emit(it); return@flow }

        val text = fullText.toString()
        // Emit token-by-token for already-collected text (UI gets full text at once for SSE)
        emit(AiResponse.Token(text))
        emit(AiResponse.Complete(
            fullText = text,
            provider = AiProvider.OPENAI_GPT4O_MINI,
            model = model,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            latencyMs = System.currentTimeMillis() - startMs
        ))
    }.flowOn(Dispatchers.IO)

    suspend fun embed(text: String): Result<FloatArray> {
        if (apiKey.isBlank()) return Result.failure(Exception("OpenAI API key not configured"))
        return try {
            val body = JSONObject().apply {
                put("model", EMBED_MODEL)
                put("input", text)
            }
            val request = Request.Builder()
                .url("$BASE_URL/embeddings")
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) return Result.failure(Exception("HTTP ${response.code}"))
            val json = JSONObject(response.body!!.string())
            val embedding = json.getJSONArray("data").getJSONObject(0).getJSONArray("embedding")
            val floats = FloatArray(embedding.length()) { embedding.getDouble(it).toFloat() }
            Result.success(floats)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildMessagesJson(request: AiRequest): JSONArray {
        val arr = JSONArray()
        request.systemPrompt?.let {
            arr.put(JSONObject().put("role", "system").put("content", it))
        }
        for (msg in request.messages) {
            val content: Any = if (msg.imageData != null) {
                JSONArray().apply {
                    put(JSONObject().put("type", "text").put("text", msg.content))
                    put(JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject()
                            .put("url", "data:image/jpeg;base64,${bitmapToBase64(msg.imageData)}")
                            .put("detail", "auto")))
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

    private fun buildToolsJson(tools: List<ToolDefinition>): JSONArray {
        val arr = JSONArray()
        tools.forEach { tool ->
            arr.put(JSONObject()
                .put("type", "function")
                .put("function", JSONObject()
                    .put("name", tool.name)
                    .put("description", tool.description)
                    .put("parameters", JSONObject(tool.parameters))))
        }
        return arr
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }
}
