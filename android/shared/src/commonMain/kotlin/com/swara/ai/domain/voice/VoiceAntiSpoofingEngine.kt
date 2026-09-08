package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * VoiceAntiSpoofingEngine.kt
 *
 * Interface for voice anti-spoofing / liveness detection.
 * Separates anti-spoofing from speaker verification and speech recognition.
 *
 * Implementations can use on-device models or cloud APIs.
 * All implementations must be swappable without changing call sites.
 *
 * For V1: If anti-spoofing is unavailable, require step-up authentication for sensitive actions.
 */
interface VoiceAntiSpoofingEngine {

    /** Current anti-spoofing state for UI observation. */
    val antiSpoofingState: StateFlow<AntiSpoofingState>

    /**
     * Analyze audio for spoofing/liveness.
     *
     * @param audioData Raw 16kHz 16-bit PCM mono audio bytes
     * @return AntiSpoofingResult with state and confidence
     */
    suspend fun analyze(audioData: ByteArray): AntiSpoofingResult

    /**
     * Analyze audio for spoofing with additional context (enrollment embeddings, etc.).
     *
     * @param audioData Raw audio bytes
     * @param enrolledEmbedding Enrolled speaker embedding for comparison
     * @return AntiSpoofingResult with state and confidence
     */
    suspend fun analyzeWithContext(
        audioData: ByteArray,
        enrolledEmbedding: ByteArray?
    ): AntiSpoofingResult

    /** Cancel any ongoing analysis. */
    fun cancel()

    /** Release resources. */
    fun destroy()
}

// ─── Anti-Spoofing State ──────────────────────────────────────────────────────

sealed interface AntiSpoofingState {
    /** Model loaded and ready for inference */
    object Ready : AntiSpoofingState

    /** Live speaker detected - passed liveness check */
    data class Passed(val confidence: Float, val details: List<LivenessCheck>) : AntiSpoofingState

    /** Suspicious - possible replay attack, synthetic voice, or recording */
    data class Suspicious(val confidence: Float, val reasons: List<SpoofingReason>) : AntiSpoofingState

    /** Unable to determine - model unavailable, poor audio, etc. */
    data class Unavailable(val reason: String) : AntiSpoofingState

    /** Analysis in progress */
    object Analyzing : AntiSpoofingState

    /** Error during analysis */
    data class Error(val message: String) : AntiSpoofingState
}

data class AntiSpoofingResult(
    val state: AntiSpoofingState,
    val confidence: Float,
    val message: String,
    val checks: List<LivenessCheck> = emptyList()
)

// ─── Liveness Checks ──────────────────────────────────────────────────────────

enum class LivenessCheck {
    SPECTRAL_CONSISTENCY,
    TEMPORAL_DYNAMICS,
    PHASE_COHERENCE,
    BREATHING_PATTERNS,
    MICROPHONE_RESPONSE,
    REPLAY_ARTIFACTS,
    SYNTHETIC_ARTIFACTS,
    CHANNEL_CONSISTENCY
}

enum class SpoofingReason {
    REPLAY_DETECTED("Possible audio replay attack"),
    SYNTHETIC_VOICE_DETECTED("Possible synthetic/DeepFake voice"),
    RECORDING_DETECTED("Possible pre-recorded audio"),
    SPECTRAL_ANOMALY("Unusual spectral characteristics"),
    TEMPORAL_ANOMALY("Unnatural temporal dynamics"),
    PHASE_ANOMALY("Inconsistent phase relationships"),
    MISSING_BREATHING("No natural breathing patterns"),
    CHANNEL_MISMATCH("Channel characteristics inconsistent with live speech"),
    INSUFFICIENT_AUDIO("Audio too short for reliable analysis"),
    MODEL_UNAVAILABLE("Anti-spoofing model not available");

    val description: String
    constructor(description: String) { this.description = description }
}

// ─── Liveness Detector Interface (for modular implementation) ──────────────────

interface LivenessDetector {
    suspend fun detect(audioData: ByteArray, enrolledEmbedding: ByteArray?): LivenessResult
    fun destroy()
}

data class LivenessResult(
    val isLive: Boolean,
    val confidence: Float,
    val passedChecks: List<LivenessCheck>,
    val failedChecks: List<LivenessCheck>,
    val spoofingReasons: List<SpoofingReason>
)

// ─── Replay Attack Detector Interface ──────────────────────────────────────────

interface ReplayAttackDetector {
    suspend fun detect(audioData: ByteArray): ReplayDetectionResult
    fun destroy()
}

data class ReplayDetectionResult(
    val isReplay: Boolean,
    val confidence: Float,
    val artifacts: List<ReplayArtifact>
)

enum class ReplayArtifact {
    ACOUSTIC_ROOM_ECHO,
    COMPRESSION_ARTIFACTS,
    CLIPPING_PATTERNS,
    SPECTRAL_FLATNESS,
    PHASE_DISCONTINUITY,
    BACKGROUND_NOISE_LOOP
}

// ─── Synthetic Voice Risk Detector Interface ───────────────────────────────────

interface SyntheticVoiceRiskDetector {
    suspend fun detect(audioData: ByteArray): SyntheticDetectionResult
    fun destroy()
}

data class SyntheticDetectionResult(
    val isSynthetic: Boolean,
    val confidence: Float,
    val riskFactors: List<SyntheticRiskFactor>
)

enum class SyntheticRiskFactor {
    OVERSMOOTH_PROSODY,
    UNNATURAL_PITCH_CONTOURS,
    MISSING_MICRO_VARIATIONS,
    SPECTRAL_OVERREGULARITY,
    PHASE_VOCODER_ARTIFACTS,
    NEURAL_VOCODER_ARTIFACTS
}

// ─── Android Implementation (Placeholder for V1) ───────────────────────────────

/**
 * Placeholder implementation for V1.
 * Returns UNAVAILABLE to indicate anti-spoofing is not yet implemented.
 * When UNAVAILABLE, the system should require step-up authentication for sensitive actions.
 */
class AndroidVoiceAntiSpoofingEngine(
    private val context: android.content.Context
) : VoiceAntiSpoofingEngine {

    private val _antiSpoofingState = kotlinx.coroutines.flow.MutableStateFlow<AntiSpoofingState>(
        AntiSpoofingState.Unavailable("Anti-spoofing not implemented in V1")
    )
    override val antiSpoofingState: StateFlow<AntiSpoofingState> = _antiSpoofingState

    override suspend fun analyze(audioData: ByteArray): AntiSpoofingResult = withContext(kotlinx.coroutines.Dispatchers.IO) {
        _antiSpoofingState.value = AntiSpoofingState.Analyzing

        // TODO: Implement actual anti-spoofing model (e.g., AASIST, RawNet2, or commercial SDK)
        // For V1, always return Unavailable to force step-up for sensitive actions

        val result = AntiSpoofingResult(
            state = AntiSpoofingState.Unavailable("Anti-spoofing model not integrated - V1 placeholder"),
            confidence = 0f,
            message = "Anti-spoofing unavailable - step-up required for sensitive actions"
        )

        _antiSpoofingState.value = result.state
        result
    }

    override suspend fun analyzeWithContext(
        audioData: ByteArray,
        enrolledEmbedding: ByteArray?
    ): AntiSpoofingResult = analyze(audioData)

    override fun cancel() {
        _antiSpoofingState.value = AntiSpoofingState.Unavailable("Cancelled")
    }

    override fun destroy() {
        cancel()
    }
}

// ─── Future: TFLite-based Anti-Spoofing Implementation ─────────────────────────

/**
 * TfliteAntiSpoofingEngine.kt (template for future implementation)
 *
 * When a real anti-spoofing model is available (e.g., AASIST, RawNet2):
 * 1. Convert model to TFLite
 * 2. Place in assets/anti_spoofing.tflite
 * 3. Implement TFLite inference similar to TfliteSpeakerEmbeddingProvider
 * 4. Replace AndroidVoiceAntiSpoofingEngine in Koin module
 *
 * Example model sources:
 * - AASIST (Audio Anti-Spoofing using Integrated Spectro-Temporal Graph Attention Networks)
 *   Paper: "AASIST: Audio Anti-Spoofing using Integrated Spectro-Temporal Graph Attention Networks"
 *   GitHub: https://github.com/clovaai/aasist
 * - RawNet2
 *   Paper: "RawNet2: Improved Raw Waveform based Anti-Spoofing"
 * - Commercial SDKs: ID R&D, Pindrop, Nuance
 */