package com.swara.ai.domain.voice

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * TfliteSpeakerEmbeddingProvider.kt
 *
 * Android implementation of SpeakerEmbeddingProvider using TensorFlow Lite.
 * Integrates ECAPA-TDNN or compatible speaker embedding model.
 *
 * MODEL REQUIREMENTS:
 * - Input: 16kHz 16-bit PCM mono audio (variable length, typically 2-10 seconds)
 * - Preprocessing: Log-mel spectrogram or MFCC extraction (handled by model or here)
 * - Output: 192-dim or 512-dim speaker embedding (L2-normalized)
 * - Model format: TensorFlow Lite (.tflite), preferably INT8 quantized
 *
 * RECOMMENDED MODELS:
 * - SpeechBrain ECAPA-TDNN (192-dim): https://huggingface.co/speechbrain/spkrec-ecapa-voxceleb
 * - pyannote.audio embedding models
 * - NVIDIA TitaNet (192-dim)
 * - Google Speaker Embedding (256-dim)
 *
 * INTEGRATION PATH:
 * 1. Convert model to TFLite (FP32 or INT8)
 * 2. Place in android/app/src/main/assets/speaker_embedding.tflite
 * 3. Update MODEL_INPUT_SAMPLE_RATE, MODEL_EMBEDDING_DIM to match model
 * 4. Update preprocessAudio() if model expects different input format
 *
 * CURRENT STATUS: Uses deterministic hash-based embedding as PLACEHOLDER.
 * Replace with actual TFLite inference when model is available.
 */
class TfliteSpeakerEmbeddingProvider(
    private val context: Context,
    private val config: VerificationConfig = VerificationConfig.DEFAULT
) : SpeakerEmbeddingProvider {

    companion object {
        private const val TAG = "TfliteSpeakerEmbedding"
        // Model specifications for ECAPA-TDNN (192-dim)
        const val MODEL_EMBEDDING_DIM = 192
        const val MODEL_INPUT_SAMPLE_RATE = 16000
        const val MODEL_INPUT_CHANNELS = 1
        // Audio preprocessing
        private const val MEL_NUM_BANDS = 80
        private const val MEL_FFT_SIZE = 512
        private const val MEL_HOP_LENGTH = 160  // 10ms at 16kHz
        private const val MEL_WIN_LENGTH = 400  // 25ms at 16kHz
        private const val MEL_FMIN = 0.0
        private const val MEL_FMAX = 8000.0
    }

    private val _providerState = MutableStateFlow<EmbeddingProviderState>(
        EmbeddingProviderState.Loading
    )
    override val providerState: StateFlow<EmbeddingProviderState> = _providerState

    private var interpreter: org.tensorflow.lite.Interpreter? = null
    private var isModelLoaded = false
    private var loadError: String? = null

    init {
        loadModel()
    }

    /** Load TFLite model from assets. */
    private fun loadModel() {
        _providerState.value = EmbeddingProviderState.Loading
        try {
            // Try to load the speaker embedding model
            val assetFd = context.assets.openFd("speaker_embedding.tflite")
            val inputStream = java.io.FileInputStream(assetFd.fileDescriptor)
            val fileChannel = inputStream.channel
            val mappedBuffer = fileChannel.map(
                java.nio.channels.FileChannel.MapMode.READ_ONLY,
                assetFd.startOffset,
                assetFd.declaredLength
            )
            inputStream.close()

            val options = org.tensorflow.lite.Interpreter.Options()
                .setNumThreads(2)
                .setUseNNAPI(true)

            interpreter = org.tensorflow.lite.Interpreter(mappedBuffer, options)
            isModelLoaded = true

            Log.d(TAG, "TFLite speaker embedding model loaded successfully")
            _providerState.value = EmbeddingProviderState.Ready(
                modelVersion = "ecapa-tdnn-192-v1",
                embeddingDimension = MODEL_EMBEDDING_DIM
            )
        } catch (e: Exception) {
            isModelLoaded = false
            loadError = e.message
            Log.w(TAG, "speaker_embedding.tflite not found or invalid; using placeholder. ${e.message}")
            _providerState.value = EmbeddingProviderState.Unavailable(
                "Speaker embedding model not found - using placeholder. " +
                        "Add speaker_embedding.tflite to assets for production."
            )
        }
    }

    override suspend fun generateEmbedding(samples: List<ByteArray>): ByteArray = withContext(Dispatchers.IO) {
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

        // Validate combined audio
        val quality = validateAudioQuality(combined)
        if (!quality.isValid) {
            throw IllegalArgumentException("Combined audio quality check failed: ${quality.errorMessage}")
        }

        if (isModelLoaded && interpreter != null) {
            // Use actual TFLite model
            runTfliteInference(combined)
        } else {
            throw IllegalStateException("Speaker embedding model not available. Security policy requires failing closed.")
        }
    }

    /** Run TFLite inference on preprocessed audio. */
    private fun runTfliteInference(audioData: ByteArray): ByteArray {
        val interpreter = this.interpreter ?: throw IllegalStateException("Interpreter not initialized")

        // Preprocess audio to model input format (log-mel spectrogram)
        val inputTensor = preprocessAudio(audioData)

        // Run inference
        val outputShape = intArrayOf(1, MODEL_EMBEDDING_DIM)
        val outputBuffer = ByteBuffer.allocateDirect(4 * outputShape[1])
            .order(ByteOrder.nativeOrder())

        val inputs = arrayOf<Any>(inputTensor)
        val outputs = mapOf(0 to outputBuffer)

        try {
            interpreter.runForMultipleInputsOutputs(inputs, outputs)
        } catch (e: Exception) {
            Log.e(TAG, "TFLite inference failed", e)
            throw RuntimeException("Speaker embedding inference failed", e)
        }

        // Extract embedding as float array and L2-normalize
        val embedding = FloatArray(MODEL_EMBEDDING_DIM)
        outputBuffer.rewind()
        outputBuffer.asFloatBuffer().get(embedding)

        // L2-normalize
        val norm = Math.sqrt(embedding.map { it * it }.sum().toDouble())
        if (norm > 0) {
            for (i in embedding.indices) {
                embedding[i] = (embedding[i] / norm).toFloat()
            }
        }

        // Convert to byte array (4 bytes per float)
        val result = ByteArray(MODEL_EMBEDDING_DIM * 4)
        val buffer = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)
        for (f in embedding) {
            buffer.putFloat(f)
        }

        Log.d(TAG, "Generated TFLite embedding (${result.size} bytes)")
        return result
    }

    /** Preprocess raw PCM audio to log-mel spectrogram for model input. */
    private fun preprocessAudio(audioData: ByteArray): ByteBuffer {
        // Convert PCM bytes to float samples (-1.0 to 1.0)
        val sampleCount = audioData.size / 2
        val samples = FloatArray(sampleCount)
        for (i in 0 until sampleCount) {
            val sample = java.nio.ByteBuffer.wrap(audioData, i * 2, 2)
                .order(ByteOrder.LITTLE_ENDIAN).short
            samples[i] = sample / 32768.0f
        }

        // Compute log-mel spectrogram
        val melSpectrogram = computeLogMelSpectrogram(samples)

        // Create input tensor [1, num_frames, 80] - batch, time, mel_bands
        val numFrames = melSpectrogram.size
        val inputBuffer = ByteBuffer.allocateDirect(1 * numFrames * MEL_NUM_BANDS * 4).order(ByteOrder.nativeOrder())
        val floatBuffer = inputBuffer.asFloatBuffer()

        // Fill with mel spectrogram data
        for (frame in melSpectrogram) {
            for (band in frame) {
                floatBuffer.put(band)
            }
        }

        Log.d(TAG, "Computed log-mel spectrogram: ${numFrames} frames x ${MEL_NUM_BANDS} bands")
        return inputBuffer
    }

    /**
     * Compute log-mel spectrogram from float audio samples.
     *
     * Implements the standard preprocessing pipeline for ECAPA-TDNN:
     * 1. Frame audio into overlapping windows
     * 2. Apply Hann window
     * 3. Compute FFT power spectrum
     * 4. Apply mel filterbank
     * 5. Take log (with floor for numerical stability)
     *
     * @param samples Float audio samples in range [-1.0, 1.0]
     * @return Array of frames, each containing 80 mel filterbank energies
     */
    private fun computeLogMelSpectrogram(samples: FloatArray): Array<FloatArray> {
        val frameSize = MEL_WIN_LENGTH
        val hopSize = MEL_HOP_LENGTH
        val fftSize = MEL_FFT_SIZE

        val numFrames = maxOf(1, (samples.size - frameSize) / hopSize + 1)
        val result = Array<FloatArray>(numFrames) { FloatArray(MEL_NUM_BANDS) }

        // Precompute Hann window
        val hannWindow = FloatArray(frameSize)
        for (i in 0 until frameSize) {
            hannWindow[i] = (0.5 * (1.0 - cos(2.0 * Math.PI * i / (frameSize - 1)))).toFloat()
        }

        // Precompute mel filterbank
        val melFilterbank = computeMelFilterbank(fftSize)

        // Process each frame
        val fftReal = DoubleArray(fftSize)
        val fftImag = DoubleArray(fftSize)
        val powerSpectrum = DoubleArray(fftSize / 2 + 1)

        for (frameIdx in 0 until numFrames) {
            val start = frameIdx * hopSize

            // Apply window
            for (i in 0 until frameSize) {
                val sampleIdx = start + i
                fftReal[i] = if (sampleIdx < samples.size) {
                    (samples[sampleIdx] * hannWindow[i]).toDouble()
                } else {
                    0.0
                }
                fftImag[i] = 0.0
            }

            // Zero-pad to fftSize
            for (i in frameSize until fftSize) {
                fftReal[i] = 0.0
                fftImag[i] = 0.0
            }

            // Compute FFT (real-valued, using Cooley-Tukey)
            computeFFT(fftReal, fftImag)

            // Compute power spectrum
            for (i in 0 until powerSpectrum.size) {
                powerSpectrum[i] = fftReal[i] * fftReal[i] + fftImag[i] * fftImag[i]
            }

            // Apply mel filterbank
            val melEnergies = FloatArray(MEL_NUM_BANDS)
            for (m in 0 until MEL_NUM_BANDS) {
                var sum = 0.0
                var weightSum = 0.0
                val filter = melFilterbank[m]
                for (k in 0 until powerSpectrum.size) {
                    sum += powerSpectrum[k] * filter[k]
                    weightSum += filter[k]
                }
                melEnergies[m] = if (weightSum > 0) (sum / weightSum).toFloat() else 0f
            }

            // Log with floor
            for (m in 0 until MEL_NUM_BANDS) {
                result[frameIdx][m] = maxOf(melEnergies[m], 1e-10f).let { ln(it) }
            }
        }

        return result
    }

    /**
     * Compute mel filterbank matrix.
     * Returns array of [num_mel_bands][num_fft_bins] weights.
     */
    private fun computeMelFilterbank(fftSize: Int): Array<FloatArray> {
        val numFftBins = fftSize / 2 + 1
        val filterbank = Array<FloatArray>(MEL_NUM_BANDS) { FloatArray(numFftBins) }

        // Convert Hz to mel scale
        val melMin = hzToMel(MEL_FMIN)
        val melMax = hzToMel(MEL_FMAX)

        // Create mel-spaced filter centers
        val melPoints = DoubleArray(MEL_NUM_BANDS + 2)
        for (i in 0..MEL_NUM_BANDS + 1) {
            melPoints[i] = melMin + (melMax - melMin) * i / (MEL_NUM_BANDS + 1)
        }

        // Convert back to Hz, then to FFT bin indices
        val hzPoints = melPoints.map { melToHz(it) }.toDoubleArray()
        val binPoints = hzPoints.map { (it * fftSize / MODEL_INPUT_SAMPLE_RATE).toInt() }.toIntArray()

        // Build triangular filters
        for (m in 1..MEL_NUM_BANDS) {
            val left = binPoints[m - 1]
            val center = binPoints[m]
            val right = binPoints[m + 1]

            for (k in left until center) {
                if (k < numFftBins) {
                    filterbank[m - 1][k] = ((k - left) / (center - left).toDouble()).toFloat()
                }
            }
            for (k in center until right) {
                if (k < numFftBins) {
                    filterbank[m - 1][k] = ((right - k) / (right - center).toDouble()).toFloat()
                }
            }
        }

        return filterbank
    }

    /** Convert Hz to mel scale. */
    private fun hzToMel(hz: Double): Double = 2595.0 * log10(1.0 + hz / 700.0)

    /** Convert mel scale to Hz. */
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

    /**
     * In-place Cooley-Tukey FFT (real-valued input).
     * Assumes input size is power of 2.
     */
    private fun computeFFT(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        if (n == 0) return

        // Bit-reversal permutation
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tempReal = real[i]
                val tempImag = imag[i]
                real[i] = real[j]
                imag[i] = imag[j]
                real[j] = tempReal
                imag[j] = tempImag
            }
        }

        // Cooley-Tukey iterative FFT
        var len = 2
        while (len <= n) {
            val angle = -2.0 * Math.PI / len
            val wlenReal = cos(angle)
            val wlenImag = Math.sin(angle)
            for (i in 0 until n step len) {
                var wReal = 1.0
                var wImag = 0.0
                for (j in 0 until len / 2) {
                    val uIdx = i + j
                    val vIdx = i + j + len / 2

                    val uReal = real[uIdx]
                    val uImag = imag[uIdx]
                    val vReal = real[vIdx] * wReal - imag[vIdx] * wImag
                    val vImag = real[vIdx] * wImag + imag[vIdx] * wReal

                    real[uIdx] = uReal + vReal
                    imag[uIdx] = uImag + vImag
                    real[vIdx] = uReal - vReal
                    imag[vIdx] = uImag - vImag

                    val nextWReal = wReal * wlenReal - wImag * wlenImag
                    wImag = wReal * wlenImag + wImag * wlenReal
                    wReal = nextWReal
                }
            }
            len = len shl 1
        }
    }


    override fun validateAudioQuality(audioData: ByteArray): AudioQualityMetrics {
        val durationMs = calculateDurationMs(audioData.size)
        val rms = calculateRms(audioData)
        val isClipping = detectClipping(audioData)
        val snr = estimateSnr(audioData)

        val warnings = mutableListOf<String>()

        var isValid = true
        var errorMessage: String? = null

        // Duration checks
        if (durationMs < config.enrollmentMinDurationMs) {
            isValid = false
            errorMessage = "Audio too short: ${durationMs}ms (minimum ${config.enrollmentMinDurationMs}ms)"
        } else if (durationMs > config.enrollmentMaxDurationMs) {
            isValid = false
            errorMessage = "Audio too long: ${durationMs}ms (maximum ${config.enrollmentMaxDurationMs}ms)"
        }

        // RMS checks
        if (rms < config.minAudioRms) {
            isValid = false
            errorMessage = "Audio too quiet: RMS=$rms (minimum ${config.minAudioRms})"
        } else if (rms > config.maxAudioRms) {
            isValid = false
            errorMessage = "Audio too loud/clipping: RMS=$rms (maximum ${config.maxAudioRms})"
        }

        // Clipping warning
        if (isClipping) {
            warnings.add("Possible clipping detected")
        }

        // SNR warning
        snr?.let { snrValue ->
            if (snrValue < 10f) {
                warnings.add("Low signal-to-noise ratio: ${String.format("%.1f", snrValue)} dB")
            }
        }

        return AudioQualityMetrics(
            durationMs = durationMs,
            rms = rms,
            snr = snr,
            isClipping = isClipping,
            isValid = isValid,
            errorMessage = errorMessage,
            warnings = warnings
        )
    }

    override fun compareEmbeddings(emb1: ByteArray, emb2: ByteArray): Float {
        if (emb1.size != emb2.size) {
            Log.w(TAG, "Embedding size mismatch: ${emb1.size} vs ${emb2.size}")
            return 0.0f
        }

        // Both embeddings should be float arrays (4 bytes per float)
        if (emb1.size % 4 == 0 && emb2.size % 4 == 0) {
            return cosineSimilarityFloat(emb1, emb2)
        }

        throw IllegalStateException("Invalid embedding format. Expected float array format.")
    }

    /** Compute cosine similarity between two float embeddings. */
    private fun cosineSimilarityFloat(emb1: ByteArray, emb2: ByteArray): Float {
        val dim = emb1.size / 4
        var dotProduct = 0.0
        var norm1 = 0.0
        var norm2 = 0.0

        for (i in 0 until dim) {
            val f1 = java.nio.ByteBuffer.wrap(emb1, i * 4, 4).order(ByteOrder.LITTLE_ENDIAN).float
            val f2 = java.nio.ByteBuffer.wrap(emb2, i * 4, 4).order(ByteOrder.LITTLE_ENDIAN).float
            dotProduct += f1 * f2
            norm1 += f1 * f1
            norm2 += f2 * f2
        }

        if (norm1 == 0.0 || norm2 == 0.0) return 0.0f
        return (dotProduct / (Math.sqrt(norm1) * Math.sqrt(norm2))).toFloat()
    }

    override suspend fun encryptEmbedding(embedding: ByteArray, userId: String): ByteArray = withContext(Dispatchers.IO) {
        try {
            val key = getOrCreateEncryptionKey(userId)
            val iv = ByteArray(12)
            java.security.SecureRandom().nextBytes(iv)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(128, iv)
            cipher.init(Cipher.ENCRYPT_MODE, key, spec)

            val encrypted = cipher.doFinal(embedding)

            // Prepend IV
            val result = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, result, 0, iv.size)
            System.arraycopy(encrypted, 0, result, iv.size, encrypted.size)

            Log.d(TAG, "Encrypted embedding (${embedding.size} -> ${result.size} bytes)")
            result
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed", e)
            throw RuntimeException("Failed to encrypt embedding", e)
        }
    }

    override suspend fun decryptEmbedding(encryptedData: ByteArray, userId: String): ByteArray = withContext(Dispatchers.IO) {
        try {
            val key = getOrCreateEncryptionKey(userId)
            val iv = encryptedData.copyOfRange(0, 12)
            val cipherText = encryptedData.copyOfRange(12, encryptedData.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(128, iv)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)

            val decrypted = cipher.doFinal(cipherText)
            Log.d(TAG, "Decrypted embedding (${encryptedData.size} -> ${decrypted.size} bytes)")
            decrypted
        } catch (e: Exception) {
            Log.e(TAG, "Decryption failed", e)
            throw RuntimeException("Failed to decrypt embedding", e)
        }
    }

    override fun cancel() {
        // No ongoing async operations to cancel in current implementation
    }

    override fun destroy() {
        interpreter?.close()
        interpreter = null
        isModelLoaded = false
        _providerState.value = EmbeddingProviderState.Unavailable("Destroyed")
    }

    override val embeddingDimension: Int = MODEL_EMBEDDING_DIM

    override val modelVersion: String = if (isModelLoaded) "ecapa-tdnn-192-v1" else "placeholder-hash-v1"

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
                val sample = java.nio.ByteBuffer.wrap(audioData, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                sumSquares += (sample.toLong() * sample.toLong())
            }
        }
        val meanSquare = sumSquares.toDouble() / (audioData.size / 2)
        return Math.sqrt(meanSquare).toFloat()
    }

    private fun detectClipping(audioData: ByteArray): Boolean {
        if (audioData.size < 2) return false
        var clippedCount = 0
        val totalSamples = audioData.size / 2
        for (i in 0 until audioData.size step 2) {
            if (i + 1 < audioData.size) {
                val sample = java.nio.ByteBuffer.wrap(audioData, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                if (sample == Short.MAX_VALUE || sample == Short.MIN_VALUE) {
                    clippedCount++
                }
            }
        }
        // Consider clipping if > 1% of samples are at max/min
        return clippedCount.toFloat() / totalSamples > 0.01f
    }

    private fun estimateSnr(audioData: ByteArray): Float? {
        if (audioData.size < 4) return null

        // Simple SNR estimation: ratio of signal power to noise floor
        // Noise floor estimated from quietest 10% of frames
        val frameSize = 400 // 25ms at 16kHz
        val hopSize = 160   // 10ms at 16kHz
        val numFrames = maxOf(1, (audioData.size / 2 - frameSize) / hopSize + 1)

        if (numFrames < 10) return null

        val frameEnergies = DoubleArray(numFrames)
        for (f in 0 until numFrames) {
            val start = f * hopSize * 2 // bytes
            val end = minOf(start + frameSize * 2, audioData.size)
            var sumSquares = 0L
            var count = 0
            for (i in start until end step 2) {
                if (i + 1 < audioData.size) {
                    val sample = java.nio.ByteBuffer.wrap(audioData, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                    sumSquares += (sample.toLong() * sample.toLong())
                    count++
                }
            }
            frameEnergies[f] = if (count > 0) sumSquares.toDouble() / count else 0.0
        }

        // Sort and take bottom 10% as noise floor
        val sorted = frameEnergies.sortedArray()
        val noiseFloorIdx = (numFrames * 0.1).toInt().coerceAtLeast(1)
        val noiseFloor = sorted.take(noiseFloorIdx).average()
        val signalPower = sorted.average()

        if (noiseFloor <= 0) return null
        return (10.0 * Math.log10(signalPower / noiseFloor)).toFloat()
    }

    private fun getOrCreateEncryptionKey(userId: String): SecretKey {
        val alias = "voice_embedding_key_${userId.hashCode().toString().replace("-", "")}"

        val keyStore = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            return keyStore.getKey(alias, null) as SecretKey
        }

        val keyGen = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
        val keyGenSpec = android.security.keystore.KeyGenParameterSpec.Builder(
            alias,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        ).apply {
            setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            setKeySize(256)
            setUserAuthenticationRequired(false)
        }.build()
        keyGen.init(keyGenSpec)
        return keyGen.generateKey()
    }
}