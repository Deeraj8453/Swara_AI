package com.swara.ai.presentation.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SystemIntentsRepository
import com.swara.ai.domain.voice.VoiceIdentityStatus
import com.swara.ai.presentation.voiceidentity.VoiceIdentityViewModel
import org.koin.androidx.compose.koinViewModel

val supportedLanguages = listOf(
    "en-US" to "English (India / US)",
    "hi-IN" to "हिन्दी — Hindi (India)",
    "kn-IN" to "ಕನ್ನಡ — Kannada (India)",
    "ta-IN" to "தமிழ் — Tamil (India)",
    "te-IN" to "తెలుగు — Telugu (India)",
    "ml-IN" to "മലയാളം — Malayalam (India)",
    "mr-IN" to "मराठी — Marathi (India)"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    billingRepository: BillingRepository,
    systemIntentsRepository: SystemIntentsRepository,
    onNavigateBack: () -> Unit,
    onNavigateToVoiceIdentity: () -> Unit = {},
    onNavigateToWakeWord: () -> Unit = {},
    onNavigateToDevices: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    viewModel: SettingsViewModel = koinViewModel(),
    voiceIdentityViewModel: VoiceIdentityViewModel = koinViewModel()
) {
    val preferredLang by viewModel.preferredLanguage.collectAsState()
    val autoDetect by viewModel.autoDetectLanguage.collectAsState()
    val ttsEnabled by viewModel.ttsEnabled.collectAsState()
    val speechRate by viewModel.speechRate.collectAsState()
    val voicePitch by viewModel.voicePitch.collectAsState()
    val memoryConsent by viewModel.saveMemoryConsent.collectAsState()
    val currentServerUrl by viewModel.backendBaseUrl.collectAsState()
    val health by viewModel.healthStatus.collectAsState()
    val actionMsg by viewModel.actionMessage.collectAsState()
    val loggedOut by viewModel.loggedOut.collectAsState()
    val voiceIdentityStatus by voiceIdentityViewModel.voiceIdentityStatus.collectAsState()

    var serverUrlDraft by remember(currentServerUrl) { mutableStateOf(currentServerUrl) }
    var langDropdownExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(loggedOut) {
        if (loggedOut) onLoggedOut()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            actionMsg?.let { msg ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.clearMessage() }) { Text("OK") }
                    }
                }
            }

            // ── Language & Speech ────────────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Multilingual Voice", style = MaterialTheme.typography.titleMedium)

                    Box(modifier = Modifier.fillMaxWidth()) {
                        val langLabel = supportedLanguages.find { it.first == preferredLang }?.second ?: preferredLang
                        OutlinedButton(
                            onClick = { langDropdownExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Assistant Language: $langLabel")
                        }
                        DropdownMenu(
                            expanded = langDropdownExpanded,
                            onDismissRequest = { langDropdownExpanded = false }
                        ) {
                            supportedLanguages.forEach { (code, name) ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        viewModel.setPreferredLanguage(code)
                                        langDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Detect Spoken Script", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Detect Kannada, Hindi, Tamil, Telugu, Malayalam, or English automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = autoDetect, onCheckedChange = { viewModel.setAutoDetectLanguage(it) })
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Spoken Voice Replies (TTS)", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Read Swara responses aloud",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = ttsEnabled, onCheckedChange = { viewModel.setTtsEnabled(it) })
                    }

                    Text("Speech Rate: ${String.format("%.1fx", speechRate)}", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = speechRate,
                        onValueChange = { viewModel.setSpeechRate(it) },
                        valueRange = 0.6f..1.8f
                    )

                    Text("Voice Pitch: ${String.format("%.1f", voicePitch)}", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = voicePitch,
                        onValueChange = { viewModel.setVoicePitch(it) },
                        valueRange = 0.6f..1.5f
                    )

                    OutlinedButton(
                        onClick = { viewModel.testVoiceOutput(preferredLang) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.VolumeUp, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Test Voice Output")
                    }
                }
            }

            // ── Backend Server Connection ────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Backend Connection", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = serverUrlDraft,
                        onValueChange = { serverUrlDraft = it },
                        label = { Text("Server Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = when {
                            health == null -> "Checking server..."
                            health!!.reachable -> "Connected • Mode: ${health!!.mode} • Gemini configured: ${health!!.aiConfigured}"
                            else -> "Offline / Unreachable: ${health!!.message}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (health?.reachable == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.saveBackendBaseUrl(serverUrlDraft) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Save URL") }
                        OutlinedButton(
                            onClick = { viewModel.testConnection() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Test Ping") }
                    }
                }
            }

            // ── Voice Identity & Optional Wake Word ──────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Voice Identity & Security", style = MaterialTheme.typography.titleMedium)
                        VoiceIdentityStatusChip(status = voiceIdentityStatus)
                    }

                    OutlinedButton(
                        onClick = onNavigateToVoiceIdentity,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Manage Voice Identity")
                    }

                    OutlinedButton(
                        onClick = onNavigateToWakeWord,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Wake Word Settings (Optional)")
                    }

                    OutlinedButton(
                        onClick = onNavigateToDevices,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Devices, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Authorized Devices")
                    }
                }
            }

            // ── Privacy & Account ────────────────────────────────────────────
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Memory & Privacy", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Personal Memory Consent", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Allow Swara to remember approved personal preferences",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = memoryConsent, onCheckedChange = { viewModel.setSaveMemoryConsent(it) })
                    }

                    OutlinedButton(
                        onClick = onNavigateToProfile,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Account & Data Controls")
                    }

                    Button(
                        onClick = { viewModel.logout() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.Logout, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceIdentityStatusChip(status: VoiceIdentityStatus) {
    val (label, containerColor) = when (status) {
        is VoiceIdentityStatus.Enrolled -> "Enrolled" to MaterialTheme.colorScheme.tertiaryContainer
        is VoiceIdentityStatus.NotEnrolled -> "Not Enrolled" to MaterialTheme.colorScheme.surfaceVariant
        is VoiceIdentityStatus.Enrolling -> "Enrolling" to MaterialTheme.colorScheme.primaryContainer
        is VoiceIdentityStatus.Disabled -> "Disabled" to MaterialTheme.colorScheme.surfaceVariant
        is VoiceIdentityStatus.Error -> "Error" to MaterialTheme.colorScheme.errorContainer
    }
    SuggestionChip(
        onClick = {},
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = containerColor)
    )
}
