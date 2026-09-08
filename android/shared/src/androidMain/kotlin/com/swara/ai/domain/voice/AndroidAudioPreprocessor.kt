package com.swara.ai.domain.voice

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * AndroidAudioPreprocessor.kt
 *
 * Android implementation of AudioPreprocessor.
 * Uses WebRTC VAD (via Java port) for voice activity detection.
 * Provides resampling, mono conversion, normalization, and silence trimming.
 */
class AndroidAudioPreprocessor(
    private val config: PreprocessorConfig = PreprocessorConfig.DEFAULT
) : AudioPreprocessor {

    companion object {
        private const val TAG = "AndroidAudioPreprocessor"
        private const val MAX_16BIT = 32767.0
    }

    private val _preprocessorState = MutableStateFlow<PreprocessorState>(PreprocessorState.Ready)
    override val preprocessorState: StateFlow<PreprocessorState> = _preprocessorState

    private var vad: WebRtcVad? = null

    init {
        try {
            vad = WebRtcVad()
            vad?.setMode(config.vadAggressiveness)
        } catch (e: Exception) {
            Log.w(TAG, "WebRTC VAD not available: ${e.message}")
        }
    }

    override suspend fun process(audioData: ByteArray, inputFormat: AudioFormat): ProcessedAudio = withContext(Dispatchers.IO) {
        _preprocessorState.value = PreprocessorState.Processing

        val steps = mutableListOf<ProcessingStep>()
        var currentData = audioData
        var currentFormat = inputFormat

        try {
            // Step 1: Convert to standard format (resample + mono)
            if (currentFormat.sampleRate != config.targetSampleRate ||
                currentFormat.channels != config.targetChannels ||
                currentFormat.bitsPerSample != config.targetBitsPerSample) {

                currentData = convertToStandardFormat(currentData, currentFormat)
                currentFormat = AudioFormat.STANDARD_16KHZ_MONO
                steps.add(ProcessingStep.RESAMPLE)
                if (inputFormat.channels > 1) steps.add(ProcessingStep.MONO_CONVERSION)
            }

            // Step 2: Normalize audio
            if (config.enableNormalization) {
                currentData = normalizeAudio(currentData)
                steps.add(ProcessingStep.NORMALIZATION)
            }

            // Step 3: Trim silence
            if (config.enableSilenceTrim) {
                val trimmed = trimSilence(currentData)
                if (trimmed != currentData) {
                    currentData = trimmed
                    steps.add(ProcessingStep.SILENCE_TRIM)
                }
            }

            // Step 4: Noise reduction (if enabled and available)
            if (config.enableNoiseReduction) {
                currentData = reduceNoise(currentData)
                steps.add(ProcessingStep.NOISE_REDUCTION)
            }

            // Step 5: Voice activity detection
            if (config.enableVad) {
                val vadResult = detectVoiceActivity(currentData, currentFormat)
                if (!vadResult.hasSpeech) {
                    Log.w(TAG, "No speech detected in audio after preprocessing")
                }
                steps.add(ProcessingStep.VAD_FILTERING)
            }

            // Step 6: Quality validation
            val quality = validateQuality(currentData)
            steps.add(ProcessingStep.QUALITY_VALIDATION)

            _preprocessorState.value = PreprocessorState.Ready

            ProcessedAudio(
                audioData = currentData,
                durationMs = calculateDurationMs(currentData.size, currentFormat.sampleRate),
                originalFormat = inputFormat,
                processingSteps = steps,
                qualityMetrics = quality
            )

        } catch (e: Exception) {
            _preprocessorState.value = PreprocessorState.Error(e.message ?: "Preprocessing failed")
            throw e
        }
    }

    override suspend fun detectVoiceActivity(audioData: ByteArray, inputFormat: AudioFormat): VoiceActivityResult = withContext(Dispatchers.IO) {
        // Convert to standard format first if needed
        val standardData = if (inputFormat == AudioFormat.STANDARD_16KHZ_MONO) {
            audioData
        } else {
            convertToStandardFormat(audioData, inputFormat)
        }

        val sampleRate = config.targetSampleRate
        val frameSize = sampleRate / 100 // 10ms frames
        val frameBytes = frameSize * 2 // 16-bit = 2 bytes
        val numFrames = standardData.size / frameBytes

        if (numFrames == 0) {
            return@withContext VoiceActivityResult.empty(calculateDurationMs(standardData.size, sampleRate))
        }

        val speechSegments = mutableListOf<SpeechSegment>()
        var inSpeech = false
        var segmentStart = 0L
        var totalSpeechFrames = 0

        for (i in 0 until numFrames) {
            val frameStart = i * frameBytes
            val frameEnd = frameStart + frameBytes
            if (frameEnd > standardData.size) break

            val frame = standardData.copyOfRange(frameStart, frameEnd)
            val isSpeech = vad?.isSpeech(frame, sampleRate) == true

            if (isSpeech && !inSpeech) {
                inSpeech = true
                segmentStart = (i * 10).toLong() // 10ms per frame
            } else if (!isSpeech && inSpeech) {
                inSpeech = false
                val segmentEnd = (i * 10).toLong()
                if (segmentEnd - segmentStart >= config.minSpeechDurationMs) {
                    speechSegments.add(SpeechSegment(segmentStart, segmentEnd, 0.9f))
                    totalSpeechFrames += ((segmentEnd - segmentStart) / 10).toInt()
                }
            }
        }

        // Handle speech continuing to end
        if (inSpeech) {
            val segmentEnd = calculateDurationMs(standardData.size, sampleRate)
            if (segmentEnd - segmentStart >= config.minSpeechDurationMs) {
                speechSegments.add(SpeechSegment(segmentStart, segmentEnd, 0.9f))
                totalSpeechFrames += ((segmentEnd - segmentStart) / 10).toInt()
            }
        }

        val totalDurationMs = calculateDurationMs(standardData.size, sampleRate)
        val totalSpeechDurationMs = speechSegments.sumOf { it.durationMs }
        val speechRatio = if (totalDurationMs > 0) totalSpeechDurationMs.toFloat() / totalDurationMs else 0f

        VoiceActivityResult(
            hasSpeech = speechSegments.isNotEmpty(),
            speechSegments = speechSegments,
            totalSpeechDurationMs = totalSpeechDurationMs,
            totalDurationMs = totalDurationMs,
            speechRatio = speechRatio
        )
    }

    override suspend fun convertToStandardFormat(audioData: ByteArray, inputFormat: AudioFormat): ByteArray = withContext(Dispatchers.IO) {
        var currentData = audioData
        var currentFormat = inputFormat

        // Handle different bit depths
        if (currentFormat.bitsPerSample != 16 || currentFormat.encoding != AudioEncoding.PCM_16BIT) {
            currentData = convertBitDepth(currentData, currentFormat)
            currentFormat = currentFormat.copy(bitsPerSample = 16, encoding = AudioEncoding.PCM_16BIT)
        }

        // Handle stereo to mono conversion
        if (currentFormat.channels > 1) {
            currentData = convertToMono(currentData, currentFormat.channels)
            currentFormat = currentFormat.copy(channels = 1)
        }

        // Handle resampling
        if (currentFormat.sampleRate != config.targetSampleRate) {
            currentData = resampleAudio(currentData, currentFormat.sampleRate, config.targetSampleRate)
            currentFormat = currentFormat.copy(sampleRate = config.targetSampleRate)
        }

        currentData
    }

    override fun destroy() {
        vad = null
        _preprocessorState.value = PreprocessorState.Unavailable("Destroyed")
    }

    // ─── Private Helper Methods ────────────────────────────────────────────

    /** Convert various bit depths to 16-bit PCM. */
    private fun convertBitDepth(audioData: ByteArray, format: AudioFormat): ByteArray {
        return when (format.encoding) {
            AudioEncoding.PCM_8BIT -> {
                // 8-bit unsigned to 16-bit signed
                val result = ByteArray(audioData.size * 2)
                for (i in audioData.indices) {
                    val sample = (audioData[i].toInt() - 128) * 256 // Convert to signed 16-bit
                    result[i * 2] = (sample and 0xFF).toByte()
                    result[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
                }
                result
            }
            AudioEncoding.FLOAT_32BIT -> {
                // 32-bit float to 16-bit signed
                val floatCount = audioData.size / 4
                val result = ByteArray(floatCount * 2)
                val buffer = ByteBuffer.wrap(audioData).order(ByteOrder.LITTLE_ENDIAN)
                val outBuffer = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until floatCount) {
                    val f = buffer.getFloat()
                    val sample = (f * MAX_16BIT).coerceIn(-32768.0, 32767.0).toInt().toShort()
                    outBuffer.putShort(sample)
                }
                result
            }
            else -> {
                Log.w(TAG, "Unknown encoding ${format.encoding}, assuming 16-bit PCM")
                audioData
            }
        }
    }

    /** Convert multi-channel audio to mono by averaging channels. */
    private fun convertToMono(audioData: ByteArray, channels: Int): ByteArray {
        if (channels == 1) return audioData

        val sampleCount = audioData.size / (channels * 2)
        val result = ByteArray(sampleCount * 2)
        val inBuffer = ByteBuffer.wrap(audioData).order(ByteOrder.LITTLE_ENDIAN)
        val outBuffer = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until sampleCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += inBuffer.getShort()
            }
            val avg = (sum / channels).toShort()
            outBuffer.putShort(avg)
        }

        return result
    }

    /** Resample audio using linear interpolation (simple but effective for speech). */
    private fun resampleAudio(audioData: ByteArray, fromRate: Int, toRate: Int): ByteArray {
        if (fromRate == toRate) return audioData

        val inputSamples = audioData.size / 2
        val ratio = fromRate.toDouble() / toRate.toDouble()
        val outputSamples = (inputSamples.toDouble() / ratio).toInt()
        val result = ByteArray(outputSamples * 2)

        val inBuffer = ByteBuffer.wrap(audioData).order(ByteOrder.LITTLE_ENDIAN)
        val outBuffer = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until outputSamples) {
            val srcPos = i * ratio
            val idx = srcPos.toInt()
            val frac = srcPos - idx

            var sample: Short
            if (idx + 1 < inputSamples) {
                val s1 = inBuffer.getShort(idx * 2)
                val s2 = inBuffer.getShort((idx + 1) * 2)
                sample = (s1 + (s2 - s1) * frac).toInt().toShort()
            } else if (idx < inputSamples) {
                sample = inBuffer.getShort(idx * 2)
            } else {
                sample = 0
            }
            outBuffer.putShort(sample)
        }

        return result
    }

    /** Normalize audio to target dB level. */
    private fun normalizeAudio(audioData: ByteArray): ByteArray {
        val rms = calculateRms(audioData)
        if (rms <= 0) return audioData

        val currentDb = 20 * Math.log10(rms / MAX_16BIT)
        val targetDb = config.normalizationTargetDb
        val gainDb = targetDb - currentDb
        val gain = Math.pow(10.0, gainDb / 20.0).toFloat()

        // Clamp gain to prevent excessive amplification
        val clampedGain = gain.coerceIn(0.1f, 10.0f)

        val result = ByteArray(audioData.size)
        val inBuffer = ByteBuffer.wrap(audioData).order(ByteOrder.LITTLE_ENDIAN)
        val outBuffer = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until audioData.size / 2) {
            val sample = inBuffer.getShort()
            val normalized = (sample * clampedGain).coerceIn(-32768.0f, 32767.0f).toInt().toShort()
            outBuffer.putShort(normalized)
        }

        return result
    }

    /** Trim leading/trailing silence. */
    private fun trimSilence(audioData: ByteArray): ByteArray {
        val sampleRate = config.targetSampleRate
        val frameSize = sampleRate / 100 // 10ms
        val frameBytes = frameSize * 2
        val numFrames = audioData.size / frameBytes

        if (numFrames == 0) return audioData

        val threshold = MAX_16BIT * Math.pow(10.0, config.silenceThresholdDb / 20.0)

        // Find first speech frame
        var startFrame = 0
        for (i in 0 until numFrames) {
            val frameStart = i * frameBytes
            val frameEnd = frameStart + frameBytes
            if (frameEnd > audioData.size) break

            val rms = calculateFrameRms(audioData, frameStart, frameEnd)
            if (rms > threshold) {
                startFrame = i
                break
            }
        }

        // Find last speech frame
        var endFrame = numFrames - 1
        for (i in (0 until numFrames).reversed()) {
            val frameStart = i * frameBytes
            val frameEnd = frameStart + frameBytes
            if (frameEnd > audioData.size) continue

            val rms = calculateFrameRms(audioData, frameStart, frameEnd)
            if (rms > threshold) {
                endFrame = i
                break
            }
        }

        // Add some padding
        startFrame = maxOf(0, startFrame - 5) // 50ms padding
        endFrame = minOf(numFrames - 1, endFrame + 5)

        if (startFrame >= endFrame) return audioData

        val startByte = startFrame * frameBytes
        val endByte = (endFrame + 1) * frameBytes
        return audioData.copyOfRange(startByte, minOf(endByte, audioData.size))
    }

    /** Placeholder for noise reduction - integrate RNNoise or similar when available. */
    private fun reduceNoise(audioData: ByteArray): ByteArray {
        // TODO: Integrate RNNoise (https://github.com/xiph/rnnoise) or TFLite-based noise reduction
        // For now, return unchanged
        Log.d(TAG, "Noise reduction not implemented - returning original audio")
        return audioData
    }

    /** Validate audio quality. */
    private fun validateQuality(audioData: ByteArray): AudioQualityMetrics {
        val durationMs = calculateDurationMs(audioData.size, config.targetSampleRate)
        val rms = calculateRms(audioData)
        val isClipping = detectClipping(audioData)
        val snr = estimateSnr(audioData)

        val warnings = mutableListOf<String>()
        var isValid = true
        var errorMessage: String? = null

        if (durationMs < config.minSpeechDurationMs) {
            isValid = false
            errorMessage = "Audio too short after processing: ${durationMs}ms"
        }
        if (rms < 100f) {
            warnings.add("Low RMS after processing: $rms")
        }
        if (isClipping) {
            warnings.add("Clipping detected after processing")
        }
        snr?.let { if (it < 10f) warnings.add("Low SNR: ${String.format("%.1f", it)} dB") }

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

    private fun calculateDurationMs(byteCount: Int, sampleRate: Int): Long {
        return (byteCount / 2.0 / sampleRate * 1000.0).toLong()
    }

    private fun calculateRms(audioData: ByteArray): Float {
        if (audioData.isEmpty()) return 0.0f
        var sumSquares = 0L
        for (i in 0 until audioData.size step 2) {
            if (i + 1 < audioData.size) {
                val sample = ByteBuffer.wrap(audioData, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                sumSquares += (sample.toLong() * sample.toLong())
            }
        }
        val meanSquare = sumSquares.toDouble() / (audioData.size / 2)
        return Math.sqrt(meanSquare).toFloat()
    }

    private fun calculateFrameRms(audioData: ByteArray, start: Int, endExclusive: Int): Float {
        var sumSquares = 0L
        var count = 0
        for (i in start until endExclusive step 2) {
            if (i + 1 < audioData.size) {
                val sample = ByteBuffer.wrap(audioData, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                sumSquares += (sample.toLong() * sample.toLong())
                count++
            }
        }
        return if (count > 0) Math.sqrt(sumSquares.toDouble() / count).toFloat() else 0f
    }

    private fun detectClipping(audioData: ByteArray): Boolean {
        if (audioData.size < 2) return false
        var clippedCount = 0
        val totalSamples = audioData.size / 2
        for (i in 0 until audioData.size step 2) {
            if (i + 1 < audioData.size) {
                val sample = ByteBuffer.wrap(audioData, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                if (sample == Short.MAX_VALUE || sample == Short.MIN_VALUE) {
                    clippedCount++
                }
            }
        }
        return clippedCount.toFloat() / totalSamples > 0.01f
    }

    private fun estimateSnr(audioData: ByteArray): Float? {
        val frameSize = 400 // 25ms
        val hopSize = 160   // 10ms
        val numFrames = maxOf(1, (audioData.size / 2 - frameSize) / hopSize + 1)

        if (numFrames < 10) return null

        val frameEnergies = DoubleArray(numFrames)
        for (f in 0 until numFrames) {
            val start = f * hopSize * 2
            val end = minOf(start + frameSize * 2, audioData.size)
            var sumSquares = 0L
            var count = 0
            for (i in start until end step 2) {
                if (i + 1 < audioData.size) {
                    val sample = ByteBuffer.wrap(audioData, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                    sumSquares += (sample.toLong() * sample.toLong())
                    count++
                }
            }
            frameEnergies[f] = if (count > 0) sumSquares.toDouble() / count else 0.0
        }

        val sorted = frameEnergies.sortedArray()
        val noiseFloorIdx = (numFrames * 0.1).toInt().coerceAtLeast(1)
        val noiseFloor = sorted.take(noiseFloorIdx).average()
        val signalPower = sorted.average()

        if (noiseFloor <= 0) return null
        return (10.0 * Math.log10(signalPower / noiseFloor)).toFloat()
    }
}

/**
 * WebRTC VAD wrapper.
 * This is a simplified Java port of WebRTC VAD.
 * For production, use the official WebRTC VAD AAR or JNI wrapper.
 */
class WebRtcVad {
    companion object {
        private const val SAMPLE_RATE_8KHZ = 8000
        private const val SAMPLE_RATE_16KHZ = 16000
        private const val SAMPLE_RATE_32KHZ = 32000
        private const val SAMPLE_RATE_48KHZ = 48000
    }

    private var mode = 2 // 0-3, higher = more aggressive

    fun setMode(mode: Int) {
        this.mode = mode.coerceIn(0, 3)
    }

    /**
     * Check if frame contains speech.
     * This is a SIMPLIFIED energy-based VAD as a placeholder.
     * REPLACE with actual WebRTC VAD (JNI or Java port) for production.
     */
    fun isSpeech(frame: ByteArray, sampleRate: Int): Boolean {
        // Validate frame size (must be 10, 20, or 30ms)
        val frameSizeMs = (frame.size / 2) * 1000 / sampleRate
        if (frameSizeMs !in setOf(10, 20, 30)) {
            return false
        }

        // Simple energy-based VAD (PLACEHOLDER)
        // In production, use actual WebRTC VAD
        var sumSquares = 0L
        for (i in 0 until frame.size step 2) {
            if (i + 1 < frame.size) {
                val sample = ByteBuffer.wrap(frame, i, 2).order(ByteOrder.LITTLE_ENDIAN).short
                sumSquares += (sample.toLong() * sample.toLong())
            }
        }
        val rms = Math.sqrt(sumSquares.toDouble() / (frame.size / 2))

        // Threshold based on mode
        val threshold = when (mode) {
            0 -> 200.0  // Least aggressive
            1 -> 400.0
            2 -> 600.0
            3 -> 800.0  // Most aggressive
            else -> 600.0
        }

        return rms > threshold
    }
}