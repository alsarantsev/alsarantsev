package io.github.alsarantsev.writewell.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.alsarantsev.writewell.core.IssueCategory

// Shared UI: these files are compiled into both the desktop and the Android app, so they may
// only use the common Compose APIs (no java.awt.*, no android.*).

private val Brand = Color(0xFF15803D)

private val LightColors: ColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCFCE7),
    onPrimaryContainer = Color(0xFF052E16),
    secondary = Color(0xFF475569),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF1F5F9),
    background = Color(0xFFF8FAFC),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF4ADE80),
    onPrimary = Color(0xFF052E16),
    primaryContainer = Color(0xFF14532D),
    onPrimaryContainer = Color(0xFFDCFCE7),
    secondary = Color(0xFF94A3B8),
    surface = Color(0xFF111827),
    surfaceVariant = Color(0xFF1F2937),
    background = Color(0xFF0B1120),
)

@Composable
fun WriteWellTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}

/** One color per category, used for underlines, dots and chips. */
fun IssueCategory.color(): Color = when (this) {
    IssueCategory.SPELLING -> Color(0xFFDC2626)
    IssueCategory.GRAMMAR -> Color(0xFFD97706)
    IssueCategory.WORDING -> Color(0xFF2563EB)
    IssueCategory.COHERENCE -> Color(0xFF9333EA)
}

fun IssueCategory.hint(): String = when (this) {
    IssueCategory.SPELLING -> "Typos and misspelled words"
    IssueCategory.GRAMMAR -> "Grammar and punctuation"
    IssueCategory.WORDING -> "Clearer, more natural word choice"
    IssueCategory.COHERENCE -> "Logical flow between sentences"
}
