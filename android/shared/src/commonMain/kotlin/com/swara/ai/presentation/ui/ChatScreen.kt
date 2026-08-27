package com.swara.ai.presentation.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.swara.ai.presentation.chat.ChatMessage
import com.swara.ai.presentation.chat.ChatPresenter
import com.swara.ai.presentation.chat.ConversationState
import com.swara.ai.presentation.chat.ConnectionState
import com.swara.ai.presentation.permissions.rememberPermissionController
import com.swara.ai.presentation.platform.rememberPlatformHaptics
import androidx.compose.material3.TextButton

/**
 * ChatScreen.kt
 *
 * Shared Compose Multiplatform Chat UI.
 * Works on Android, iOS, and future desktop targets.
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
    val activePersonaId by presenter.activePersonaId.collectAsState()
    val availablePersonas = presenter.availablePersonas

    val listState = rememberLazyListState()
    val haptics = rememberPlatformHaptics()

    // Auto-scroll to bottom on new messages
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val permissionController = rememberPermissionController()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Swara", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "AI Engine Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.Close, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            ChatInputBar(
                inputText = inputText,
                conversationState = conversationState,
                onTextChanged = presenter::onInputTextChanged,
                onSend = {
                    haptics.lightTap()
                    presenter.sendTextMessage()
                },
                onMicToggle = {
                    if (permissionController.hasMicrophonePermission()) {
                        haptics.heavyTap()
                        presenter.toggleListening()
                    } else {
                        permissionController.requestMicrophonePermission(
                            onGranted = {
                                haptics.heavyTap()
                                presenter.toggleListening()
                            },
                            onDenied = {
                                // TODO: Show a snackbar or alert if denied
                            }
                        )
                    }
                },
                onInterrupt = {
                    haptics.heavyTap()
                    presenter.interrupt()
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // ── Persona Chips ───────────────────────────────────────────────
            if (availablePersonas.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availablePersonas, key = { it.id }) { persona ->
                        FilterChip(
                            selected = persona.id == activePersonaId,
                            onClick = { presenter.selectPersona(persona.id) },
                            label = { Text("${persona.iconEmoji} ${persona.name}") }
                        )
                    }
                }
            }

            // ── Status Indicator ────────────────────────────────────────────
            ConnectionStateIndicator(state = connectionState)
            ConversationStateIndicator(
                state = conversationState,
                partialTranscript = partialTranscript
            )

            // ── Message List ────────────────────────────────────────────────
            if (messages.isEmpty()) {
                EmptyStateMessage()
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

// ─────────────────────────────────────────────────────────────────────────────
// Empty state
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.EmptyStateMessage() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .weight(1f),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "✦",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "How can I help you today?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Conversation state indicator
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ConversationStateIndicator(
    state: ConversationState,
    partialTranscript: String
) {
    if (state == ConversationState.IDLE || state == ConversationState.COMPLETED) return

    val label = when (state) {
        ConversationState.LISTENING   -> if (partialTranscript.isNotBlank()) partialTranscript else "Listening…"
        ConversationState.TRANSCRIBING-> "Transcribing…"
        ConversationState.THINKING    -> "Thinking…"
        ConversationState.STREAMING   -> "Generating…"
        ConversationState.SPEAKING    -> "Speaking…"
        ConversationState.INTERRUPTED -> "Interrupted"
        ConversationState.ERROR       -> "An error occurred"
        ConversationState.OFFLINE     -> "Offline — check connection"
        ConversationState.RECONNECTING-> "Reconnecting…"
        else -> ""
    }

    val bgColor = when (state) {
        ConversationState.LISTENING, ConversationState.TRANSCRIBING -> MaterialTheme.colorScheme.primaryContainer
        ConversationState.THINKING, ConversationState.STREAMING     -> MaterialTheme.colorScheme.secondaryContainer
        ConversationState.SPEAKING                                   -> MaterialTheme.colorScheme.tertiaryContainer
        ConversationState.ERROR, ConversationState.OFFLINE          -> MaterialTheme.colorScheme.errorContainer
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
                state == ConversationState.SPEAKING) {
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

// ─────────────────────────────────────────────────────────────────────────────
// Thinking / streaming animation
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ThinkingDotsAnimation() {
    val infiniteTransition = rememberInfiniteTransition(label = "thinking")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { index ->
            val scale by infiniteTransition.animateFloat(
                initialValue = 0.5f, targetValue = 1.2f,
                animationSpec = infiniteRepeatable(
                    animation = tween(400, delayMillis = index * 133, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ), label = "dot$index"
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

// ─────────────────────────────────────────────────────────────────────────────
// Chat bubble
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ChatBubble(message: ChatMessage, onRetry: () -> Unit = {}) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp, topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 280.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Agent tool steps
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

                // Message text
                if (message.content.isNotBlank() || isUser) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isUser) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics {
                            contentDescription = "${if (isUser) "You" else "Swara"}: ${message.content}"
                        }
                    )
                }

                // Streaming indicator
                if (message.isStreaming) {
                    Spacer(Modifier.height(4.dp))
                    ThinkingDotsAnimation()
                }

                // Error and Retry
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

// ─────────────────────────────────────────────────────────────────────────────
// Connection state indicator
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ConnectionStateIndicator(state: ConnectionState) {
    if (state == ConnectionState.CONNECTED) return

    val label = when (state) {
        ConnectionState.CONNECTING -> "Connecting..."
        ConnectionState.RECONNECTING -> "Reconnecting..."
        ConnectionState.FAILED -> "Connection Failed"
        ConnectionState.DISCONNECTED -> "Disconnected"
        else -> ""
    }

    val bgColor = if (state == ConnectionState.FAILED || state == ConnectionState.DISCONNECTED) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }

    Surface(
        color = bgColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Bottom input bar
// ─────────────────────────────────────────────────────────────────────────────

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
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onTextChanged,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message Swara…") },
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
                    .size(48.dp)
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
                        else -> MaterialTheme.colorScheme.secondaryContainer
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
