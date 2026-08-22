package com.swara.ai.domain.memory

import android.util.Base64
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Phase 55 — The Knowledge Vault (RAG)
 * 
 * High-performance cosine similarity implementation for in-memory vector search.
 */
object CosineSimilarity {

    /**
     * Calculates the cosine similarity between two vectors.
     * Returns a score between -1.0 and 1.0, where 1.0 is identical.
     */
    fun compute(v1: FloatArray, v2: FloatArray): Float {
        if (v1.size != v2.size) return 0f

        var dotProduct = 0f
        var normA = 0f
        var normB = 0f

        for (i in v1.indices) {
            val a = v1[i]
            val b = v2[i]
            dotProduct += a * b
            normA += a * a
            normB += b * b
        }

        if (normA == 0f || normB == 0f) return 0f
        return dotProduct / (sqrt(normA) * sqrt(normB))
    }

    /**
     * Encodes a FloatArray into a Base64 string for database storage.
     */
    fun encodeToBase64(array: FloatArray): String {
        val byteBuffer = ByteBuffer.allocate(array.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        array.forEach { byteBuffer.putFloat(it) }
        return Base64.encodeToString(byteBuffer.array(), Base64.NO_WRAP)
    }

    /**
     * Decodes a Base64 string back into a FloatArray.
     */
    fun decodeFromBase64(base64: String): FloatArray? {
        if (base64.isBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            val byteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val floatArray = FloatArray(bytes.size / 4)
            byteBuffer.asFloatBuffer().get(floatArray)
            floatArray
        } catch (e: Exception) {
            null
        }
    }
}
