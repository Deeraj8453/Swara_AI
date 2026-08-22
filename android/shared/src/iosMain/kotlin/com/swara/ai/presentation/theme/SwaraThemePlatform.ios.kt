package com.swara.ai.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle

/**
 * SwaraThemePlatform.ios.kt
 *
 * iOS actual implementations of the theme expect functions.
 * Uses UITraitCollection to detect system dark/light mode.
 */

@Composable
actual fun isSystemDark(): Boolean {
    return UITraitCollection.currentTraitCollection.userInterfaceStyle ==
        UIUserInterfaceStyle.UIUserInterfaceStyleDark
}

@Composable
actual fun platformColorScheme(darkTheme: Boolean): ColorScheme {
    return if (darkTheme) SwaraDarkColorScheme else SwaraLightColorScheme
}
