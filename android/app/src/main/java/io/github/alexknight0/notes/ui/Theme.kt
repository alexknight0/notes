package io.github.alexknight0.notes.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// The website's palette (style.css :root, light-dark()): warm paper background, white cards.
class NotesColors(
    val dark: Boolean,
    val bg: Color, val surface: Color, val surface2: Color, val text: Color, val muted: Color,
    val line: Color, val accent: Color, val accentInk: Color, val danger: Color,
) {
    val accentSoft get() = accent.copy(alpha = 0.14f)
    val dangerSoft get() = danger.copy(alpha = 0.12f)
}

private val Light = NotesColors(
    false, Color(0xFFF5F4F0), Color(0xFFFFFFFF), Color(0xFFEBE9E3), Color(0xFF1C1C1E), Color(0xFF6F6E76),
    Color(0x17141420), Color(0xFF3A63E0), Color(0xFF2F55C9), Color(0xFFD1343A),
)
private val Dark = NotesColors(
    true, Color(0xFF121214), Color(0xFF1C1C21), Color(0xFF26262D), Color(0xFFECECF1), Color(0xFF9B9BA6),
    Color(0x14FFFFFF), Color(0xFF5B7CF6), Color(0xFF93AAFF), Color(0xFFFF6B6B),
)

val LocalNotes = staticCompositionLocalOf { Light }

val GROUP_COLORS = linkedMapOf(
    "red" to "Red", "orange" to "Orange", "yellow" to "Yellow", "green" to "Green", "teal" to "Teal",
    "blue" to "Blue", "purple" to "Purple", "pink" to "Pink", "grey" to "Grey",
)

fun groupColor(key: String, dark: Boolean): Color = when (key) {
    "red" -> if (dark) Color(0xFFFF6B6B) else Color(0xFFE5484D)
    "orange" -> if (dark) Color(0xFFFFA94D) else Color(0xFFF08C28)
    "yellow" -> if (dark) Color(0xFFFFD43B) else Color(0xFFD4A500)
    "green" -> if (dark) Color(0xFF51CF66) else Color(0xFF30A46C)
    "teal" -> if (dark) Color(0xFF38D9A9) else Color(0xFF12A594)
    "blue" -> if (dark) Color(0xFF6B8CFF) else Color(0xFF3A63E0)
    "purple" -> if (dark) Color(0xFFB197FC) else Color(0xFF8E4EC6)
    "pink" -> if (dark) Color(0xFFF783AC) else Color(0xFFD6409F)
    else -> if (dark) Color(0xFF868E96) else Color(0xFF8B8D98)
}

@Composable
fun NotesTheme(content: @Composable () -> Unit) {
    val c = if (isSystemInDarkTheme()) Dark else Light
    val scheme = run {
        if (c.dark) darkColorScheme(
            primary = c.accent, onPrimary = Color.White, background = c.bg, onBackground = c.text,
            surface = c.bg, onSurface = c.text, surfaceVariant = c.surface2, onSurfaceVariant = c.muted,
            surfaceContainer = c.surface, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface2,
            surfaceContainerLow = c.surface, surfaceContainerLowest = c.bg, secondaryContainer = c.accentSoft,
            onSecondaryContainer = c.accentInk, error = c.danger, outline = c.muted, outlineVariant = c.line,
        ) else lightColorScheme(
            primary = c.accent, onPrimary = Color.White, background = c.bg, onBackground = c.text,
            surface = c.bg, onSurface = c.text, surfaceVariant = c.surface2, onSurfaceVariant = c.muted,
            surfaceContainer = c.surface, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface2,
            surfaceContainerLow = c.surface, surfaceContainerLowest = c.bg, secondaryContainer = c.accentSoft,
            onSecondaryContainer = c.accentInk, error = c.danger, outline = c.muted, outlineVariant = c.line,
        )
    }
    CompositionLocalProvider(LocalNotes provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
