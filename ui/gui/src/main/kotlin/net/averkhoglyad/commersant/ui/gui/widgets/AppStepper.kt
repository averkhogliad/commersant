package net.averkhoglyad.commersant.ui.gui.widgets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette

/**
 * Шаговый контрол значения в фиксированном диапазоне: кнопки «−» и «+» и плашка
 * значения между ними.
 *
 * Контрол — хром адаптера для коротких целых диапазонов (срок банка 1..11 месяцев):
 * невалидный текст невозможен, границы подсвечены неактивными кнопками. Шаг
 * передаётся наружу целым числом ([onStep]) — семантика шага (начальное значение
 * без выбора, зажим на границах) живёт в состоянии общего UI-слоя; вёрстка
 * диапазона не вычисляет.
 *
 * Плашка значения фокусируема ([focusable]) — цель фокуса при открытии шага
 * ([focusRequester], эффект панели) и точка входа потока табуляции контрола;
 * клавиатурный шаг ↑/↓ обрабатывает карта клавиш экрана партии. Кнопки —
 * [AppIconButton]; при наведении фон `bg3`, у границы контура кнопка отключена.
 * Без выбранного значения плашка рисует прочерк.
 *
 * @param value выбранное значение; `null` — срок не выбран
 * @param min нижняя граница диапазона
 * @param max верхняя граница диапазона
 * @param onStep шаг контрола: `+1` — увеличение, `−1` — уменьшение
 * @param downTag тег кнопки «−»
 * @param valueTag тег плашки значения
 * @param upTag тег кнопки «+»
 * @param focusRequester цель фокуса плашки значения
 */
@Composable
internal fun AppStepper(
    value: Int?,
    min: Int,
    max: Int,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
    downTag: String? = null,
    valueTag: String? = null,
    upTag: String? = null,
    focusRequester: FocusRequester? = null,
) {
    val p = commersantPalette()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIconButton(
            onClick = { onStep(-1) },
            contentDescription = "Уменьшить",
            enabled = value != null && value > min,
            tag = downTag,
        ) {
            Text(text = "−", style = MaterialTheme.typography.titleMedium, color = p.fg)
        }
        Box(
            modifier = Modifier
                .width(56.dp)
                .background(p.bg0, MaterialTheme.shapes.small)
                .border(BorderStroke(1.dp, p.border), MaterialTheme.shapes.small)
                .then(
                    if (focusRequester != null) {
                        Modifier.focusRequester(focusRequester)
                    } else {
                        Modifier
                    },
                )
                .focusable()
                .semantics(mergeDescendants = true) {}
                .testTag(valueTag ?: ""),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = value?.toString() ?: "—",
                style = CommersantNumber.large,
                color = if (value == null) p.fgMuted else p.fg,
            )
        }
        AppIconButton(
            onClick = { onStep(+1) },
            contentDescription = "Увеличить",
            enabled = value == null || value < max,
            tag = upTag,
        ) {
            Text(text = "+", style = MaterialTheme.typography.titleMedium, color = p.fg)
        }
    }
}
