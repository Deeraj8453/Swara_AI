package com.swara.ai.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * SwaraColors.kt
 *
 * Swara brand color palette — shared across all platforms.
 */

// Brand palette
val SwaraPurple       = Color(0xFF7C3AED)
val SwaraPurpleLight  = Color(0xFFEDE9FE)
val SwaraIndigo       = Color(0xFF4338CA)
val SwaraSurface      = Color(0xFF0F0F1A)
val SwaraBackground   = Color(0xFF060611)

val SwaraDarkColorScheme = darkColorScheme(
    primary             = SwaraPurple,
    onPrimary           = Color.White,
    primaryContainer    = Color(0xFF4A1A8C),
    onPrimaryContainer  = SwaraPurpleLight,
    secondary           = Color(0xFF06B6D4),
    onSecondary         = Color.Black,
    secondaryContainer  = Color(0xFF0E4D5C),
    onSecondaryContainer= Color(0xFFB2F0FB),
    tertiary            = Color(0xFF10B981),
    onTertiary          = Color.Black,
    tertiaryContainer   = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background          = SwaraBackground,
    onBackground        = Color(0xFFECECF5),
    surface             = SwaraSurface,
    onSurface           = Color(0xFFE4E4F0),
    surfaceVariant      = Color(0xFF1E1E2E),
    onSurfaceVariant    = Color(0xFFC4C4D4),
    error               = Color(0xFFF87171),
    onError             = Color.Black,
    outline             = Color(0xFF444466)
)

val SwaraLightColorScheme = lightColorScheme(
    primary             = SwaraPurple,
    onPrimary           = Color.White,
    primaryContainer    = SwaraPurpleLight,
    onPrimaryContainer  = Color(0xFF3B0764),
    secondary           = Color(0xFF0284C7),
    onSecondary         = Color.White,
    secondaryContainer  = Color(0xFFE0F2FE),
    onSecondaryContainer= Color(0xFF0C4A6E),
    tertiary            = Color(0xFF059669),
    onTertiary          = Color.White,
    tertiaryContainer   = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    background          = Color(0xFFF8F7FF),
    onBackground        = Color(0xFF0F0F1A),
    surface             = Color.White,
    onSurface           = Color(0xFF1C1B2A),
    surfaceVariant      = Color(0xFFF1F0FA),
    onSurfaceVariant    = Color(0xFF4A4A65),
    error               = Color(0xFFDC2626),
    onError             = Color.White,
    outline             = Color(0xFFB0B0CC)
)

/**
 * Shared SwaraTheme.
 *
 * [platformColorScheme] is resolved by each platform's actual implementation:
 *   - Android: uses dynamic Material You color if available (API 31+)
 *   - iOS: always uses static Swara brand colors
 */
@Composable
fun SwaraTheme(
    darkTheme: Boolean = isSystemDark(),
    content: @Composable () -> Unit
) {
    val colorScheme = platformColorScheme(darkTheme)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SwaraTypography,
        content = content
    )
}

/** expect: resolved per-platform to determine system dark mode preference. */
@Composable
expect fun isSystemDark(): Boolean

/** expect: resolved per-platform to provide the color scheme. */
@Composable
expect fun platformColorScheme(
    darkTheme: Boolean
): androidx.compose.material3.ColorScheme
