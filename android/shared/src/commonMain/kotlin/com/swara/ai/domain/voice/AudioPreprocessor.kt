package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * AudioPreprocessor.kt
 *
 * Common interface for audio preprocessing pipeline.
 * Platform-independent - shared between Android and iOS.
 *
 * Provides:
 * - Voice Activity Detection (VAD)
 * - Sample rate conversion
 * - Mono/stereo conversion
 * - Noise reduction (optional)
 * - Audio normalization
 * - Silence trimming
 */
interface AudioPreprocessor {

    /** Current preprocessor state. */
    val preprocessorState: StateFlow<PreprocessorState>

    /**
     * Process raw audio through the preprocessing pipeline.
     *
     * @param audioData Raw audio bytes (any sample rate, channels, format)
     * @param inputFormat Input audio format
     * @return Processed audio as 16kHz 16-bit PCM mono
     */
    suspend fun process(audioData: ByteArray, inputFormat: AudioFormat): ProcessedAudio

    /**
     * Detect voice activity in audio.
     *
     * @param audioData Raw audio bytes
     * @param inputFormat Input audio format
     * @return VoiceActivityResult with speech segments
     */
    suspend fun detectVoiceActivity(audioData: ByteArray, inputFormat: AudioFormat): VoiceActivityResult

    /**
     * Convert audio to target format (16kHz mono 16-bit PCM).
     *
     * @param audioData Raw audio bytes
     * @param inputFormat Input audio format
     * @return Converted audio bytes
     */
    suspend fun convertToStandardFormat(audioData: ByteArray, inputFormat: AudioFormat): ByteArray

    /** Release resources. */
    fun destroy()
}

// ─── Audio Format ──────────────────────────────────────────────────────────────

data class AudioFormat(
    val sampleRate: Int = 16000,
    val channels: Int = 1,
    val bitsPerSample: Int = 16,
    val encoding: AudioEncoding = AudioEncoding.PCM_16BIT
) {
    companion object {
        val STANDARD_16KHZ_MONO = AudioFormat(16000, 1, 16, AudioEncoding.PCM_16BIT)
        val STANDARD_44KHZ_STEREO = AudioFormat(44100, 2, 16, AudioEncoding.PCM_16BIT)
        val STANDARD_48KHZ_STEREO = AudioFormat(48000, 2, 16, AudioEncoding.PCM_16BIT)
    }
}

enum class AudioEncoding {
    PCM_16BIT,
    PCM_8BIT,
    FLOAT_32BIT,
    UNKNOWN
}

// ─── Preprocessor State ────────────────────────────────────────────────────────

sealed interface PreprocessorState {
    object Ready : PreprocessorState
    object Processing : PreprocessorState
    data class Error(val message: String) : PreprocessorState
    data class Unavailable(val reason: String) : PreprocessorState
}

// ─── Processed Audio Result ────────────────────────────────────────────────────

data class ProcessedAudio(
    val audioData: ByteArray,           // 16kHz 16-bit PCM mono
    val durationMs: Long,
    val originalFormat: AudioFormat,
    val processingSteps: List<ProcessingStep>,
    val qualityMetrics: AudioQualityMetrics
) {
    val sampleCount: Int = audioData.size / 2
}

// ─── Processing Steps (for audit/debug) ────────────────────────────────────────

enum class ProcessingStep {
    RESAMPLE,
    MONO_CONVERSION,
    NORMALIZATION,
    SILENCE_TRIM,
    NOISE_REDUCTION,
    VAD_FILTERING,
    QUALITY_VALIDATION
}

// ─── Voice Activity Detection Result ──────────────────────────────────────────

data class VoiceActivityResult(
    val hasSpeech: Boolean,
    val speechSegments: List<SpeechSegment>,
    val totalSpeechDurationMs: Long,
    val totalDurationMs: Long,
    val speechRatio: Float
) {
    companion object {
        fun empty(durationMs: Long): VoiceActivityResult = VoiceActivityResult(
            hasSpeech = false,
            speechSegments = emptyList(),
            totalSpeechDurationMs = 0,
            totalDurationMs = durationMs,
            speechRatio = 0f
        )
    }
}

data class SpeechSegment(
    val startMs: Long,
    val endMs: Long,
    val confidence: Float
) {
    val durationMs: Long = endMs - startMs
}

// ─── Preprocessor Configuration ────────────────────────────────────────────────

data class PreprocessorConfig(
    val targetSampleRate: Int = 16000,
    val targetChannels: Int = 1,
    val targetBitsPerSample: Int = 16,
    val enableVad: Boolean = true,
    val enableNoiseReduction: Boolean = false,  // Optional, requires model
    val enableNormalization: Boolean = true,
    val enableSilenceTrim: Boolean = true,
    val vadAggressiveness: Int = 2,  // 0-3 (WebRTC VAD style)
    val silenceThresholdDb: Float = -40f,
    val minSpeechDurationMs: Long = 500,
    val maxSilenceDurationMs: Long = 2000,
    val normalizationTargetDb: Float = -3f
) {
    companion object {
        val DEFAULT = PreprocessorConfig()
        val HIGH_QUALITY = PreprocessorConfig(
            enableNoiseReduction = true,
            vadAggressiveness = 3
        )
        val LOW_LATENCY = PreprocessorConfig(
            enableNoiseReduction = false,
            enableSilenceTrim = false,
            vadAggressiveness = 1
        )
    }
}

// ─── Android Implementation ────────────────────────────────────────────────────

// Note: Actual Android implementation in androidMain
// Uses WebRTC VAD, custom resampling, or TFLite-based noise reduction