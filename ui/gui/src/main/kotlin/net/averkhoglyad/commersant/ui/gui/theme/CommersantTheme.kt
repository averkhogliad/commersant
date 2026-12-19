package net.averkhoglyad.commersant.ui.gui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Офисно-терминальная тема GUI по образцу `docs/ui-ux/mock.html`: строится из
 * токенов [CommersantPalette] — уровни фона, границы, акценты, оверлей; интерфейс
 * без засечек, цифры моноширинным шрифтом с табличными цифрами, радиус 4 dp
 * у кнопок и полей, 8 dp у панелей и окон.
 *
 * Источники: `docs/ui-ux/mock.html` (переменные тем), `docs/0_manifesto.md` §6.1,
 * `docs/1_ui_ux_requirements.md` §7, `docs/ui-ux/1.1 gui-concept-and-tech-stack.md` §1.3.
 */
internal val LocalCommersantPalette = staticCompositionLocalOf { CommersantPalettes.ModernDark }

/** Палитра текущей темы для хрома UI-адаптера; токены, а не цвета Material. */
@Composable
internal fun commersantPalette(): CommersantPalette = LocalCommersantPalette.current

/** Типографика: интерфейс без засечек 10–16 sp, метки заглавными с трекингом. */
private val commersantTypography = Typography(
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp
    ),
)

/**
 * Стиль чисел: моноширинный шрифт с табличными цифрами — значения не «пляшут» при
 * обновлении, как в образце (`--font-mono`, `font-variant-numeric: tabular-nums`).
 */
internal object CommersantNumber {
    private val mono = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")

    /** Метки клавиш и мелкие числа. */
    val small: TextStyle = mono.copy(fontSize = 11.sp, lineHeight = 13.sp)

    /** Значения строк и полей ввода. */
    val medium: TextStyle = mono.copy(fontSize = 14.sp, lineHeight = 18.sp)

    /** Числа шапки и stat-карточек. */
    val large: TextStyle = mono.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
}

/** Формы: радиус 4 dp для кнопок, полей и меток; 8 dp — у панелей и окон. */
private val commersantShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

@Composable
fun CommersantTheme(
    kind: CommersantThemeKind = CommersantThemeKind.MODERN_DARK,
    content: @Composable () -> Unit,
) {
    val palette = when (kind) {
        CommersantThemeKind.MODERN_DARK -> CommersantPalettes.ModernDark
        CommersantThemeKind.MODERN_LIGHT -> CommersantPalettes.ModernLight
    }
    MaterialTheme(
        colorScheme = palette.toColorScheme(),
        typography = commersantTypography,
        shapes = commersantShapes,
    ) {
        CompositionLocalProvider(LocalCommersantPalette provides palette) {
            content()
        }
    }
}

private fun CommersantPalette.toColorScheme(): ColorScheme {
    val base: ColorScheme = if (isDark) {
        darkColorScheme()
    } else {
        lightColorScheme()
    }
    // Из палитры задаются все роли, которыми пользуется хром адаптера; остальные роли
    // выводятся из тех же токенов, чтобы системные производные цвета не прорывались.
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = bg3,
        onPrimaryContainer = fg,
        inversePrimary = accent,
        secondary = amber,
        onSecondary = onAccent,
        secondaryContainer = bg3,
        onSecondaryContainer = fg,
        tertiary = green,
        onTertiary = onAccent,
        tertiaryContainer = bg3,
        onTertiaryContainer = fg,
        background = bg0,
        onBackground = fg,
        surface = bg1,
        onSurface = fg,
        surfaceVariant = bg2,
        onSurfaceVariant = fgMuted,
        surfaceTint = bg2,
        inverseSurface = fg,
        inverseOnSurface = bg1,
        error = red,
        onError = onAccent,
        errorContainer = bg0,
        onErrorContainer = red,
        outline = borderStrong,
        outlineVariant = border,
        scrim = overlay,
        surfaceBright = bg3,
        surfaceContainerLowest = bg0,
        surfaceContainerLow = bg1,
        surfaceContainer = bg2,
        surfaceContainerHigh = bg3,
        surfaceContainerHighest = bg3,
        surfaceDim = bg0,
    )
}
