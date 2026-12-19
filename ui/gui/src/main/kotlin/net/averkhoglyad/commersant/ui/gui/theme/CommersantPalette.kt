package net.averkhoglyad.commersant.ui.gui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Пары тем Modern из образца `docs/ui-ux/mock.html`: тёмная и светлая.
 *
 * Ретро-темы образца — отдельное решение; здесь только Modern Dark (по умолчанию)
 * и Modern Light для быстрого переключателя в шапке экрана партии.
 */
enum class CommersantThemeKind {
    MODERN_DARK,
    MODERN_LIGHT,
    ;

    /** Признак светлой темы: значок быстрого переключателя ☾/☀. */
    val isLight: Boolean
        get() = this == MODERN_LIGHT

    /** Переключение на противоположную тему той же пары: intent кнопки в шапке. */
    fun toggled(): CommersantThemeKind =
        when (this) {
            MODERN_DARK -> MODERN_LIGHT
            MODERN_LIGHT -> MODERN_DARK
        }
}

/**
 * Палитра GUI-адаптера: семантические токены образца `docs/ui-ux/mock.html`.
 *
 * Токены задают оформление всех экранов GUI; цвета Material 3 строятся из палитры,
 * а не из базовой палитры Material (см. [CommersantTheme]). Приглушённый текст
 * ([fgDim]) используется только для декора: его контраст с фоном ниже 4.5:1,
 * требуемых для читаемого текста; в тексте используется [fgMuted].
 *
 * @property bg0 подложка страницы, поля ввода и клавиш-меток (`--bg-0`)
 * @property bg1 окно, рабочая область и тело модального окна (`--bg-1`)
 * @property bg2 шапки и футеры, заголовки карточек (`--bg-2`)
 * @property bg3 фон при наведении (`--bg-3`)
 * @property panelBg фон панелей и карточек: в тёмной теме `bg2`, в светлой `bg1`
 * @property border обычная рамка (`--border`)
 * @property borderStrong активная рамка окон и кнопок (`--border-strong`)
 * @property fg основной текст (`--fg`)
 * @property fgMuted второстепенный текст, подсказки (`--fg-muted`)
 * @property fgDim декоративный текст (`--fg-dim`) — только для декора
 * @property accent циан-акцент состояния и действий (`--accent-cyan`)
 * @property onAccent текст на заливке акцента (тёмный в тёмной теме, как в образце)
 * @property amber янтарный акцент событий и предупреждений (`--accent-amber`)
 * @property green положительный статус (`--accent-green`)
 * @property red опасный статус (`--accent-red`)
 * @property blue синий акцент рамки блока «Событие» (`--accent-blue`)
 * @property isDark тёмная ли тема
 * @property overlay затемнение под модальным окном (`--overlay`)
 * @property eventTop верхняя заливка блока «Событие» (`--event-bg`, верх)
 * @property eventBottom нижняя заливка блока «Событие» (`--event-bg`, низ)
 * @property eventBorder рамка блока «Событие» (`--event-border`)
 */
@Immutable
internal class CommersantPalette(
    val bg0: Color,
    val bg1: Color,
    val bg2: Color,
    val bg3: Color,
    val panelBg: Color,
    val border: Color,
    val borderStrong: Color,
    val fg: Color,
    val fgMuted: Color,
    val fgDim: Color,
    val accent: Color,
    val onAccent: Color,
    val amber: Color,
    val green: Color,
    val red: Color,
    val blue: Color,
    val isDark: Boolean,
    val overlay: Color,
    val eventTop: Color,
    val eventBottom: Color,
    val eventBorder: Color,
)

/** Готовые палитры Modern из образца; значения — переменные `docs/ui-ux/mock.html`. */
internal object CommersantPalettes {

    /** `--theme-modern-dark` образца. */
    val ModernDark: CommersantPalette = CommersantPalette(
        bg0 = Color(0xFF0A0E12),
        bg1 = Color(0xFF11161C),
        bg2 = Color(0xFF161D25),
        bg3 = Color(0xFF1C2530),
        panelBg = Color(0xFF161D25),
        border = Color(0xFF232D3A),
        borderStrong = Color(0xFF2F3D4D),
        fg = Color(0xFFE6EDF3),
        fgMuted = Color(0xFF8B98A5),
        fgDim = Color(0xFF5A6673),
        accent = Color(0xFF4DD0E1),
        onAccent = Color(0xFF11161C),
        amber = Color(0xFFFFB74D),
        green = Color(0xFF6EE7A8),
        red = Color(0xFFFF6B6B),
        blue = Color(0xFF5B9BFF),
        isDark = true,
        overlay = Color(0xFF06090D).copy(alpha = 0.72f),
        eventTop = Color(0xFF16202E),
        eventBottom = Color(0xFF131A24),
        eventBorder = Color(0xFF5B9BFF).copy(alpha = 0.35f),
    )

    /** `--theme-modern-light` образца: чистый офис. */
    val ModernLight: CommersantPalette = CommersantPalette(
        bg0 = Color(0xFFEEF1F5),
        bg1 = Color(0xFFFFFFFF),
        bg2 = Color(0xFFF8FAFC),
        bg3 = Color(0xFFEEF1F5),
        panelBg = Color(0xFFFFFFFF),
        border = Color(0xFFD4DAE2),
        borderStrong = Color(0xFFA8B3C0),
        fg = Color(0xFF1A2028),
        fgMuted = Color(0xFF5A6673),
        fgDim = Color(0xFF8B98A5),
        accent = Color(0xFF0A7C8F),
        onAccent = Color(0xFFFFFFFF),
        amber = Color(0xFFB86E00),
        green = Color(0xFF1A7D43),
        red = Color(0xFFC82828),
        blue = Color(0xFF2563EB),
        isDark = false,
        overlay = Color(0xFF1E2630).copy(alpha = 0.35f),
        eventTop = Color(0xFFF0F4FA),
        eventBottom = Color(0xFFE8EEF6),
        eventBorder = Color(0xFF2563EB).copy(alpha = 0.3f),
    )
}
