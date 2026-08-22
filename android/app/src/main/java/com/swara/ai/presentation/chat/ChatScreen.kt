package com.swara.ai.presentation.chat

import androidx.compose.runtime.Composable
import com.swara.ai.presentation.ui.ChatScreen as SharedChatScreen
import org.koin.androidx.compose.koinViewModel

/**
 * ChatScreen.kt
 *
 * Android entry point for the Chat screen.
 * Delegates to the shared Compose Multiplatform [SharedChatScreen].
 */
@Composable
fun ChatScreen(
    onNavigateBack: () -> Unit,
    viewModel: ChatViewModel = koinViewModel()
) {
    SharedChatScreen(
        presenter = viewModel.presenter,
        onNavigateBack = onNavigateBack
    )
}
