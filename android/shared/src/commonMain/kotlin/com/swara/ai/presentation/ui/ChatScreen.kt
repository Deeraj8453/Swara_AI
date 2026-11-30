package com.swara.ai.presentation.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.swara.ai.presentation.chat.IdentityMode
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.swara.ai.presentation.chat.ChatMessage
import com.swara.ai.presentation.chat.ChatPresenter
import com.swara.ai.presentation.chat.ConnectionState
import com.swara.ai.presentation.chat.ConversationState
import com.swara.ai.presentation.permissions.rememberPermissionController
import com.swara.ai.presentation.platform.rememberPlatformHaptics

private val primaryVoiceLanguages = listOf(
    "en-US" to "English",
    "kn-IN" to "ಕನ್ನಡ",
    "hi-IN" to "हिन्दी",
    "ta-IN" to "தமிழ்",
    "te-IN" to "తెలుగు",
    "ml-IN" to "മലയാളം"
)

private val samplePrompts = listOf(
    "Remind me to pay the electricity bill tomorrow at 10 AM." to "EN Reminder",
    "Naale 10 AM ge electricity bill pay maadoke remind maadu" to "Kanglish Reminder",
    "What are my reminders?" to "List Reminders",
    "Change that reminder to 11 AM" to "Follow-up Reschedule",
    "Translate 'Good morning' into Tamil." to "Tamil Translation",
    "ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ನನಗೆ ನೆನಪಿಸು." to "ಕನ್ನಡ ರಿಮೈಂಡರ್",
    "मुझे कल सुबह सात बजे याद दिलाना।" to "हिंदी रिमाइंडर",
    "Create a note: project meeting at 5 PM." to "Quick Note"
)

/**
 * ChatScreen.kt
 *
 * Shared Compose Multiplatform Voice & Chat Assistant Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    presenter: ChatPresenter,
    onNavigateBack: () -> Unit
) {
    val messages by presenter.messages.collectAsState()
    val inputText by presenter.inputText.collectAsState()
    val conversationState by presenter.conversationState.collectAsState()
    val connectionState by presenter.connectionState.collectAsState()
    val partialTranscript by presenter.partialTranscript.collectAsState()
    val preferredLanguage by presenter.preferredLanguage.collectAsState()
    val voiceError by presenter.voiceError.collectAsState()
    val handsFreeLoop by presenter.handsFreeVoiceLoop.collectAsState()
    val identityMode by presenter.identityMode.collectAsState()
    val ownerVoiceLockEnabled by presenter.ownerVoiceLockEnabled.collectAsState()

    var showKeyboard by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val haptics = rememberPlatformHaptics()
    val permissionController = rememberPermissionController()

    val triggerMicOrInterrupt: () -> Unit = {
        if (conversationState == ConversationState.SPEAKING) {
            haptics.heavyTap()
            presenter.interrupt()
        } else if (permissionController.hasMicrophonePermission()) {
            haptics.heavyTap()
            presenter.toggleListening()
        } else {
            permissionController.requestMicrophonePermission(
                onGranted = {
                    haptics.heavyTap()
                    presenter.toggleListening()
                },
                onDenied = {
                    presenter.onMicrophonePermissionDenied()
                }
            )
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("SWARA AI", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = when (identityMode) {
                                IdentityMode.OWNER -> "Owner Verified • Hands-Free Voice"
                                IdentityMode.DENIED, IdentityMode.LIMITED -> "Locked • Phone Owner Only"
                                IdentityMode.STEP_UP_REQUIRED -> "Owner Step-Up Required"
                                else -> if (connectionState == ConnectionState.CONNECTED) {
                                    "Voice Assistant • Owner Lock ${if (ownerVoiceLockEnabled) "ON" else "OFF"}"
                                } else {
                                    "Voice Ready • HTTP/Offline Sync"
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (identityMode == IdentityMode.DENIED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.Close, contentDescription = "Back")
                    }
                },
                actions = {
                    AssistChip(
                        onClick = { presenter.setOwnerVoiceLock(!ownerVoiceLockEnabled) },
                        label = { Text(if (ownerVoiceLockEnabled) "Owner Lock" else "Open") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = "Owner Voice Lock",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    IconButton(onClick = { showKeyboard = !showKeyboard }) {
                        Icon(Icons.Default.Keyboard, contentDescription = "Toggle Keyboard")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            if (showKeyboard) {
                ChatInputBar(
                    inputText = inputText,
                    conversationState = conversationState,
                    onTextChanged = presenter::onInputTextChanged,
                    onSend = {
                        haptics.lightTap()
                        presenter.sendTextMessage()
                    },
                    onMicToggle = triggerMicOrInterrupt,
                    onInterrupt = {
                        haptics.heavyTap()
                        presenter.interrupt()
                    }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // ── Language Selector + Continuous Voice Loop ────────────────────
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "hands_free_loop") {
                    FilterChip(
                        selected = handsFreeLoop,
                        onClick = { presenter.setHandsFreeVoiceLoop(!handsFreeLoop) },
                        label = { Text(if (handsFreeLoop) "Voice Loop: ON" else "Voice Loop: OFF") },
                        leadingIcon = {
                            Icon(Icons.Default.Loop, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
                items(primaryVoiceLanguages, key = { it.first }) { (tag, label) ->
                    FilterChip(
                        selected = preferredLanguage.startsWith(tag.substringBefore("-"), ignoreCase = true),
                        onClick = { presenter.selectLanguage(tag) },
                        label = { Text(label) }
                    )
                }
            }

            // ── Voice / Permission Feedback Banner ──────────────────────────
            voiceError?.let { errorMsg ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { presenter.clearVoiceError() }) {
                            Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            // ── Hero Siri / ChatGPT Animated Voice Orb ───────────────────────
            SiriVoiceOrbSection(
                state = conversationState,
                partialTranscript = partialTranscript,
                compact = messages.isNotEmpty(),
                onOrbClick = triggerMicOrInterrupt
            )

            if (messages.isEmpty()) {
                EmptyStateMessage(
                    onPromptClick = { prompt -> presenter.sendQuickPrompt(prompt) }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { message ->
                        ChatBubble(
                            message = message,
                            onRetry = { presenter.retryLastMessage() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SiriVoiceOrbSection(
    state: ConversationState,
    partialTranscript: String,
    compact: Boolean,
    onOrbClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice_orb")
    val isActive = state == ConversationState.LISTENING ||
        state == ConversationState.SPEAKING ||
        state == ConversationState.THINKING ||
        state == ConversationState.STREAMING

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = if (isActive) 0.94f else 1.0f,
        targetValue = if (isActive) 1.12f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isActive) 700 else 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val orbSize = if (compact) 74.dp else 128.dp
    val ringSize = if (compact) 94.dp else 160.dp

    val statusLabel = when (state) {
        ConversationState.LISTENING -> if (partialTranscript.isNotBlank()) "\"$partialTranscript\"" else "Listening… Speak now"
        ConversationState.TRANSCRIBING -> "Understanding your voice…"
        ConversationState.THINKING, ConversationState.STREAMING -> "Thinking…"
        ConversationState.SPEAKING -> "Speaking aloud… Tap orb to Stop"
        ConversationState.INTERRUPTED -> "Stopped"
        ConversationState.ERROR -> "Couldn't catch that — Tap to Speak"
        else -> "Tap Orb & Speak"
    }

    val coreColors = when (state) {
        ConversationState.LISTENING -> listOf(Color(0xFF38BDF8), Color(0xFF0284C7))
        ConversationState.SPEAKING -> listOf(Color(0xFF34D399), Color(0xFF059669))
        ConversationState.THINKING, ConversationState.STREAMING -> listOf(Color(0xFFA78BFA), Color(0xFF6366F1))
        ConversationState.ERROR -> listOf(Color(0xFFF87171), Color(0xFFDC2626))
        else -> listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 8.dp else 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(ringSize)
                .clickable(onClick = onOrbClick)
                .semantics { contentDescription = statusLabel }
        ) {
            Box(
                modifier = Modifier
                    .size(ringSize)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(coreColors.first().copy(alpha = if (isActive) 0.24f else 0.12f))
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(orbSize)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(coreColors))
            ) {
                Icon(
                    imageVector = when (state) {
                        ConversationState.SPEAKING -> Icons.Default.Stop
                        ConversationState.LISTENING -> Icons.Default.GraphicEq
                        else -> Icons.Default.Mic
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (compact) 30.dp else 46.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = statusLabel,
            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
    }
}

@Composable
private fun ColumnScope.EmptyStateMessage(
    onPromptClick: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .weight(1f),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Tap the mic and speak in Kannada, Hindi, Tamil, Telugu, Malayalam, or English",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Or try one of these voice commands:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            samplePrompts.forEach { (prompt, hint) ->
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPromptClick(prompt) }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(prompt, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ConversationStateIndicator(
    state: ConversationState,
    partialTranscript: String
) {
    if (state == ConversationState.IDLE || state == ConversationState.COMPLETED) return

    val label = when (state) {
        ConversationState.LISTENING -> if (partialTranscript.isNotBlank()) partialTranscript else "Listening… Speak now"
        ConversationState.TRANSCRIBING -> "Understanding speech…"
        ConversationState.THINKING -> "Thinking…"
        ConversationState.STREAMING -> "Responding…"
        ConversationState.SPEAKING -> "Speaking…"
        ConversationState.INTERRUPTED -> "Stopped"
        ConversationState.ERROR -> "Try speaking again"
        ConversationState.OFFLINE -> "Offline — saved locally"
        ConversationState.RECONNECTING -> "Reconnecting…"
        else -> ""
    }

    val bgColor = when (state) {
        ConversationState.LISTENING, ConversationState.TRANSCRIBING -> MaterialTheme.colorScheme.primaryContainer
        ConversationState.THINKING, ConversationState.STREAMING -> MaterialTheme.colorScheme.secondaryContainer
        ConversationState.SPEAKING -> MaterialTheme.colorScheme.tertiaryContainer
        ConversationState.ERROR, ConversationState.OFFLINE -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Surface(
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Status: $label" }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (state == ConversationState.THINKING ||
                state == ConversationState.STREAMING ||
                state == ConversationState.SPEAKING
            ) {
                ThinkingDotsAnimation()
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = if (state == ConversationState.THINKING) FontStyle.Italic else FontStyle.Normal
            )
        }
    }
}

@Composable
fun ThinkingDotsAnimation() {
    val infiniteTransition = rememberInfiniteTransition(label = "thinking")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { index ->
            val scale by infiniteTransition.animateFloat(
                initialValue = 0.5f,
                targetValue = 1.2f,
                animationSpec = infiniteRepeatable(
                    animation = tween(400, delayMillis = index * 133, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot$index"
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .scale(scale)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSecondaryContainer)
            )
        }
    }
}

@Composable
fun ChatBubble(message: ChatMessage, onRetry: () -> Unit = {}) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (!isUser && message.agentSteps.isNotEmpty()) {
                    message.agentSteps.forEach { step ->
                        Text(
                            text = "✓ $step",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    if (message.content.isNotBlank()) Spacer(Modifier.height(4.dp))
                }

                if (message.content.isNotBlank() || isUser) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics {
                            contentDescription = "${if (isUser) "You" else "Swara"}: ${message.content}"
                        }
                    )
                }

                if (message.isStreaming) {
                    Spacer(Modifier.height(4.dp))
                    ThinkingDotsAnimation()
                }

                if (message.isError && !isUser) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onRetry) {
                        Text("Retry", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
fun ChatInputBar(
    inputText: String,
    conversationState: ConversationState,
    onTextChanged: (String) -> Unit,
    onSend: () -> Unit,
    onMicToggle: () -> Unit,
    onInterrupt: () -> Unit
) {
    Surface(
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onTextChanged,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Speak or type to Swara…") },
                maxLines = 4,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() })
            )

            val isSpeaking = conversationState == ConversationState.SPEAKING
            val isListening = conversationState == ConversationState.LISTENING

            FilledIconButton(
                onClick = { if (isSpeaking) onInterrupt() else onMicToggle() },
                modifier = Modifier
                    .size(54.dp)
                    .semantics {
                        contentDescription = when {
                            isSpeaking -> "Interrupt Swara"
                            isListening -> "Stop listening"
                            else -> "Start voice input"
                        }
                    },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = when {
                        isSpeaking -> MaterialTheme.colorScheme.error
                        isListening -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                )
            ) {
                Icon(
                    imageVector = when {
                        isSpeaking -> Icons.Default.Stop
                        isListening -> Icons.Default.MicOff
                        else -> Icons.Default.Mic
                    },
                    contentDescription = null
                )
            }

            if (inputText.isNotBlank()) {
                FilledIconButton(
                    onClick = onSend,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "Send message" }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                }
            }
        }
    }
}
