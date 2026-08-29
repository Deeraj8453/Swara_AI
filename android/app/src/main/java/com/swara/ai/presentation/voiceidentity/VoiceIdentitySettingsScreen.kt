package com.swara.ai.presentation.voiceidentity

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.viewmodel.compose.viewModel
import com.swara.ai.domain.auth.StepUpAuthState
import com.swara.ai.domain.voice.*
import com.swara.ai.presentation.util.ModifierExt
import kotlinx.coroutines.launch

/**
 * VoiceIdentitySettingsScreen.kt
 *
 * Settings screen for managing voice identity.
 * Shows enrollment status, verification state, and management options.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceIdentitySettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: VoiceIdentityViewModel = viewModel()
) {
    val context = LocalContext.current
    val status by viewModel.voiceIdentityStatus.collectAsState()
    val verificationState by viewModel.verificationState.collectAsState()
    val ownerIdentityState by viewModel.ownerIdentityState.collectAsState()
    val isEnrolled by viewModel.isEnrolled.collectAsState()
    val isVerifying by viewModel.isVerifying.collectAsState()
    val isOwnerVerified by viewModel.isOwnerVerified.collectAsState()
    val verificationConfidence by viewModel.verificationConfidence.collectAsState()
    val stepUpAuthState by viewModel.stepUpAuthState.collectAsState()

    // Fetch status on first load
    LaunchedEffect(Unit) {
        viewModel.fetchStatus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text("Voice Identity", style = MaterialTheme.typography.headlineMedium)
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Status Card - Enhanced with OwnerIdentityState
        VoiceIdentityStatusCard(
            status = status,
            ownerIdentityState = ownerIdentityState,
            verificationState = verificationState,
            isVerifying = isVerifying,
            isOwnerVerified = isOwnerVerified,
            verificationConfidence = verificationConfidence
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Step-Up Auth Status (if active)
        if (stepUpAuthState != StepUpAuthState.Idle) {
            StepUpAuthStatusCard(stepUpAuthState = stepUpAuthState)
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Actions based on enrollment state
        when {
            !isEnrolled && status is VoiceIdentityStatus.NotEnrolled -> {
                EnrollmentActionCard(
                    onEnable = { navigateToEnrollment() },
                    onLearnMore = { /* Show info dialog */ }
                )
            }
            isEnrolled -> {
                ManagementActionsCard(
                    status = status as VoiceIdentityStatus.Enrolled,
                    onReEnroll = { navigateToEnrollment() },
                    onDisable = { viewModel.deleteVoiceIdentity() },
                    onTestVerification = { navigateToVerificationTest() }
                )
            }
            status is VoiceIdentityStatus.Error -> {
                ErrorStateCard(
                    message = status.message,
                    onRetry = { viewModel.fetchStatus() }
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Privacy & Information
        VoiceIdentityInfoCard()
    }

    // Navigation helpers (would use NavController in real app)
    fun navigateToEnrollment() {
        // navController.navigate("voice_enrollment")
    }

    fun navigateToVerificationTest() {
        // navController.navigate("voice_verification_test")
    }
}

// ─── Sub-Composables ────────────────────────────────────────────────────────

@Composable
fun VoiceIdentityStatusCard(
    status: VoiceIdentityStatus,
    ownerIdentityState: OwnerIdentityState,
    verificationState: VerificationState,
    isVerifying: Boolean,
    isOwnerVerified: Boolean,
    verificationConfidence: Float?
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Voice Identity Status", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = getStatusDescription(status),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OwnerIdentityStatusBadge(
                    ownerIdentityState = ownerIdentityState,
                    isVerifying = isVerifying,
                    confidence = verificationConfidence
                )
            }

            // Identity Mode Indicator
            Spacer(modifier = Modifier.height(12.dp))
            IdentityModeIndicator(ownerIdentityState = ownerIdentityState)

            // Details for enrolled state
            if (status is VoiceIdentityStatus.Enrolled) {
                Spacer(modifier = Modifier.height(16.dp))
                Divider()
                Spacer(modifier = Modifier.height(16.dp))
                EnrolledDetailsRow(status = status)
                
                // Verification confidence
                verificationConfidence?.let { confidence ->
                    Spacer(modifier = Modifier.height(12.dp))
                    VerificationConfidenceBar(confidence = confidence)
                }
            }
        }
    }
}

@Composable
fun OwnerIdentityStatusBadge(
    ownerIdentityState: OwnerIdentityState,
    isVerifying: Boolean,
    confidence: Float?
) {
    val (text, color, icon) = when {
        isVerifying -> Pair("Verifying...", MaterialTheme.colorScheme.primary, androidx.compose.material.icons.Icons.Default.HourglassEmpty)
        ownerIdentityState is OwnerIdentityState.VerifiedOwner -> Pair(
            "Verified Owner ✓ (${String.format("%.0f%%", (confidence ?: 1f) * 100)})",
            MaterialTheme.colorScheme.tertiary,
            androidx.compose.material.icons.Icons.Default.VerifiedUser
        )
        ownerIdentityState is OwnerIdentityState.LowConfidence -> Pair(
            "Low Confidence ⚠ (${String.format("%.0f%%", (confidence ?: 0f) * 100)})",
            MaterialTheme.colorScheme.secondary,
            androidx.compose.material.icons.Icons.Default.Warning
        )
        ownerIdentityState is OwnerIdentityState.UnknownSpeaker -> Pair(
            "Unknown Speaker ✗ (${String.format("%.0f%%", (confidence ?: 0f) * 100)})",
            MaterialTheme.colorScheme.error,
            androidx.compose.material.icons.Icons.Default.PersonOff
        )
        ownerIdentityState is OwnerIdentityState.StepUpRequired -> Pair(
            "Step-Up Required",
            MaterialTheme.colorScheme.secondary,
            androidx.compose.material.icons.Icons.Default.Fingerprint
        )
        ownerIdentityState is OwnerIdentityState.Authenticating -> Pair(
            "Authenticating...",
            MaterialTheme.colorScheme.primary,
            androidx.compose.material.icons.Icons.Default.HourglassEmpty
        )
        ownerIdentityState is OwnerIdentityState.Denied -> Pair(
            "Denied",
            MaterialTheme.colorScheme.error,
            androidx.compose.material.icons.Icons.Default.Block
        )
        ownerIdentityState is OwnerIdentityState.Error -> Pair(
            "Error",
            MaterialTheme.colorScheme.error,
            androidx.compose.material.icons.Icons.Default.Error
        )
        ownerIdentityState is OwnerIdentityState.EnrollmentRequired -> Pair(
            "Enrollment Required",
            MaterialTheme.colorScheme.onSurfaceVariant,
            androidx.compose.material.icons.Icons.Default.Mic
        )
        ownerIdentityState is OwnerIdentityState.Enrolling -> Pair(
            "Enrolling...",
            MaterialTheme.colorScheme.primary,
            androidx.compose.material.icons.Icons.Default.HourglassEmpty
        )
        ownerIdentityState is OwnerIdentityState.Unenrolled -> Pair(
            "Not Enrolled",
            MaterialTheme.colorScheme.onSurfaceVariant,
            androidx.compose.material.icons.Icons.Default.MicOff
        )
        ownerIdentityState is OwnerIdentityState.Verifying -> Pair(
            "Verifying...",
            MaterialTheme.colorScheme.primary,
            androidx.compose.material.icons.Icons.Default.HourglassEmpty
        )
        else -> Pair("Unknown", MaterialTheme.colorScheme.onSurfaceVariant, androidx.compose.material.icons.Icons.Default.Help)
    }

    Row(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .background(color.copy(alpha = 0.15f), androidx.compose.ui.graphics.CornerRadius(16.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "Status",
            tint = color,
            modifier = Modifier.size(16.dp).padding(end = 8.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
        )
    }
}

@Composable
fun IdentityModeIndicator(ownerIdentityState: OwnerIdentityState) {
    val (modeText, modeColor, modeDescription) = when (ownerIdentityState) {
        is OwnerIdentityState.VerifiedOwner -> Triple(
            "OWNER MODE",
            MaterialTheme.colorScheme.tertiary,
            "Full access to personal data, memories, and sensitive actions"
        )
        is OwnerIdentityState.LowConfidence -> Triple(
            "LIMITED MODE",
            MaterialTheme.colorScheme.secondary,
            "Limited personal access — step-up required for sensitive actions"
        )
        is OwnerIdentityState.UnknownSpeaker -> Triple(
            "PUBLIC MODE",
            MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
            "Generic responses only — no access to personal data"
        )
        is OwnerIdentityState.StepUpRequired -> Triple(
            "STEP-UP REQUIRED",
            MaterialTheme.colorScheme.secondary,
            "Biometric authentication needed for sensitive action"
        )
        is OwnerIdentityState.Authenticating -> Triple(
            "AUTHENTICATING...",
            MaterialTheme.colorScheme.primary,
            "Please complete biometric authentication"
        )
        is OwnerIdentityState.Denied -> Triple(
            "ACCESS DENIED",
            MaterialTheme.colorScheme.error,
            ownerIdentityState.reason
        )
        is OwnerIdentityState.Error -> Triple(
            "ERROR",
            MaterialTheme.colorScheme.error,
            ownerIdentityState.message
        )
        else -> Triple(
            "PUBLIC MODE",
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Voice identity not verified — generic responses only"
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = modeColor.copy(alpha = 0.1f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = modeText,
                    style = MaterialTheme.typography.titleSmall,
                    color = modeColor,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = modeDescription,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun VerificationConfidenceBar(confidence: Float) {
    val (color, label) = when {
        confidence >= 0.75f -> Pair(MaterialTheme.colorScheme.tertiary, "High Confidence")
        confidence >= 0.50f -> Pair(MaterialTheme.colorScheme.secondary, "Medium Confidence")
        else -> Pair(MaterialTheme.colorScheme.error, "Low Confidence")
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
        ) {
            Text("Verification Confidence", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${String.format("%.0f%%", confidence * 100)}", style = MaterialTheme.typography.bodySmall, color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        }
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = confidence,
            modifier = Modifier.fillMaxWidth(),
            color = color,
            trackColor = color.copy(alpha = 0.2f)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
fun StepUpAuthStatusCard(stepUpAuthState: StepUpAuthState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Step-Up Authentication", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            
            val (text, color) = when (stepUpAuthState) {
                is StepUpAuthState.Authenticating -> Pair("Authenticating...", MaterialTheme.colorScheme.primary)
                is StepUpAuthState.Succeeded -> Pair("Authentication successful for ${stepUpAuthState.action}", MaterialTheme.colorScheme.tertiary)
                is StepUpAuthState.Failed -> Pair("Authentication failed: ${stepUpAuthState.reason}", MaterialTheme.colorScheme.error)
                is StepUpAuthState.Cancelled -> Pair("Authentication cancelled", MaterialTheme.colorScheme.onSurfaceVariant)
                is StepUpAuthState.Error -> Pair("Error: ${stepUpAuthState.message}", MaterialTheme.colorScheme.error)
                else -> Pair("Ready", MaterialTheme.colorScheme.onSurfaceVariant)
            }
            
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = color
            )
        }
    }
}

@Composable
fun EnrolledDetailsRow(status: VoiceIdentityStatus.Enrolled) {
    Column {
        DetailRow(label = "Provider", value = status.provider)
        DetailRow(label = "Model Version", value = status.modelVersion)
        DetailRow(label = "Enrollment Version", value = status.enrollmentVersion.toString())
        status.qualityScore?.let {
            DetailRow(label = "Quality Score", value = "${String.format("%.0f%%", it * 100)}")
        }
        DetailRow(label = "Samples Collected", value = status.sampleCount.toString())
        status.lastVerifiedAt?.let { timestamp ->
            DetailRow(
                label = "Last Verified",
                value = java.text.SimpleDateFormat("MMM dd, yyyy HH:mm", java.util.Locale.getDefault())
                    .format(java.util.Date(timestamp))
            )
        }
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun EnrollmentActionCard(onEnable: () -> Unit, onLearnMore: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.Mic,
                contentDescription = "Voice",
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text("Enable Voice Identity", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Allow Swara to recognize your voice for personalized, secure access.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onEnable, modifier = Modifier.fillMaxWidth()) {
                Text("Set Up Voice Identity")
            }
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = onLearnMore) {
                Text("Learn More")
            }
        }
    }
}

@Composable
fun ManagementActionsCard(
    status: VoiceIdentityStatus.Enrolled,
    onReEnroll: () -> Unit,
    onDisable: () -> Unit,
    onTestVerification: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Manage Voice Identity", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(16.dp))

            // Test Verification
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Test Verification", style = MaterialTheme.typography.bodyLarge)
                    Text("Verify your voice identity is working", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onTestVerification) {
                    Text("Test")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Divider()
            Spacer(modifier = Modifier.height(16.dp))

            // Re-enroll
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Re-enroll Voice", style = MaterialTheme.typography.bodyLarge)
                    Text("Record new voice samples to update your profile", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onReEnroll) {
                    Text("Re-enroll")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Divider()
            Spacer(modifier = Modifier.height(16.dp))

            // Disable/Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Disable Voice Identity", style = MaterialTheme.typography.bodyLarge)
                    Text("Delete your voice profile and disable verification", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(
                    onClick = onDisable,
                    colors = TextButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Disable")
                }
            }
        }
    }
}

@Composable
fun ErrorStateCard(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.Error,
                contentDescription = "Error",
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text("Unable to Load Status", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onRetry) {
                Text("Retry")
            }
        }
    }
}

@Composable
fun VoiceIdentityInfoCard() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("About Voice Identity", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(12.dp))
            
            InfoRow(
                icon = androidx.compose.material.icons.Icons.Default.Security,
                title = "Secure by Design",
                description = "Voice embeddings are encrypted on-device using Android Keystore. Raw audio is never stored."
            )
            Spacer(modifier = Modifier.height(12.dp))
            Divider()
            Spacer(modifier = Modifier.height(12.dp))
            
            InfoRow(
                icon = androidx.compose.material.icons.Icons.Default.PrivacyTip,
                title = "Privacy First",
                description = "Enrollment is opt-in only. You can disable and delete your voice identity at any time."
            )
            Spacer(modifier = Modifier.height(12.dp))
            Divider()
            Spacer(modifier = Modifier.height(12.dp))
            
            InfoRow(
                icon = androidx.compose.material.icons.Icons.Default.VerifiedUser,
                title = "Step-Up Authentication",
                description = "For sensitive actions, device biometric authentication is required even when voice is verified."
            )
            Spacer(modifier = Modifier.height(12.dp))
            Divider()
            Spacer(modifier = Modifier.height(12.dp))
            
            InfoRow(
                icon = androidx.compose.material.icons.Icons.Default.PersonOff,
                title = "Unknown Speaker Protection",
                description = "When an unknown speaker is detected, only generic interactions are allowed. Private data requires verification."
            )
            Spacer(modifier = Modifier.height(12.dp))
            Divider()
            Spacer(modifier = Modifier.height(12.dp))
            
            InfoRow(
                icon = androidx.compose.material.icons.Icons.Default.Shield,
                title = "Anti-Spoofing (Future)",
                description = "Voice liveness detection will be added to prevent replay/recording attacks. Currently requires step-up for sensitive actions."
            )
        }
    }
}

@Composable
fun InfoRow(icon: androidx.compose.material.icons.filled.ImageVector, title: String, description: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "Icon",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp).padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun getStatusDescription(status: VoiceIdentityStatus): String = when (status) {
    is VoiceIdentityStatus.Enrolled -> "Your voice identity is active and enrolled"
    is VoiceIdentityStatus.NotEnrolled -> "Voice identity is not set up"
    is VoiceIdentityStatus.Disabled -> "Voice identity has been disabled"
    is VoiceIdentityStatus.Error -> "Error: ${status.message}"
    else -> "Enrollment in progress..."
}