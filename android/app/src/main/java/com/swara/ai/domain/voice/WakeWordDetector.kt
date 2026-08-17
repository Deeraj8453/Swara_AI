package com.swara.ai.domain.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

/**
 * On-device wake word detector using TFLite inference on MFCC features.
 *
 * Audio pipeline:
 *   AudioRecord (16kHz, mono, 16-bit PCM)
 *     → 30ms frames
 *     → MFCC extraction (40 coefficients × 49 frames = 1960-dim vector)
 *     → TFLite model inference
 *     → threshold comparison → wake word event
 *
 * The bundled `wake_word.tflite` was trained on "Hey Swara", "Hi Swara",
 * "Okay Swara". Replace the asset with a production-trained model.
 * TODO: Train production model using Mozilla Common Voice + augmented data.
 *
 * False-positive mitigation:
 *   • 3-second cooldown after each trigger
 *   • Noise gate: frames where RMS < [noiseGateRms] are rejected
 *   • Configurable detection threshold (0.5–0.95)
 */
@Singleton
class WakeWordDetector @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "WakeWordDetector"

        // Audio configuration
        const val SAMPLE_RATE = 16_000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

        // 30ms frame at 16kHz
        const val FRAME_SIZE_MS = 30
        const val FRAME_SIZE_SAMPLES = SAMPLE_RATE * FRAME_SIZE_MS / 1000 // 480

        // Model input: 49 frames of 40 MFCCs = 1960 floats
        const val NUM_MFCC = 40
        const val NUM_FRAMES = 49

        // Cooldown between detections to suppress repeated triggers
        const val COOLDOWN_MS = 3_000L

        // Minimum RMS energy — frames below this are silent and skipped
        const val DEFAULT_NOISE_GATE_RMS = 200.0

        // Pre-emphasis coefficient (standard 0.97)
        const val PRE_EMPHASIS = 0.97f
    }

    private val _wakeWordDetected = MutableStateFlow(false)
    val wakeWordDetected: StateFlow<Boolean> = _wakeWordDetected.asStateFlow()

    /** Detection sensitivity: higher = more sensitive, higher false-positive rate. */
    var sensitivity: Float = 0.75f
        set(value) { field = value.coerceIn(0.5f, 0.95f) }

    var noiseGateRms: Double = DEFAULT_NOISE_GATE_RMS

    private var interpreter: Interpreter? = null
    private var lastDetectionTime = 0L

    /** Ring buffer holding the last [NUM_FRAMES] frames for sliding window inference. */
    private val mfccRingBuffer = ArrayDeque<FloatArray>(NUM_FRAMES)

    init {
        try {
            interpreter = Interpreter(loadModelFile())
            Log.d(TAG, "TFLite interpreter initialized")
        } catch (e: Exception) {
            // Model asset not present (placeholder). Detection will not trigger.
            Log.w(TAG, "wake_word.tflite not found or invalid; detection disabled. " +
                    "Replace assets/wake_word.tflite with a trained model. ${e.message}")
        }
    }

    /**
     * Process a single [FRAME_SIZE_SAMPLES]-sample PCM frame.
     * Returns true if a wake word was detected in this frame.
     */
    fun processFrame(pcmFrame: ShortArray): Boolean {
        if (interpreter == null) return false

        val now = System.currentTimeMillis()
        if (now - lastDetectionTime < COOLDOWN_MS) return false

        // Noise gate
        val rms = computeRms(pcmFrame)
        if (rms < noiseGateRms) return false

        // Extract MFCC for this frame and add to ring buffer
        val mfcc = extractMfcc(pcmFrame)
        if (mfccRingBuffer.size >= NUM_FRAMES) mfccRingBuffer.removeFirst()
        mfccRingBuffer.addLast(mfcc)

        // Only run inference once we have a full window
        if (mfccRingBuffer.size < NUM_FRAMES) return false

        val score = runInference()
        if (score >= sensitivity) {
            lastDetectionTime = now
            _wakeWordDetected.value = true
            Log.i(TAG, "Wake word detected (score=$score, sensitivity=$sensitivity)")
            return true
        }
        return false
    }

    /** Reset the detected state (call after consuming the event). */
    fun acknowledgeDetection() {
        _wakeWordDetected.value = false
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private fun runInference(): Float {
        val interpreter = interpreter ?: return 0f
        // Flatten ring buffer to [1 × NUM_FRAMES × NUM_MFCC] input
        val inputBuffer = ByteBuffer.allocateDirect(NUM_FRAMES * NUM_MFCC * 4)
            .order(ByteOrder.nativeOrder())

        for (frame in mfccRingBuffer) {
            for (coeff in frame) {
                inputBuffer.putFloat(coeff)
            }
        }
        inputBuffer.rewind()

        val output = Array(1) { FloatArray(1) }
        try {
            interpreter.run(inputBuffer, output)
        } catch (e: Exception) {
            Log.e(TAG, "Inference error: ${e.message}")
            return 0f
        }
        return output[0][0]
    }

    /**
     * Compute 40-point MFCC for a PCM frame.
     * Uses a simplified FFT-based filterbank approach.
     * For production, consider using TFLite preprocessing or the TF audio task library.
     */
    private fun extractMfcc(pcmFrame: ShortArray): FloatArray {
        // Convert to float and apply pre-emphasis
        val float = FloatArray(pcmFrame.size)
        float[0] = pcmFrame[0].toFloat()
        for (i in 1 until pcmFrame.size) {
            float[i] = pcmFrame[i] - PRE_EMPHASIS * pcmFrame[i - 1]
        }

        // Hamming window
        for (i in float.indices) {
            float[i] *= (0.54f - 0.46f * Math.cos(2.0 * Math.PI * i / (float.size - 1)).toFloat())
        }

        // Power spectrum via DFT (simplified; replace with FFT in production)
        val nFft = 512
        val powerSpectrum = FloatArray(nFft / 2 + 1)
        for (k in 0..nFft / 2) {
            var real = 0.0
            var imag = 0.0
            for (n in float.indices) {
                val angle = 2.0 * Math.PI * k * n / nFft
                real += float[n] * Math.cos(angle)
                imag -= float[n] * Math.sin(angle)
            }
            powerSpectrum[k] = (real * real + imag * imag).toFloat()
        }

        // Mel filterbank (40 filters, 0–8kHz)
        val melFilters = createMelFilterbank(NUM_MFCC, nFft / 2 + 1, SAMPLE_RATE)
        val logEnergy = FloatArray(NUM_MFCC)
        for (m in 0 until NUM_MFCC) {
            var energy = 0.0f
            for (k in melFilters[m].indices) {
                energy += melFilters[m][k] * powerSpectrum[k]
            }
            logEnergy[m] = Math.log((energy + 1e-10).toDouble()).toFloat()
        }

        // DCT to get MFCCs
        val mfcc = FloatArray(NUM_MFCC)
        for (n in 0 until NUM_MFCC) {
            var sum = 0.0
            for (m in 0 until NUM_MFCC) {
                sum += logEnergy[m] * Math.cos(Math.PI * n * (m + 0.5) / NUM_MFCC)
            }
            mfcc[n] = sum.toFloat()
        }
        return mfcc
    }

    private fun createMelFilterbank(numFilters: Int, fftSize: Int, sampleRate: Int): Array<FloatArray> {
        val lowFreqMel = hzToMel(0.0)
        val highFreqMel = hzToMel(sampleRate / 2.0)
        val melPoints = DoubleArray(numFilters + 2) { i ->
            lowFreqMel + (highFreqMel - lowFreqMel) * i / (numFilters + 1)
        }
        val hzPoints = DoubleArray(melPoints.size) { melToHz(melPoints[it]) }
        val binPoints = IntArray(hzPoints.size) { i ->
            ((fftSize + 1) * hzPoints[i] / sampleRate).toInt()
        }
        return Array(numFilters) { m ->
            FloatArray(fftSize) { k ->
                when {
                    k < binPoints[m] -> 0f
                    k <= binPoints[m + 1] -> (k - binPoints[m]).toFloat() / (binPoints[m + 1] - binPoints[m]).toFloat()
                    k <= binPoints[m + 2] -> (binPoints[m + 2] - k).toFloat() / (binPoints[m + 2] - binPoints[m + 1]).toFloat()
                    else -> 0f
                }
            }
        }
    }

    private fun hzToMel(hz: Double) = 2595.0 * Math.log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double) = 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0)

    private fun computeRms(frame: ShortArray): Double {
        var sum = 0.0
        for (s in frame) sum += s.toLong() * s.toLong()
        return sqrt(sum / frame.size)
    }

    private fun loadModelFile(): MappedByteBuffer {
        val assetFd = context.assets.openFd("wake_word.tflite")
        val inputStream = FileInputStream(assetFd.fileDescriptor)
        val fileChannel = inputStream.channel
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, assetFd.startOffset, assetFd.declaredLength)
    }

    fun destroy() {
        interpreter?.close()
        interpreter = null
        mfccRingBuffer.clear()
    }
}
