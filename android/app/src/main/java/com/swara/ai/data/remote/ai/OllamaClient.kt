package com.swara.ai.data.remote.ai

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
import javax.inject.Inject
import javax.inject.Named

/**
 * Phase 30 — Ollama local LLM client.
 *
 * Connects to a locally-running Ollama server (default: http://localhost:11434).
 * Useful for:
 *   • Development without API costs
 *   • Privacy-sensitive use cases (all inference on-device or on local network)
 *   • Offline mode fallback
 *
 * Ollama streaming: POST /api/chat with stream=true returns NDJSON.
 */
class OllamaClient @Inject constructor(
    private val httpClient: OkHttpClient,
    @Named("ollama_base_url") private val baseUrl: String
) {
    companion object {
        private const val TAG = "OllamaClient"
        private const val DEFAULT_MODEL = "llama3.2"
    }

    fun chat(request: AiRequest): Flow<AiResponse> = flow {
        val model = request.model ?: DEFAULT_MODEL
        val startMs = System.currentTimeMillis()

        val messages = JSONArray()
        request.systemPrompt?.let {
            messages.put(JSONObject().put("role", "system").put("content", it))
        }
        request.messages.forEach { msg ->
            messages.put(JSONObject()
                .put("role", msg.role.name.lowercase())
                .put("content", msg.content))
        }

        val body = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("stream", true)
            put("options", JSONObject().apply {
                put("temperature", request.temperature)
                put("num_predict", request.maxTokens)
            })
        }

        val httpRequest = Request.Builder()
            .url("$baseUrl/api/chat")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            val response = httpClient.newCall(httpRequest).execute()
            if (!response.isSuccessful) {
                emit(AiResponse.ProviderError(
                    AiProvider.OLLAMA_LOCAL,
                    "Ollama HTTP ${response.code}. Is Ollama running at $baseUrl?"
                ))
                return@flow
            }

            val fullText = StringBuilder()
            response.body!!.source().use { source ->
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (line.isBlank()) continue
                    try {
                        val json = JSONObject(line)
                        val content = json.optJSONObject("message")?.optString("content", "") ?: ""
                        if (content.isNotEmpty()) {
                            fullText.append(content)
                            emit(AiResponse.Token(content))
                        }
                        if (json.optBoolean("done")) break
                    } catch (e: Exception) {
                        Log.w(TAG, "Parse error: ${e.message}")
                    }
                }
            }

            emit(AiResponse.Complete(
                fullText = fullText.toString(),
                provider = AiProvider.OLLAMA_LOCAL,
                model = model,
                latencyMs = System.currentTimeMillis() - startMs
            ))
        } catch (e: Exception) {
            Log.w(TAG, "Ollama connection failed: ${e.message}")
            emit(AiResponse.ProviderError(
                AiProvider.OLLAMA_LOCAL,
                "Cannot connect to Ollama at $baseUrl: ${e.message}",
                retryable = false
            ))
        }
    }.flowOn(Dispatchers.IO)
}
