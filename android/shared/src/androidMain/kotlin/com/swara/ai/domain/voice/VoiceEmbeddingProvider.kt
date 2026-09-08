package com.swara.ai.domain.voice

import android.content.Context
import android.util.Base64
import android.util.Log
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * VoiceEmbeddingProvider.kt
 *
 * Android implementation for speaker embedding extraction and encryption.
 * Uses deterministic hashing as a PLACEHOLDER - replace with ECAPA-TDNN or similar model.
 * 
 * In production, integrate a TensorFlow Lite speaker embedding model (e.g., ECAPA-TDNN)
 * from a trusted source like SpeechBrain or pyannote.audio converted to TFLite.
 */
class VoiceEmbeddingProvider(private val context: Context) {

    companion object {
        private const val TAG = "VoiceEmbeddingProvider"
        private const val EMBEDDING_SIZE = 192 // ECAPA-TDNN typical output dimension
        private const val AES_KEY_SIZE = 256
        private const val GCM_TAG_LENGTH = 128
        private const val GCM_IV_LENGTH = 96 // 12 bytes
    }

    /**
     * Generate speaker embedding from audio samples.
     * 
     * PLACEHOLDER: Uses deterministic hash-based embedding.
     * Replace with actual TFLite model inference for production.
     */
    fun generateEmbedding(samples: List<ByteArray>): ByteArray {
        if (samples.isEmpty()) {
            throw IllegalArgumentException("No samples provided for embedding generation")
        }

        // Combine all samples
        val totalLength = samples.sumOf { it.size }
        val combined = ByteArray(totalLength)
        var offset = 0
        for (sample in samples) {
            sample.copyInto(combined, offset)
            offset += sample.size
        }

        // Generate deterministic embedding from hash (PLACEHOLDER)
        val embedding = generateDeterministicEmbedding(combined)
        
        Log.d(TAG, "Generated embedding of size ${embedding.size} from ${samples.size} samples")
        return embedding
    }

    /**
     * Generate deterministic embedding for testing/placeholder.
     * In production, replace with TFLite model inference.
     */
    private fun generateDeterministicEmbedding(audioData: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(audioData)
        
        // Expand to target embedding size by repeating hash
        val embedding = ByteArray(EMBEDDING_SIZE)
        var pos = 0
        while (pos < EMBEDDING_SIZE) {
            val remaining = EMBEDDING_SIZE - pos
            val copyLen = minOf(hash.size, remaining)
            System.arraycopy(hash, 0, embedding, pos, copyLen)
            pos += copyLen
        }
        return embedding
    }

    /**
     * Validate audio quality for enrollment/verification.
     */
    fun validateAudioQuality(audioData: ByteArray): AudioQualityMetrics {
        val durationMs = calculateDurationMs(audioData.size)
        val rms = calculateRms(audioData)
        
        val minDuration = 2000L // 2 seconds
        val maxDuration = 10000L // 10 seconds
        val minRms = 100.0f
        val maxRms = 30000.0f

        var isValid = true
        var errorMessage: String? = null

        if (durationMs < minDuration) {
            isValid = false
            errorMessage = "Audio too short: ${durationMs}ms (minimum ${minDuration}ms)"
        } else if (durationMs > maxDuration) {
            isValid = false
            errorMessage = "Audio too long: ${durationMs}ms (maximum ${maxDuration}ms)"
        } else if (rms < minRms) {
            isValid = false
            errorMessage = "Audio too quiet: RMS=$rms (minimum $minRms)"
        } else if (rms > maxRms) {
            isValid = false
            errorMessage = "Audio too loud/clipping: RMS=$rms (maximum $maxRms)"
        }
        return AudioQualityMetrics(
            durationMs = durationMs,
            rms = rms,
            isValid = isValid,
            errorMessage = errorMessage
        )
    }

    /**
     * Encrypt embedding for secure storage using Android Keystore-backed AES-GCM.
     */
    fun encryptEmbedding(embedding: ByteArray, userId: String): ByteArray {
        try {
            // Derive key from user ID using Android Keystore
            val key = getOrCreateEncryptionKey(userId)
            
            // Generate random IV
            val iv = ByteArray(GCM_IV_LENGTH / 8)
            java.security.SecureRandom().nextBytes(iv)
            
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.ENCRYPT_MODE, key, spec)
            
            val encrypted = cipher.doFinal(embedding)
            
            // Prepend IV to encrypted data for storage
            val result = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, result, 0, iv.size)
            System.arraycopy(encrypted, 0, result, iv.size, encrypted.size)
            
            Log.d(TAG, "Encrypted embedding (${embedding.size} -> ${result.size} bytes)")
            return result
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed", e)
            throw RuntimeException("Failed to encrypt embedding", e)
        }
    }

    /**
     * Decrypt embedding from storage.
     */
    fun decryptEmbedding(encryptedData: ByteArray, userId: String): ByteArray {
        try {
            val key = getOrCreateEncryptionKey(userId)
            
            // Extract IV (first 12 bytes)
            val iv = encryptedData.copyOfRange(0, GCM_IV_LENGTH / 8)
            val cipherText = encryptedData.copyOfRange(GCM_IV_LENGTH / 8, encryptedData.size)
            
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            
            val decrypted = cipher.doFinal(cipherText)
            Log.d(TAG, "Decrypted embedding (${encryptedData.size} -> ${decrypted.size} bytes)")
            return decrypted
        } catch (e: Exception) {
            Log.e(TAG, "Decryption failed", e)
            throw RuntimeException("Failed to decrypt embedding", e)
        }
    }

    /**
     * Compare two embeddings using cosine similarity.
     */
    fun compareEmbeddings(emb1: ByteArray, emb2: ByteArray): Float {
        if (emb1.size != emb2.size) {
            Log.w(TAG, "Embedding size mismatch: ${emb1.size} vs ${emb2.size}")
            return 0.0f
        }
        
        // Convert bytes to float arrays (assuming 4-byte floats)
        if (emb1.size % 4 != 0) {
            // Fallback: byte-level similarity for placeholder embeddings
            var matches = 0
            for (i in emb1.indices) {
                if (emb1[i] == emb2[i]) matches++
            }
            return matches.toFloat() / emb1.size
        }
        
        // Proper float cosine similarity
        val floats1 = ByteArray(emb1.size).also { System.arraycopy(emb1, 0, it, 0, emb1.size) }
        val floats2 = ByteArray(emb2.size).also { System.arraycopy(emb2, 0, it, 0, emb2.size) }
        
        var dotProduct = 0.0
        var norm1 = 0.0
        var norm2 = 0.0
        
        for (i in 0 until floats1.size step 4) {
            val f1 = java.nio.ByteBuffer.wrap(floats1, i, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).float
            val f2 = java.nio.ByteBuffer.wrap(floats2, i, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).float
            dotProduct += f1 * f2
            norm1 += f1 * f1
            norm2 += f2 * f2
        }
        
        if (norm1 == 0.0 || norm2 == 0.0) return 0.0f
        return (dotProduct / (Math.sqrt(norm1) * Math.sqrt(norm2))).toFloat()
    }

    // ─── Private Helpers ────────────────────────────────────────────────────

    private fun calculateDurationMs(byteCount: Int): Long {
        // 16-bit PCM = 2 bytes per sample, 16000 samples per second
        return (byteCount / 2.0 / 16000.0 * 1000.0).toLong()
    }

    private fun calculateRms(audioData: ByteArray): Float {
        if (audioData.isEmpty()) return 0.0f
        var sumSquares = 0L
        for (i in 0 until audioData.size step 2) {
            if (i + 1 < audioData.size) {
                val sample = java.nio.ByteBuffer.wrap(audioData, i, 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).short
                sumSquares += (sample.toLong() * sample.toLong())
            }
        }
        val meanSquare = sumSquares.toDouble() / (audioData.size / 2)
        return Math.sqrt(meanSquare).toFloat()
    }

    private fun getOrCreateEncryptionKey(userId: String): SecretKey {
        val alias = "voice_embedding_key_${userId.hashCode().toString().replace("-", "")}"
        
        // Try to get existing key from Keystore
        val keyStore = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            return keyStore.getKey(alias, null) as SecretKey
        }
        
        // Generate new key
        val keyGen = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
        val keyGenSpec = android.security.keystore.KeyGenParameterSpec.Builder(
            alias,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        ).apply {
            setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            setKeySize(AES_KEY_SIZE)
            setUserAuthenticationRequired(false) // For background operations
        }.build()
        keyGen.init(keyGenSpec)
        return keyGen.generateKey()
    }
}