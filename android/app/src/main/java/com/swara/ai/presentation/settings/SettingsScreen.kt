package com.swara.ai.presentation.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SystemIntentsRepository
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack

val supportedLanguages = listOf(
    "en-US" to "English (US)",
    "hi-IN" to "Hindi (India)",
    "kn-IN" to "Kannada (India)",
    "ta-IN" to "Tamil (India)",
    "te-IN" to "Telugu (India)",
    "ml-IN" to "Malayalam (India)",
    "mr-IN" to "Marathi (India)",
    "gu-IN" to "Gujarati (India)",
    "bn-IN" to "Bengali (India)",
    "pa-IN" to "Punjabi (India)",
    "ur-IN" to "Urdu (India)",
    "fr-FR" to "French (France)",
    "es-ES" to "Spanish (Spain)",
    "de-DE" to "German (Germany)",
    "ja-JP" to "Japanese (Japan)"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    billingRepository: BillingRepository,
    systemIntentsRepository: SystemIntentsRepository,
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val isProUser = billingRepository.isProUser.collectAsState(initial = false)
    val preferredLang by viewModel.preferredLanguage.collectAsState()
    val autoDetect by viewModel.autoDetectLanguage.collectAsState()
    val speechRate by viewModel.speechRate.collectAsState()
    val voicePitch by viewModel.voicePitch.collectAsState()
    
    var langDropdownExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // Voice & Language Section
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Voice & Language", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto Detect Language", modifier = Modifier.weight(1f))
                    Switch(checked = autoDetect, onCheckedChange = { viewModel.setAutoDetectLanguage(it) })
                }
                
                if (!autoDetect) {
                    Spacer(modifier = Modifier.height(8.dp))
                    ExposedDropdownMenuBox(
                        expanded = langDropdownExpanded,
                        onExpandedChange = { langDropdownExpanded = !langDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = supportedLanguages.find { it.first == preferredLang }?.second ?: preferredLang,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Preferred Language") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langDropdownExpanded) },
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(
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
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                Text("Speech Rate: ${String.format("%.1f", speechRate)}x")
                Slider(
                    value = speechRate,
                    onValueChange = { viewModel.setSpeechRate(it) },
                    valueRange = 0.5f..2.0f
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                Text("Voice Pitch: ${String.format("%.1f", voicePitch)}")
                Slider(
                    value = voicePitch,
                    onValueChange = { viewModel.setVoicePitch(it) },
                    valueRange = 0.5f..2.0f
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // Floating Widget Section
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Floating Widget", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                
                val context = androidx.compose.ui.platform.LocalContext.current
                val isOverlayGranted = remember { 
                    mutableStateOf(android.provider.Settings.canDrawOverlays(context)) 
                }
                
                val overlayPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
                ) {
                    isOverlayGranted.value = android.provider.Settings.canDrawOverlays(context)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Overlay Widget")
                        Text(
                            text = "Access Swara from any app",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isOverlayGranted.value,
                        onCheckedChange = { checked ->
                            if (checked && !android.provider.Settings.canDrawOverlays(context)) {
                                val intent = android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:${context.packageName}")
                                )
                                overlayPermissionLauncher.launch(intent)
                            } else if (checked) {
                                val intent = android.content.Intent(context, com.swara.ai.service.FloatingWidgetService::class.java)
                                context.startService(intent)
                            } else {
                                val intent = android.content.Intent(context, com.swara.ai.service.FloatingWidgetService::class.java)
                                context.stopService(intent)
                            }
                        }
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // Account & Help Section
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (isProUser.value) {
                    Text("Pro Subscription Active ✅", color = MaterialTheme.colorScheme.primary)
                } else {
                    Button(onClick = { /* Launch Billing */ }) {
                        Text("Upgrade to Pro")
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                OutlinedButton(onClick = {
                    systemIntentsRepository.launchSmsApp("support@swara.ai", "Feedback: ")
                }) {
                    Text("Send Feedback")
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                TextButton(onClick = { /* Open Web Page */ }) {
                    Text("Help Center")
                }
            }
        }
    }
}
