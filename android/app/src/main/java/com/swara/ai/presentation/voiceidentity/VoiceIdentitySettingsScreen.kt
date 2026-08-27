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
    val isEnrolled by viewModel.isEnrolled.collectAsState()
    val isVerifying by viewModel.isVerifying.collectAsState()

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

        // Status Card
        VoiceIdentityStatusCard(
            status = status,
            verificationState = verificationState,
            isVerifying = isVerifying
        )

        Spacer(modifier = Modifier.height(24.dp))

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
    verificationState: VerificationState,
    isVerifying: Boolean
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
                StatusBadge(status = status, verificationState = verificationState, isVerifying = isVerifying)
            }

            // Details for enrolled state
            if (status is VoiceIdentityStatus.Enrolled) {
                Spacer(modifier = Modifier.height(16.dp))
                Divider()
                Spacer(modifier = Modifier.height(16.dp))
                EnrolledDetailsRow(status = status)
            }
        }
    }
}

@Composable
fun StatusBadge(
    status: VoiceIdentityStatus,
    verificationState: VerificationState,
    isVerifying: Boolean
) {
    val (text, color) = when {
        isVerifying -> Pair("Verifying...", MaterialTheme.colorScheme.primary)
        status is VoiceIdentityStatus.Enrolled -> when (verificationState) {
            is VerificationState.Verified -> Pair("Verified ✓", MaterialTheme.colorScheme.tertiary)
            is VerificationState.LowConfidence -> Pair("Low Confidence ⚠", MaterialTheme.colorScheme.secondary)
            is VerificationState.UnknownSpeaker -> Pair("Unknown Speaker ✗", MaterialTheme.colorScheme.error)
            else -> Pair("Enrolled", MaterialTheme.colorScheme.primary)
        }
        status is VoiceIdentityStatus.NotEnrolled -> Pair("Not Enrolled", MaterialTheme.colorScheme.onSurfaceVariant)
        status is VoiceIdentityStatus.Disabled -> Pair("Disabled", MaterialTheme.colorScheme.error)
        status is VoiceIdentityStatus.Error -> Pair("Error", MaterialTheme.colorScheme.error)
        else -> Pair("Enrolling...", MaterialTheme.colorScheme.primary)
    }

    Box(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .background(color.copy(alpha = 0.15f), androidx.compose.ui.graphics.CornerRadius(16.dp))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
        )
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