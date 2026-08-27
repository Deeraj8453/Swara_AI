package com.swara.ai.presentation.voiceidentity

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swara.ai.domain.voice.*

/**
 * VoiceVerificationIndicator.kt
 *
 * Composable component showing the current voice verification status.
 * Can be used in the chat UI, floating widget, or any voice interaction surface.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceVerificationIndicator(
    verificationState: VerificationState,
    modifier: Modifier = Modifier,
    size: VoiceIndicatorSize = VoiceIndicatorSize.Medium,
    showLabel: Boolean = true
) {
    val (icon, label, color, isAnimating) = getIndicatorData(verificationState)
    
    val animatedColor by animateColorAsState(
        targetValue = color,
        label = "verification_color"
    )
    
    val animatedScale by animateFloatAsState(
        targetValue = if (isAnimating) 1.1f else 1.0f,
        label = "verification_scale"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
            }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
        ) {
            // Status icon with pulse animation for active states
            Box(
                modifier = Modifier
                    .size(size.iconSize)
                    .graphicsLayer {
                        if (isAnimating) {
                            // Pulse animation handled by scale
                        }
                    }
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = animatedColor,
                    modifier = Modifier
                        .size(size.iconSize)
                        .align(Alignment.Center)
                )
                
                // Pulse ring for active verification
                if (isAnimating) {
                    PulseRing(
                        color = animatedColor,
                        size = size.iconSize
                    )
                }
            }
            
            // Label
            if (showLabel) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = animatedColor.copy(alpha = 0.9f),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
            }
        }
    }
}

/**
 * Compact version for inline use (e.g., in chat messages)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceVerificationCompactIndicator(
    verificationState: VerificationState,
    modifier: Modifier = Modifier
) {
    val (icon, _, color, isAnimating) = getIndicatorData(verificationState)
    val animatedColor by animateColorAsState(targetValue = color)
    
    Icon(
        imageVector = icon,
        contentDescription = "Voice verification: ${verificationState.javaClass.simpleName}",
        tint = animatedColor,
        modifier = modifier.size(16.dp)
            .graphicsLayer {
                scaleX = if (isAnimating) 1.2f else 1.0f
                scaleY = if (isAnimating) 1.2f else 1.0f
            }
    )
}

/**
 * Detailed verification status card for settings/testing
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceVerificationStatusCard(
    verificationState: VerificationState,
    confidence: Float? = null,
    onRetry: (() -> Unit)? = null
) {
    val (_, label, color, _) = getIndicatorData(verificationState)
    val requiresStepUp = when (verificationState) {
        is VerificationState.LowConfidence -> verificationState.requiresStepUp
        is VerificationState.UnknownSpeaker -> true
        is VerificationState.EnrollmentRequired -> true
        else -> false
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
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = getIconForState(verificationState),
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(label, style = MaterialTheme.typography.titleMedium, color = color)
                        confidence?.let {
                            Text(
                                text = "Confidence: ${String.format("%.1f%%", it * 100)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                
                if (requiresStepUp) {
                    OutlinedButton(
                        onClick = { onRetry?.invoke() },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = color
                        )
                    ) {
                        Text("Step-Up Auth")
                    }
                }
            }
            
            if (requiresStepUp) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = getStepUpMessage(verificationState),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ─── Private Helpers ────────────────────────────────────────────────────────

private fun getIndicatorData(state: VerificationState): Pair<androidx.compose.material.icons.filled.ImageVector, String, Color, Boolean> {
    return when (state) {
        is VerificationState.Verified -> 
            Pair(
                androidx.compose.material.icons.Icons.Filled.VerifiedUser,
                "Verified",
                MaterialTheme.colorScheme.tertiary,
                false
            )
        is VerificationState.LowConfidence ->
            Pair(
                androidx.compose.material.icons.Icons.Filled.VerifiedUser,
                "Low Confidence",
                MaterialTheme.colorScheme.secondary,
                false
            )
        is VerificationState.UnknownSpeaker ->
            Pair(
                androidx.compose.material.icons.Icons.Filled.PersonOff,
                "Unknown Speaker",
                MaterialTheme.colorScheme.error,
                false
            )
        is VerificationState.EnrollmentRequired ->
            Pair(
                androidx.compose.material.icons.Icons.Filled.PersonAdd,
                "Enrollment Required",
                MaterialTheme.colorScheme.primary,
                false
            )
        is VerificationState.Unverified ->
            Pair(
                androidx.compose.material.icons.Icons.Filled.Help,
                state.reason,
                MaterialTheme.colorScheme.onSurfaceVariant,
                state.reason == "Verifying..."
            )
        is VerificationState.Error ->
            Pair(
                androidx.compose.material.icons.Icons.Filled.Error,
                "Error",
                MaterialTheme.colorScheme.error,
                false
            )
    }
}

private fun getIconForState(state: VerificationState): androidx.compose.material.icons.filled.ImageVector {
    return when (state) {
        is VerificationState.Verified -> androidx.compose.material.icons.Icons.Filled.VerifiedUser
        is VerificationState.LowConfidence -> androidx.compose.material.icons.Icons.Filled.VerifiedUser
        is VerificationState.UnknownSpeaker -> androidx.compose.material.icons.Icons.Filled.PersonOff
        is VerificationState.EnrollmentRequired -> androidx.compose.material.icons.Icons.Filled.PersonAdd
        is VerificationState.Unverified -> androidx.compose.material.icons.Icons.Filled.Help
        is VerificationState.Error -> androidx.compose.material.icons.Icons.Filled.Error
    }
}

private fun getStepUpMessage(state: VerificationState): String {
    return when (state) {
        is VerificationState.LowConfidence -> 
            "Voice verification confidence is low. Please use fingerprint, face, or PIN to confirm your identity for sensitive actions."
        is VerificationState.UnknownSpeaker ->
            "Speaker not recognized. Please use device authentication to access private features."
        is VerificationState.EnrollmentRequired ->
            "Voice identity not enrolled. Set up Voice Identity in Settings or use device authentication."
        else -> "Additional authentication required."
    }
}

// ─── Animation Helpers ─────────────────────────────────────────────────────

@Composable
private fun PulseRing(
    color: Color,
    size: androidx.compose.ui.unit.Dp
) {
    var animatedAlpha by remember { mutableStateOf(1f) }
    var animatedScale by remember { mutableStateOf(0.5f) }
    
    LaunchedEffect(Unit) {
        while (true) {
            // Pulse out
            animate(1f, 0f, 1000) { alpha -> animatedAlpha = alpha }
            animate(0.5f, 1.5f, 1000) { scale -> animatedScale = scale }
            // Pulse in
            animate(0f, 1f, 500) { alpha -> animatedAlpha = alpha }
            animate(1.5f, 0.5f, 500) { scale -> animatedScale = scale }
            kotlinx.coroutines.delay(500)
        }
    }
    
    val dpSize = size.value
    val maxRadius = (dpSize * animatedScale) / 2
    
    androidx.compose.ui.graphics.Canvas(
        modifier = Modifier
            .size(size)
            .alpha(animatedAlpha)
    ) {
        drawCircle(
            color = color,
            center = androidx.compose.ui.geometry.Offset(dpSize / 2f, dpSize / 2f),
            radius = maxRadius,
            style = androidx.compose.ui.graphics.Stroke(width = 2.dp.toPx())
        )
    }
}

// ─── Size Enum ──────────────────────────────────────────────────────────────

enum class VoiceIndicatorSize(val iconSize: androidx.compose.ui.unit.Dp) {
    Small(16.dp),
    Medium(24.dp),
    Large(32.dp)
}

// ─── Simple animate helper for PulseRing ───────────────────────────────────

private suspend fun animate(
    start: Float, end: Float, duration: Long, onUpdate: (Float) -> Unit
) {
    val startTime = System.currentTimeMillis()
    while (System.currentTimeMillis() - startTime < duration) {
        val progress = (System.currentTimeMillis() - startTime).toFloat() / duration
        val eased = 1f - (1f - progress) * (1f - progress) // ease-out quad
        onUpdate(start + (end - start) * eased)
        kotlinx.coroutines.delay(16)
    }
    onUpdate(end)
}