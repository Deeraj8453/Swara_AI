package com.swara.ai.presentation.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// ─────────────────────────────────────────────────────────────────────────────
// Swara brand palette — violet-indigo base, premium dark mode
// ─────────────────────────────────────────────────────────────────────────────

private val SwaraPurple = Color(0xFF7C3AED)       // Primary brand
private val SwaraPurpleLight = Color(0xFFEDE9FE)   // Container
private val SwaraIndigo = Color(0xFF4338CA)
private val SwaraSurface = Color(0xFF0F0F1A)       // Deep dark
private val SwaraBackground = Color(0xFF060611)

private val DarkColorScheme = darkColorScheme(
    primary = SwaraPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1A8C),
    onPrimaryContainer = SwaraPurpleLight,
    secondary = Color(0xFF06B6D4),          // Cyan accent
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF0E4D5C),
    onSecondaryContainer = Color(0xFFB2F0FB),
    tertiary = Color(0xFF10B981),           // Emerald
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = SwaraBackground,
    onBackground = Color(0xFFECECF5),
    surface = SwaraSurface,
    onSurface = Color(0xFFE4E4F0),
    surfaceVariant = Color(0xFF1E1E2E),
    onSurfaceVariant = Color(0xFFC4C4D4),
    error = Color(0xFFF87171),
    onError = Color.Black,
    outline = Color(0xFF444466)
)

private val LightColorScheme = lightColorScheme(
    primary = SwaraPurple,
    onPrimary = Color.White,
    primaryContainer = SwaraPurpleLight,
    onPrimaryContainer = Color(0xFF3B0764),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    background = Color(0xFFF8F7FF),
    onBackground = Color(0xFF0F0F1A),
    surface = Color.White,
    onSurface = Color(0xFF1C1B2A),
    surfaceVariant = Color(0xFFF1F0FA),
    onSurfaceVariant = Color(0xFF4A4A65),
    error = Color(0xFFDC2626),
    onError = Color.White,
    outline = Color(0xFFB0B0CC)
)

@Composable
fun SwaraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SwaraTypography,
        content = content
    )
}
