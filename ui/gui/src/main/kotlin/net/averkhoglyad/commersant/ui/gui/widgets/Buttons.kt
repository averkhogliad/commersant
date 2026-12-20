package net.averkhoglyad.commersant.ui.gui.widgets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.CommersantThemeKind
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette

/** Основная кнопка: заливка акцентом, тёмный текст; как у образца. */
@Composable
internal fun AppPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tag: String? = null,
    compact: Boolean = false,
) {
    val p = commersantPalette()
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(
            containerColor = p.accent,
            contentColor = p.onAccent,
            disabledContainerColor = p.accent.copy(alpha = 0.25f),
            disabledContentColor = p.onAccent.copy(alpha = 0.45f),
        ),
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp, vertical = 0.dp),
        modifier = modifier
            .height(if (compact) 28.dp else 34.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Контурная кнопка: прозрачный фон, рамка; второстепенное действие и «Отмена». */
@Composable
internal fun AppGhostButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tag: String? = null,
    compact: Boolean = false,
) {
    val p = commersantPalette()
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = p.fgMuted,
            disabledContentColor = p.fgDim,
        ),
        border = BorderStroke(1.dp, if (enabled) p.borderStrong else p.border),
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp, vertical = 0.dp),
        modifier = modifier
            .height(if (compact) 28.dp else 34.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Кнопка раздела: метка клавиши и подпись в единой зоне нажатия; при наведении фон
 * `bg3`, при нажатии — заливка акцентом. Метка клавиши исключается из семантики:
 * внутри кнопки ровно один текстовый узел, как требуют тесты; для программ
 * чтения с экрана кнопка даёт описание «подпись, клавиша».
 */
@Composable
internal fun AppEntryButton(
    label: String,
    keyHint: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tag: String? = null,
) {
    val p = commersantPalette()
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    Surface(
        shape = MaterialTheme.shapes.small,
        color = when {
            !enabled -> Color.Transparent
            pressed -> p.accent.copy(alpha = 0.10f)
            hovered -> p.bg3
            else -> Color.Transparent
        },
        modifier = modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                if (keyHint != null) {
                    contentDescription = "$label, $keyHint"
                }
            },
    ) {
        Row(
            modifier = Modifier.height(32.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (keyHint != null) {
                AppKeyBadge(key = keyHint, decorative = true)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    !enabled -> p.fgMuted.copy(alpha = 0.45f)
                    hovered || pressed -> p.fg
                    else -> p.fgMuted
                },
            )
        }
    }
}

/** Метка клавиши, как у образца: плашка моноширинным шрифтом. */
@Composable
internal fun AppKeyBadge(
    key: String,
    modifier: Modifier = Modifier,
    decorative: Boolean = false,
) {
    val p = commersantPalette()
    Text(
        text = key,
        style = CommersantNumber.small,
        color = if (decorative) p.fgDim else p.fgMuted,
        modifier = modifier
            .background(p.bg0, RoundedCornerShape(3.dp))
            .border(1.dp, p.border, RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .then(if (decorative) Modifier.clearAndSetSemantics {} else Modifier),
    )
}

/** Квадратная кнопка-иконка с рамкой; значок рисует переданный content. */
@Composable
internal fun AppIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    enabled: Boolean = true,
    tag: String? = null,
    content: @Composable () -> Unit,
) {
    val p = commersantPalette()
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (hovered && enabled) p.bg3 else Color.Transparent,
        border = BorderStroke(1.dp, if (hovered && enabled) p.borderStrong else p.border),
        modifier = modifier
            .size(size)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
    ) {
        Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

/** Кнопка паузы: две полосы, когда время идёт; треугольник «продолжить» на паузе. */
@Composable
internal fun AppPauseIconButton(
    paused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    val p = commersantPalette()
    AppIconButton(
        onClick = onClick,
        contentDescription = if (paused) "Продолжить" else "Пауза",
        modifier = modifier,
        tag = tag,
    ) {
        Canvas(modifier = Modifier.size(12.dp)) {
            if (!paused) {
                drawRect(color = p.fg, size = Size(2.5.dp.toPx(), size.height))
                drawRect(
                    color = p.fg,
                    topLeft = Offset(5.5.dp.toPx(), 0f),
                    size = Size(2.5.dp.toPx(), size.height),
                )
            } else {
                val path = Path().apply {
                    moveTo(1.dp.toPx(), 0f)
                    lineTo(11.dp.toPx(), size.height / 2f)
                    lineTo(1.dp.toPx(), size.height)
                    close()
                }
                drawPath(path = path, color = p.fg)
            }
        }
    }
}

/** Кнопка смены темы: ☾ у тёмной, ☀ у светлой, как быстрый переключатель образца. */
@Composable
internal fun AppThemeIconButton(
    kind: CommersantThemeKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    val p = commersantPalette()
    AppIconButton(
        onClick = onClick,
        contentDescription = if (kind.isLight) "Сменить тему на тёмную" else "Сменить тему на светлую",
        modifier = modifier,
        tag = tag,
    ) {
        Text(
            text = if (kind.isLight) "☀" else "☾",
            style = MaterialTheme.typography.bodySmall,
            color = p.fgMuted,
        )
    }
}

/** Кнопка закрытия окна «×»; при наведении краснеет, как в образце. */
@Composable
internal fun AppCloseIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = commersantPalette()
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (hovered) p.bg3 else Color.Transparent,
        border = BorderStroke(1.dp, if (hovered) p.red else p.border),
        modifier = modifier
            .size(28.dp)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Закрыть" },
    ) {
        Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            Text(
                text = "×",
                style = MaterialTheme.typography.bodyMedium,
                color = if (hovered) p.red else p.fgMuted,
            )
        }
    }
}

/**
 * Метка-бейдж: рамка и фоновая тонировка цветом с прозрачностью 0.10, скругление
 * 3 dp; как метка «Событие» и индикация паузы образца.
 */
@Composable
internal fun AppBadge(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = commersantPalette().amber,
    verticalPadding: Dp = 3.dp,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(3.dp))
            .border(1.dp, color, RoundedCornerShape(3.dp))
            .padding(horizontal = 8.dp, vertical = verticalPadding),
    )
}

/**
 * Строка шага диалога: основная кнопка подтверждения полного размера и контурная
 * кнопка отмены (компактная) с общим шагом 8 dp; теги остаются на кнопках.
 *
 * @param confirmEnabled доступность кнопки подтверждения; гейт подтверждения живёт у вызывающего
 * @param verticalAlignment выравнивание кнопок по вертикали; образец шага рынка центрирует
 */
@Composable
internal fun AppStepButtons(
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    confirmTag: String? = null,
    cancelTag: String? = null,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = verticalAlignment,
    ) {
        AppPrimaryButton(
            label = confirmLabel,
            onClick = onConfirm,
            enabled = confirmEnabled,
            tag = confirmTag,
        )
        AppGhostButton(
            label = cancelLabel,
            onClick = onCancel,
            tag = cancelTag,
            compact = true,
        )
    }
}
