package com.moa.terminal.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Black glass + phosphor terminal green. The legacy token names (MoaTeal, MoaBlue…) are stable
// internal identifiers used across the screens; every accent maps to a shade of classic terminal
// green. Terminal ANSI output colours remain untouched: they are program data, not UI chrome.
val MoaBg = Color(0xFF020403)
val MoaPanel = Color(0xFF050A07)
val MoaSurface = Color(0xFF08110B)
val MoaSurfaceHigh = Color(0xFF0D1E13)
val MoaBorder = Color(0xFF1D402B)
val MoaTeal = Color(0xFF33FF66)
val MoaTealBright = Color(0xFF7DFF99)
val MoaTealDark = Color(0xFF0B2A16)
val MoaBlue = Color(0xFF29E68A)
val MoaAmber = Color(0xFF9DFF6B)
val MoaRose = Color(0xFF19A856)
val MoaViolet = Color(0xFF52E08A)
val MoaText = Color(0xFFE2FFE9)
val MoaMuted = Color(0xFF8BBF9B)
val MoaFaint = Color(0xFF577C63)
val MoaDanger = Color(0xFFA4FFB6)
val MoaSuccess = Color(0xFF33FF66)

/** Dark text/icons placed on a bright terminal-green button. */
val MoaOnAccent = Color(0xFF02150A)

private val MoaDarkScheme = darkColorScheme(
    primary = MoaTeal,
    onPrimary = MoaOnAccent,
    primaryContainer = Color(0xFF0D2B17),
    onPrimaryContainer = Color(0xFFD9FFE2),
    secondary = MoaAmber,
    onSecondary = MoaOnAccent,
    secondaryContainer = Color(0xFF17361B),
    onSecondaryContainer = Color(0xFFE3FFD9),
    tertiary = MoaBlue,
    onTertiary = MoaOnAccent,
    tertiaryContainer = Color(0xFF0A3324),
    onTertiaryContainer = Color(0xFFD6FFEA),
    background = MoaBg,
    onBackground = MoaText,
    surface = MoaSurface,
    onSurface = MoaText,
    surfaceVariant = MoaSurfaceHigh,
    onSurfaceVariant = MoaMuted,
    outline = MoaBorder,
    outlineVariant = Color(0xFF122A1B),
    error = MoaDanger,
    onError = MoaOnAccent,
    errorContainer = Color(0xFF12351D),
    onErrorContainer = Color(0xFFD9FFE2),
    surfaceContainer = MoaSurface,
    surfaceContainerHigh = MoaSurfaceHigh,
    surfaceContainerHighest = Color(0xFF112A1A),
    surfaceContainerLow = MoaPanel,
    surfaceContainerLowest = MoaBg
)

@Composable
fun MoaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MoaDarkScheme, content = content)
}

/** Terminal-green accents, varying only in brightness. */
val SnippetAccents = listOf(
    Color(0xFF33FF66),
    Color(0xFF7DFF99),
    Color(0xFF19C65A),
    Color(0xFF52E08A),
    Color(0xFF9DFF6B),
    Color(0xFF0EA54B)
)
