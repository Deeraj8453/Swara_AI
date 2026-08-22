package com.swara.ai.domain.voice

import android.util.Log
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * VoiceActivityDetector.kt
 */
class VoiceActivityDetector () {

    companion object {
        private const val TAG = "VAD"
        private const val SILENCE_DB = -90f
        private const val NOISE_EMA_ALPHA = 0.05f    // slow adaptation
        private const val SPEECH_EMA_ALPHA = 0.3f    // fast adaptation for speech
    }

    // ── Configuration ─────────────────────────────────────────────────────────

    var speechThresholdDb: Float = 12f    // dB above noise floor to detect speech
    var speechOnsetFrames: Int = 3        // consecutive speech frames before start event
    var speechOffsetFrames: Int = 25      // silence frames before end event (~500ms @20ms)

    // ── State ─────────────────────────────────────────────────────────────────

    private var noiseFloorDb = -60f
    private var speechFrameCount = 0
    private var silenceFrameCount = 0
    private var isSpeaking = false
    private var isInitialized = false

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Process a single PCM audio frame. Returns [VadResult] indicating current state.
     *
     * @param pcm16 16-bit PCM samples (single channel, any sample rate).
     */
    fun process(pcm16: ShortArray): VadResult {
        val db = computeDbFs(pcm16)

        // Initialize noise floor from first few frames of silence
        if (!isInitialized) {
            noiseFloorDb = db
            isInitialized = true
        }

        val isSpeechFrame = db > noiseFloorDb + speechThresholdDb

        if (isSpeechFrame) {
            // Update speech EMA
            speechFrameCount++
            silenceFrameCount = 0
        } else {
            // Update noise floor only during silence
            noiseFloorDb = NOISE_EMA_ALPHA * db + (1 - NOISE_EMA_ALPHA) * noiseFloorDb
            silenceFrameCount++
            speechFrameCount = 0
        }

        val wasSpeeaking = isSpeaking
        isSpeaking = when {
            !isSpeaking && speechFrameCount >= speechOnsetFrames -> true
            isSpeaking && silenceFrameCount >= speechOffsetFrames -> false
            else -> isSpeaking
        }

        val event = when {
            !wasSpeeaking && isSpeaking -> VadEvent.SPEECH_START
            wasSpeeaking && !isSpeaking -> VadEvent.SPEECH_END
            isSpeaking -> VadEvent.SPEECH_CONTINUE
            else -> VadEvent.SILENCE
        }

        return VadResult(
            event = event,
            energyDb = db,
            noiseFloorDb = noiseFloorDb,
            isSpeaking = isSpeaking
        )
    }

    /** Reset state — call between sessions */
    fun reset() {
        speechFrameCount = 0
        silenceFrameCount = 0
        isSpeaking = false
        isInitialized = false
        noiseFloorDb = -60f
    }

    // ── Private ───────────────────────────────────────────────────────────────

    private fun computeDbFs(pcm16: ShortArray): Float {
        if (pcm16.isEmpty()) return SILENCE_DB
        var sum = 0.0
        for (sample in pcm16) sum += sample.toLong() * sample
        val rms = sqrt(sum / pcm16.size)
        return if (rms < 1.0) SILENCE_DB else (20 * log10(rms / Short.MAX_VALUE)).toFloat()
    }
}

enum class VadEvent { SILENCE, SPEECH_START, SPEECH_CONTINUE, SPEECH_END }

data class VadResult(
    val event: VadEvent,
    val energyDb: Float,
    val noiseFloorDb: Float,
    val isSpeaking: Boolean
)
