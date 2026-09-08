package com.swara.ai.domain.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TfliteAntiSpoofingEngine(
    private val context: Context
) : VoiceAntiSpoofingEngine {

    companion object {
        private const val TAG = "TfliteAntiSpoofing"
        private const val MODEL_INPUT_SAMPLE_RATE = 16000
        private const val MODEL_INPUT_LENGTH = 64000
        private const val LIVENESS_THRESHOLD = 0.5f
    }

    private val _antiSpoofingState = MutableStateFlow<AntiSpoofingState>(
        AntiSpoofingState.Unavailable("Loading")
    )
    override val antiSpoofingState: StateFlow<AntiSpoofingState> = _antiSpoofingState

    private var interpreter: org.tensorflow.lite.Interpreter? = null
    private var isModelLoaded = false
    private var loadError: String? = null

    init {
        loadModel()
    }

    private fun loadModel() {
        _antiSpoofingState.value = AntiSpoofingState.Unavailable("Loading")
        try {
            val assetFd = context.assets.openFd("anti_spoofing.tflite")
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

            Log.d(TAG, "TFLite anti-spoofing model loaded successfully")
            _antiSpoofingState.value = AntiSpoofingState.Ready
        } catch (e: Exception) {
            isModelLoaded = false
            loadError = e.message
            Log.e(TAG, "Failed to load anti_spoofing.tflite: ${e.message}")
            _antiSpoofingState.value = AntiSpoofingState.Error(
                "Anti-spoofing model not found. System failing closed."
            )
        }
    }

    override suspend fun analyze(audioData: ByteArray): AntiSpoofingResult = withContext(Dispatchers.IO) {
        if (!isModelLoaded || interpreter == null) {
            throw IllegalStateException("Anti-spoofing model not available. Security policy requires failing closed.")
        }
        
        _antiSpoofingState.value = AntiSpoofingState.Analyzing

        try {
            val score = runTfliteInference(audioData)
            val state = if (score >= LIVENESS_THRESHOLD) {
                AntiSpoofingState.Passed(score, listOf(LivenessCheck.SPECTRAL_CONSISTENCY))
            } else {
                AntiSpoofingState.Suspicious(score, listOf(SpoofingReason.SYNTHETIC_VOICE_DETECTED))
            }
            
            _antiSpoofingState.value = state
            
            AntiSpoofingResult(
                state = state,
                confidence = score,
                message = if (score >= LIVENESS_THRESHOLD) "Live speaker detected" else "Suspicious audio detected",
                checks = if (score >= LIVENESS_THRESHOLD) listOf(LivenessCheck.SPECTRAL_CONSISTENCY) else emptyList()
            )
        } catch (e: Exception) {
            Log.e(TAG, "Analysis failed", e)
            _antiSpoofingState.value = AntiSpoofingState.Error("Analysis failed: ${e.message}")
            throw IllegalStateException("Anti-spoofing analysis failed.", e)
        }
    }

    override suspend fun analyzeWithContext(
        audioData: ByteArray,
        enrolledEmbedding: ByteArray?
    ): AntiSpoofingResult = analyze(audioData)
    
    private fun runTfliteInference(audioData: ByteArray): Float {
        val interpreter = this.interpreter ?: throw IllegalStateException("Interpreter not initialized")
        
        // Convert PCM bytes to float samples
        val sampleCount = audioData.size / 2
        val samples = FloatArray(sampleCount)
        for (i in 0 until sampleCount) {
            val sample = ByteBuffer.wrap(audioData, i * 2, 2)
                .order(ByteOrder.LITTLE_ENDIAN).short
            samples[i] = sample / 32768.0f
        }
        
        // Pad or truncate to MODEL_INPUT_LENGTH
        val paddedSamples = FloatArray(MODEL_INPUT_LENGTH)
        val copyLength = minOf(samples.size, MODEL_INPUT_LENGTH)
        System.arraycopy(samples, 0, paddedSamples, 0, copyLength)
        
        val inputBuffer = ByteBuffer.allocateDirect(MODEL_INPUT_LENGTH * 4).order(ByteOrder.nativeOrder())
        val floatBuffer = inputBuffer.asFloatBuffer()
        floatBuffer.put(paddedSamples)
        
        val outputBuffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        
        interpreter.run(inputBuffer, outputBuffer)
        
        outputBuffer.rewind()
        return outputBuffer.float
    }

    override fun cancel() {
        if (_antiSpoofingState.value is AntiSpoofingState.Analyzing) {
            _antiSpoofingState.value = AntiSpoofingState.Error("Cancelled")
        }
    }

    override fun destroy() {
        interpreter?.close()
        interpreter = null
        isModelLoaded = false
        _antiSpoofingState.value = AntiSpoofingState.Error("Destroyed")
    }
}