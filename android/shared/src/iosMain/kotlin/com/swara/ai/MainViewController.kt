package com.swara.ai

import androidx.compose.ui.window.ComposeUIViewController
import com.swara.ai.presentation.theme.SwaraTheme
import com.swara.ai.presentation.ui.ChatScreen

/**
 * MainViewController.kt
 *
 * Entry point for the iOS app via Compose Multiplatform.
 * Called from ContentView.swift as:
 *   MainViewControllerKt.MainViewController()
 */
fun MainViewController(presenter: com.swara.ai.presentation.chat.ChatPresenter) =
    ComposeUIViewController {
        SwaraTheme {
            ChatScreen(
                presenter = presenter,
                onNavigateBack = { /* handled by iOS navigation */ }
            )
        }
    }
