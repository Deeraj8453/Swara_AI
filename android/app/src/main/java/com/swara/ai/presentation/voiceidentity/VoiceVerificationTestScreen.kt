package com.swara.ai.presentation.voiceidentity

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.koin.androidx.compose.koinViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.navigation.NavController
import com.swara.ai.domain.voice.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * VoiceVerificationTestScreen.kt
 *
 * Screen for testing voice verification.
 * Records a short sample and verifies against enrolled profile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceVerificationTestScreen(
    navController: NavController,
    viewModel: VoiceIdentityViewModel = koinViewModel()
) {
    val ownerIdentityState by viewModel.ownerIdentityState.collectAsState()
    val isVerifying by viewModel.isVerifying.collectAsState()
    val context = LocalContext.current

    // Recording state
    var audioRecord by remember { mutableStateOf<AudioRecord?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordedAudio by remember { mutableStateOf<ByteArray?>(null) }
    val recordingScope = remember { CoroutineScope(Job() + Dispatchers.IO) }

    // Audio visualizer state
    var audioAmplitude by remember { mutableStateOf(0f) }
    var visualizerJob by remember { mutableStateOf<Job?>(null) }

    // Audio configuration
    val SAMPLE_RATE = 16000
    val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    val VERIFICATION_DURATION_MS = 3000L // 3 seconds

    // Result state
    var verificationResult by remember { mutableStateOf<String?>(null) }
    var verificationConfidence by remember { mutableStateOf<Float?>(null) }

    fun stopAndVerify() {
        if (!isRecording) return

        recordingScope.launch(Dispatchers.IO) {
            try {
                val recorder = audioRecord
                audioRecord = null
                isRecording = false
                visualizerJob?.cancel()

                recorder?.apply {
                    stop()
                    release()
                }

                val audioBytes = recordedAudio ?: return@launch
                recordedAudio = null

                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    val result = viewModel.captureAndVerifySpeaker()
                    when (result) {
                        is OwnerIdentityState.VerifiedOwner -> {
                            verificationResult = "VERIFIED OWNER"
                            verificationConfidence = result.confidence
                        }
                        is OwnerIdentityState.LowConfidence -> {
                            verificationResult = "LOW CONFIDENCE"
                            verificationConfidence = result.confidence
                        }
                        is OwnerIdentityState.UnknownSpeaker -> {
                            verificationResult = "UNKNOWN SPEAKER"
                            verificationConfidence = result.confidence
                        }
                        is OwnerIdentityState.EnrollmentRequired -> {
                            verificationResult = "NOT ENROLLED"
                        }
                        is OwnerIdentityState.Error -> {
                            verificationResult = "ERROR: ${result.message}"
                        }
                        else -> {
                            verificationResult = "RESULT: ${result}"
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("VoiceVerificationTest", "Failed to stop/verify", e)
                isRecording = false
                verificationResult = "Error: ${e.message}"
            }
        }
    }

    fun stopRecording() {
        if (isRecording) {
            recordingScope.launch(Dispatchers.IO) {
                try {
                    val recorder = audioRecord
                    audioRecord = null
                    isRecording = false
                    visualizerJob?.cancel()
                    recorder?.apply {
                        stop()
                        release()
                    }
                    recordedAudio = null
                } catch (e: Exception) {
                    Log.e("VoiceVerificationTest", "Failed to stop recording", e)
                }
            }
        }
    }

    fun startVisualizer(recorder: AudioRecord) {
        visualizerJob = recordingScope.launch(Dispatchers.Main) {
            val buffer = ShortArray(160) // 10ms at 16kHz
            while (isRecording) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    var max = 0
                    for (i in 0 until read) {
                        if (Math.abs(buffer[i].toInt()) > max) {
                            max = Math.abs(buffer[i].toInt())
                        }
                    }
                    audioAmplitude = (max / 32768f).coerceIn(0f, 1f)
                }
                kotlinx.coroutines.delay(10)
            }
            audioAmplitude = 0f
        }
    }

    fun captureVerificationAudio(recorder: AudioRecord) {
        recordingScope.launch(Dispatchers.IO) {
            val buffer = ByteArray(SAMPLE_RATE * 2 * (VERIFICATION_DURATION_MS / 1000).toInt())
            var totalRead = 0

            while (isRecording && totalRead < buffer.size) {
                val remaining = buffer.size - totalRead
                val read = recorder.read(buffer, totalRead, remaining.coerceAtMost(4096))
                if (read > 0) {
                    totalRead += read
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                    Log.e("VoiceVerificationTest", "AudioRecord read error: $read")
                    break
                }
            }

            if (totalRead > 0) {
                recordedAudio = buffer.copyOf(totalRead)
            }

            if (isRecording) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    stopAndVerify()
                }
            }
        }
    }

    fun startRecording() {
        if (isRecording) return
        verificationResult = null
        verificationConfidence = null

        recordingScope.launch(Dispatchers.IO) {
            try {
                val minBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT
                )
                val bufferSize = maxOf(minBufferSize, SAMPLE_RATE * 2 * 4) // 4 seconds buffer

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize
                )

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioRecord failed to initialise")
                }

                audioRecord = recorder
                recorder.startRecording()
                isRecording = true
                recordedAudio = null

                // Capture audio cleanly from single reader (no concurrent AudioRecord reads)
                captureVerificationAudio(recorder)
            } catch (e: Exception) {
                Log.e("VoiceVerificationTest", "Failed to start recording", e)
                isRecording = false
            }
        }
    }


    // Cleanup on leave
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            stopRecording()
            visualizerJob?.cancel()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.material3.IconButton(onClick = { navController.popBackStack() }) {
                androidx.compose.material3.Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text("Voice Verification Test", style = MaterialTheme.typography.headlineMedium)
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Current Identity State
        IdentityModeIndicator(ownerIdentityState = ownerIdentityState)

        Spacer(modifier = Modifier.height(24.dp))

        // Test Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(24.dp)) {
                // Instruction
                Text(
                    text = "Speak naturally for 3 seconds to test verification",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))

                // Audio visualizer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.height((50.dp * audioAmplitude).coerceAtLeast(4.dp)),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width((100.dp * audioAmplitude).coerceAtLeast(20.dp))
                                    .height(8.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (isRecording) "Recording... Speak now" else if (isVerifying) "Verifying..." else "Tap to start verification test",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))

                // Action button
                if (isRecording) {
                    Button(
                        onClick = { stopAndVerify() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Stop & Verify")
                    }
                } else if (isVerifying) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Button(
                        onClick = { startRecording() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Start Verification Test")
                    }
                }

                // Result display
                verificationResult?.let { result ->
                    Spacer(modifier = Modifier.height(16.dp))
                    VerificationResultCard(
                        result = result,
                        confidence = verificationConfidence
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Info
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("About Verification", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "• This tests if Swara recognizes your enrolled voice\n" +
                           "• High confidence (≥75%): Full access granted\n" +
                           "• Medium confidence (50-75%): Limited access, step-up for sensitive actions\n" +
                           "• Low confidence (<50%): Public mode only\n" +
                           "• Results are not stored - this is a test only",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun VerificationResultCard(result: String, confidence: Float?) {
    val (color: Color, icon: ImageVector) = when {
        result.contains("VERIFIED OWNER") -> Pair<Color, ImageVector>(MaterialTheme.colorScheme.tertiary, Icons.Default.Check)
        result.contains("LOW CONFIDENCE") -> Pair<Color, ImageVector>(MaterialTheme.colorScheme.secondary, Icons.Default.Warning)
        result.contains("UNKNOWN SPEAKER") -> Pair<Color, ImageVector>(MaterialTheme.colorScheme.error, Icons.Default.Clear)
        result.contains("NOT ENROLLED") -> Pair<Color, ImageVector>(MaterialTheme.colorScheme.onSurfaceVariant, Icons.Default.Info)
        else -> Pair<Color, ImageVector>(MaterialTheme.colorScheme.error, Icons.Default.Warning)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.1f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "Result",
                    tint = color,
                    modifier = Modifier.size(24.dp).padding(end = 8.dp)
                )
                Text(
                    text = result,
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
            confidence?.let { conf ->
                Spacer(modifier = Modifier.height(8.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                    ) {
                        Text("Confidence", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${String.format("%.1f%%", conf * 100)}", style = MaterialTheme.typography.bodySmall, color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = conf,
                        modifier = Modifier.fillMaxWidth(),
                        color = color,
                        trackColor = color.copy(alpha = 0.2f)
                    )
                }
            }
        }
    }
}