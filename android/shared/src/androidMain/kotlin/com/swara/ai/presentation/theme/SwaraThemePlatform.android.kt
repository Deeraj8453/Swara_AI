package com.swara.ai.presentation.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * SwaraThemePlatform.android.kt
 *
 * Android actual implementations of the theme expect functions.
 */

@Composable
actual fun isSystemDark(): Boolean = isSystemInDarkTheme()

@Composable
actual fun platformColorScheme(darkTheme: Boolean): ColorScheme {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> SwaraDarkColorScheme
        else -> SwaraLightColorScheme
    }
}
