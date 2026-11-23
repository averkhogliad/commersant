package net.averkhoglyad.commersant.ui.gui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Офисно-терминальная тема: тёмный фон, циан для рабочих данных,
 * янтарный для событий.
 *
 * Источник: `docs/0_manifesto.md` §6.1, `docs/1_ui_ux_requirements.md` §7.
 */
private val OfficeTerminalColors = darkColorScheme(
    primary = Color(0xFF4DD0E1),
    onPrimary = Color(0xFF00252B),
    secondary = Color(0xFFFFB74D),
    onSecondary = Color(0xFF2B1A00),
    background = Color(0xFF101418),
    onBackground = Color(0xFFD7E1E8),
    surface = Color(0xFF161C22),
    onSurface = Color(0xFFD7E1E8),
    surfaceVariant = Color(0xFF1F2A33),
    onSurfaceVariant = Color(0xFF9FB0BC),
    outline = Color(0xFF33424D),
)

@Composable
fun CommersantTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OfficeTerminalColors,
        typography = Typography(),
        content = content,
    )
}
