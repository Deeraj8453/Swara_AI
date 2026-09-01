package com.swara.ai.domain.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * AndroidSpeakerVerificationEngine.kt
 *
 * Android implementation of SpeakerVerificationEngine.
 * Uses SpeakerEmbeddingProvider for embedding extraction and comparison.
 * Supports configurable verification thresholds (STRICT/BALANCED/CONVENIENT).
 */
class AndroidSpeakerVerificationEngine(
    private val context: Context,
    private val embeddingProvider: SpeakerEmbeddingProvider,
    private val config: VerificationConfig = VerificationConfig.DEFAULT,
    private val audioPreprocessor: AudioPreprocessor? = null
) : SpeakerVerificationEngine {

    companion object {
        private const val TAG = "SpeakerVerificationEngine"
    }

    private val _verificationState = MutableStateFlow<VerificationState>(
        VerificationState.Unverified("Not verified")
    )
    override val verificationState: StateFlow<VerificationState> = _verificationState

    private var isProcessing = false

    override suspend fun verify(
        audioData: ByteArray,
        enrolledEmbedding: ByteArray
    ): VerificationResult = withContext(Dispatchers.IO) {
        if (isProcessing) {
            return@withContext VerificationResult(
                state = VerificationState.Error("Verification already in progress"),
                confidence = 0f,
                requiresStepUp = true,
                message = "Verification already in progress"
            )
        }

        isProcessing = true
        _verificationState.value = VerificationState.Unverified("Verifying...")

        try {
            // Preprocess audio if preprocessor available
            val processedAudio = audioPreprocessor?.let {
                it.process(audioData, AudioFormat.STANDARD_16KHZ_MONO).audioData
            } ?: audioData

            // Validate audio quality
            val quality = embeddingProvider.validateAudioQuality(processedAudio)
            if (!quality.isValid) {
                return@withContext VerificationResult(
                    state = VerificationState.Error(quality.errorMessage!!),
                    confidence = 0f,
                    requiresStepUp = true,
                    message = quality.errorMessage!!
                )
            }

            // Generate embedding from verification audio
            val testEmbedding = embeddingProvider.generateEmbedding(listOf(processedAudio))

            // Compare with enrolled embedding
            val confidence = embeddingProvider.compareEmbeddings(testEmbedding, enrolledEmbedding)

            // Determine verification state using configurable thresholds
            val (state, requiresStepUp) = when {
                confidence >= config.thresholds.highConfidenceThreshold ->
                    Pair(VerificationState.Verified(confidence), false)
                confidence >= config.thresholds.lowConfidenceThreshold ->
                    Pair(VerificationState.LowConfidence(confidence, true), true)
                else ->
                    Pair(VerificationState.UnknownSpeaker(confidence), true)
            }

            val result = VerificationResult(
                state = state,
                confidence = confidence,
                requiresStepUp = requiresStepUp,
                message = when (state) {
                    is VerificationState.Verified -> "Speaker verified (confidence: ${String.format("%.2f", confidence)})"
                    is VerificationState.LowConfidence -> "Low confidence (${String.format("%.2f", confidence)}) - step-up required"
                    is VerificationState.UnknownSpeaker -> "Unknown speaker (confidence: ${String.format("%.2f", confidence)})"
                    else -> "Verification failed"
                }
            )

            _verificationState.value = state
            Log.d(TAG, "Verification result: ${result.message} [thresholds: ${config.thresholds.securityLevel}]")
            result

        } catch (e: Exception) {
            Log.e(TAG, "Verification error", e)
            val errorState = VerificationState.Error(e.message ?: "Verification failed")
            _verificationState.value = errorState
            VerificationResult(
                state = errorState,
                confidence = 0f,
                requiresStepUp = true,
                message = e.message ?: "Verification failed"
            )
        } finally {
            isProcessing = false
        }
    }

    override suspend fun generateEmbedding(samples: List<ByteArray>): ByteArray = withContext(Dispatchers.IO) {
        if (samples.size < config.enrollmentMinSamples) {
            throw IllegalArgumentException("Need at least ${config.enrollmentMinSamples} samples for enrollment")
        }
        if (samples.size > config.enrollmentMaxSamples) {
            throw IllegalArgumentException("Maximum ${config.enrollmentMaxSamples} samples allowed")
        }

        // Preprocess all samples if preprocessor available
        val processedSamples = audioPreprocessor?.let { preprocessor ->
            samples.map { sample ->
                preprocessor.process(sample, AudioFormat.STANDARD_16KHZ_MONO).audioData
            }
        } ?: samples

        // Validate all samples
        for (sample in processedSamples) {
            val quality = embeddingProvider.validateAudioQuality(sample)
            if (!quality.isValid) {
                throw IllegalArgumentException("Sample quality check failed: ${quality.errorMessage}")
            }
        }

        return embeddingProvider.generateEmbedding(processedSamples)
    }

    override fun validateAudioQuality(audioData: ByteArray): AudioQualityMetrics {
        return embeddingProvider.validateAudioQuality(audioData)
    }

    override fun cancel() {
        isProcessing = false
        _verificationState.value = VerificationState.Unverified("Cancelled")
    }

    override fun destroy() {
        cancel()
    }
}