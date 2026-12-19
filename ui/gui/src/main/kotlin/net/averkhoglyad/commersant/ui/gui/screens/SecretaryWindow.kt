package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.gui.widgets.AppCard
import net.averkhoglyad.commersant.ui.gui.widgets.AppGhostButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppValueRow
import net.averkhoglyad.commersant.ui.gui.widgets.ModalFrame
import net.averkhoglyad.commersant.ui.shared.content.SecretaryMessages
import net.averkhoglyad.commersant.ui.shared.party.SecretaryDeadline
import net.averkhoglyad.commersant.ui.shared.party.SecretaryPanelState
import net.averkhoglyad.commersant.ui.shared.party.SecretaryRowState

/** Тег модального оверлея окна Секретаря поверх доски экрана партии. */
internal const val SECRETARY_PANEL_OVERLAY_TAG: String = "secretary-panel-overlay"

/** Тег кнопки входа в окно Секретаря на доске партии. */
internal const val SECRETARY_ENTRY_BUTTON_TAG: String = "secretary-entry-button"

/** Тег заголовка окна Секретаря. */
internal const val SECRETARY_TITLE_TAG: String = "secretary-title"

/** Тег подзаголовка окна Секретаря. */
internal const val SECRETARY_SUBTITLE_TAG: String = "secretary-subtitle"

/** Тег значения имени игрока в сводке. */
internal const val SECRETARY_SUMMARY_NAME_TAG: String = "secretary-summary-name"

/** Тег значения баланса в сводке. */
internal const val SECRETARY_SUMMARY_BALANCE_TAG: String = "secretary-summary-balance"

/** Тег значения стоимости дома в сводке. */
internal const val SECRETARY_SUMMARY_HOUSE_TAG: String = "secretary-summary-house"

/** Тег значения стоимости машины в сводке. */
internal const val SECRETARY_SUMMARY_CAR_TAG: String = "secretary-summary-car"

/** Тег значения запаса нефти в сводке. */
internal const val SECRETARY_SUMMARY_OIL_TAG: String = "secretary-summary-oil"

/** Тег значения запаса земли в сводке. */
internal const val SECRETARY_SUMMARY_LAND_TAG: String = "secretary-summary-land"

/** Тег значения даты партии в сводке. */
internal const val SECRETARY_SUMMARY_DATE_TAG: String = "secretary-summary-date"

/** Тег пустого состояния таблицы журнала. */
internal const val SECRETARY_EMPTY_STATE_TAG: String = "secretary-empty-state"

/** Тег кнопки закрытия окна Секретаря. */
internal const val SECRETARY_CLOSE_BUTTON_TAG: String = "secretary-close-button"

/** Хром адаптера: подпись кнопки входа в окно Секретаря — заголовок контент-слоя. */
internal const val SECRETARY_ENTRY_LABEL: String = SecretaryMessages.TITLE

/** Хром адаптера: подпись кнопки закрытия окна. */
private const val SECRETARY_CLOSE_LABEL: String = "Закрыть"

/** Хром адаптера: подсказка клавиш в футере окна Секретаря. */
private const val SECRETARY_FOOTER_HINT: String = "Esc — закрыть"

/** Хром адаптера: заголовок карточки журнала обязательств. */
private const val SECRETARY_JOURNAL_CARD_TITLE: String = "Обязательства"

/** Тег подписи вида строки журнала с указанным порядковым номером. */
internal fun secretaryRowKindTag(index: Int): String = "secretary-row-$index-kind"

/** Тег обозначения срока строки журнала с указанным порядковым номером. */
internal fun secretaryRowDeadlineTag(index: Int): String = "secretary-row-$index-deadline"

/** Тег суммы строки журнала с указанным порядковым номером. */
internal fun secretaryRowAmountTag(index: Int): String = "secretary-row-$index-amount"

/**
 * Модальное окно Секретаря поверх доски экрана партии — только хром адаптера
 * (`game/secretary-ui` R8–R10; `game/gui-layout` R11–R13; design `add-secretary-ui`
 * §«Компонент и GUI-хром»).
 *
 * Окно собрано на общей рамке модального окна: шапка с меткой клавиши `F9`, «×» и
 * каноническим подзаголовком, тело с карточками сводки и журнала, футер с подсказкой
 * клавиш и кнопкой «Закрыть».
 *
 * Все игровые тексты приходят готовыми: заголовок, подзаголовок, подписи сводки,
 * колонок, видов строк и пустое состояние — константы контент-слоя общего UI-модуля
 * ([SecretaryMessages]); суммы и запасы — уже представленные строки состояния,
 * месяцы и даты срока — значения проекции ядра. Вёрстка только размещает готовые
 * значения: не вычисляет сумм, сроков и подписей. Единственное преобразование слоя
 * рендеринга — формат календарной даты (`1.1.2000`, как в шапке экрана партии) и
 * склейка обозначения срока дня рождения с его датой; число месяца не вычисляется.
 *
 * Окно информационное: шагов, операций и полей ввода нет — единственное действие
 * «Закрыть» возвращает intent выхода координации партии. Окно рисуется до оверлея
 * сообщений, поэтому сообщение всегда остаётся выше и перехватывает ввод. Фокус окно
 * не забирает: после его закрытия корень экрана снова получает фокус (эффект экрана).
 *
 * @param panel готовое состояние окна: сводка снимка и строки журнала
 * @param onClose закрытие окна (Esc, «Закрыть»)
 */
@Composable
internal fun SecretaryWindow(
    panel: SecretaryPanelState,
    onClose: () -> Unit,
) {
    ModalFrame(
        overlayTag = SECRETARY_PANEL_OVERLAY_TAG,
        title = SecretaryMessages.TITLE,
        titleTag = SECRETARY_TITLE_TAG,
        subtitle = SecretaryMessages.SUBTITLE,
        subtitleTag = SECRETARY_SUBTITLE_TAG,
        onClose = onClose,
        keyHint = "F9",
        footerHint = SECRETARY_FOOTER_HINT,
        widthMin = 480.dp,
        widthMax = 760.dp,
        footer = {
            AppGhostButton(
                label = SECRETARY_CLOSE_LABEL,
                onClick = onClose,
                tag = SECRETARY_CLOSE_BUTTON_TAG,
                compact = true,
            )
        },
    ) {
        SecretarySummary(summary = panel)
        AppCard(
            modifier = Modifier.padding(top = 16.dp),
            title = SECRETARY_JOURNAL_CARD_TITLE.uppercase(),
        ) {
            SecretaryJournal(panel = panel)
        }
    }
}

/** Сводка снимка: подписи контент-слоя, значения — готовые строки состояния. */
@Composable
private fun SecretarySummary(summary: SecretaryPanelState) {
    val values = summary.summary
    Column(modifier = Modifier) {
        SecretaryValueRow(
            label = SecretaryMessages.SUMMARY_NAME,
            value = values.name,
            valueTag = SECRETARY_SUMMARY_NAME_TAG,
        )
        SecretaryValueRow(
            label = SecretaryMessages.SUMMARY_BALANCE,
            value = values.balance,
            valueTag = SECRETARY_SUMMARY_BALANCE_TAG,
        )
        SecretaryValueRow(
            label = SecretaryMessages.SUMMARY_HOUSE,
            value = values.houseValue,
            valueTag = SECRETARY_SUMMARY_HOUSE_TAG,
        )
        SecretaryValueRow(
            label = SecretaryMessages.SUMMARY_CAR,
            value = values.carValue,
            valueTag = SECRETARY_SUMMARY_CAR_TAG,
        )
        SecretaryValueRow(
            label = SecretaryMessages.SUMMARY_OIL,
            value = values.oil,
            valueTag = SECRETARY_SUMMARY_OIL_TAG,
        )
        SecretaryValueRow(
            label = SecretaryMessages.SUMMARY_LAND,
            value = values.land,
            valueTag = SECRETARY_SUMMARY_LAND_TAG,
        )
        SecretaryValueRow(
            label = SecretaryMessages.SUMMARY_DATE,
            value = formatDate(values.date),
            valueTag = SECRETARY_SUMMARY_DATE_TAG,
        )
    }
}

/** Строка сводки: подпись контент-слоя слева, готовое значение справа. */
@Composable
private fun SecretaryValueRow(label: String, value: String, valueTag: String) {
    AppValueRow(label = label, value = value, valueTag = valueTag)
}

/**
 * Таблица журнала обязательств: заголовки колонок и строки в порядке проекции ядра.
 * Пустой журнал показывается готовым пустым состоянием контент-слоя.
 */
@Composable
private fun SecretaryJournal(panel: SecretaryPanelState) {
    Column(modifier = Modifier.padding(top = 4.dp)) {
        SecretaryHeaderRow()
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = commersantPalette().border)
        if (panel.isJournalEmpty) {
            Text(
                text = panel.emptyState.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = commersantPalette().fgMuted,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .testTag(SECRETARY_EMPTY_STATE_TAG),
            )
        } else {
            panel.rows.forEachIndexed { index, row ->
                SecretaryJournalRow(index = index, row = row)
            }
        }
    }
}

/** Заголовок таблицы журнала: подписи колонок контент-слоя. */
@Composable
private fun SecretaryHeaderRow() {
    val p = commersantPalette()
    Row(modifier = Modifier.fillMaxWidth()) {
        SecretaryCell(
            text = SecretaryMessages.COLUMN_KIND,
            modifier = Modifier.weight(KIND_COLUMN_WEIGHT),
            color = p.fgMuted,
            style = MaterialTheme.typography.labelMedium,
        )
        SecretaryCell(
            text = SecretaryMessages.COLUMN_DEADLINE,
            modifier = Modifier.weight(DEADLINE_COLUMN_WEIGHT),
            color = p.fgMuted,
            style = MaterialTheme.typography.labelMedium,
        )
        SecretaryCell(
            text = SecretaryMessages.COLUMN_AMOUNT,
            modifier = Modifier.weight(AMOUNT_COLUMN_WEIGHT),
            color = p.fgMuted,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
        )
    }
}

/** Строка журнала: вид, срок и сумма — готовые значения состояния. */
@Composable
private fun SecretaryJournalRow(index: Int, row: SecretaryRowState) {
    val p = commersantPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        SecretaryCell(
            text = row.title,
            modifier = Modifier
                .weight(KIND_COLUMN_WEIGHT)
                .testTag(secretaryRowKindTag(index)),
            color = p.fg,
        )
        SecretaryCell(
            text = deadlineText(row.deadline),
            modifier = Modifier
                .weight(DEADLINE_COLUMN_WEIGHT)
                .testTag(secretaryRowDeadlineTag(index)),
            color = p.fg,
        )
        SecretaryCell(
            text = row.amount.orEmpty(),
            modifier = Modifier
                .weight(AMOUNT_COLUMN_WEIGHT)
                .testTag(secretaryRowAmountTag(index)),
            color = p.fg,
            textAlign = TextAlign.End,
        )
    }
}

/** Ячейка таблицы: одна строка без вычислений; ширина задаётся весом колонки. */
@Composable
private fun SecretaryCell(
    text: String,
    modifier: Modifier,
    color: Color,
    textAlign: TextAlign = TextAlign.Start,
    style: androidx.compose.ui.text.TextStyle? = null,
) {
    Text(
        text = text,
        style = style ?: MaterialTheme.typography.bodyMedium,
        color = color,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/**
 * Обозначение срока строки: у дня рождения — обозначение контент-слоя и ближайшая
 * дата (слой рендеринга), у остальных видов — готовая подпись проекции.
 */
private fun deadlineText(deadline: SecretaryDeadline): String =
    when (deadline) {
        is SecretaryDeadline.Birthday -> "${deadline.label}, ${formatDate(deadline.date)}"
        else -> deadline.label
    }

/** Вес колонки вида обязательства. */
private const val KIND_COLUMN_WEIGHT: Float = 1.6f

/** Вес колонки срока. */
private const val DEADLINE_COLUMN_WEIGHT: Float = 1.4f

/** Вес колонки суммы. */
private const val AMOUNT_COLUMN_WEIGHT: Float = 1f
