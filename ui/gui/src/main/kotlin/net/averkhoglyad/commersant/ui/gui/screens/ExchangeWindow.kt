package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.gui.widgets.AppCard
import net.averkhoglyad.commersant.ui.gui.widgets.AppGhostButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppHint
import net.averkhoglyad.commersant.ui.gui.widgets.AppPrimaryButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppStat
import net.averkhoglyad.commersant.ui.gui.widgets.AppTone
import net.averkhoglyad.commersant.ui.gui.widgets.ModalFrame
import net.averkhoglyad.commersant.ui.gui.widgets.digitsOnly
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.ExchangeCurrentPriceState
import net.averkhoglyad.commersant.ui.shared.party.ExchangeHistoryRowState
import net.averkhoglyad.commersant.ui.shared.party.ExchangePanelState

/** Тег модального оверлея окна биржи поверх доски экрана партии. */
internal const val EXCHANGE_PANEL_OVERLAY_TAG: String = "exchange-panel-overlay"

/** Тег кнопки входа в окно биржи на доске партии. */
internal const val EXCHANGE_ENTRY_BUTTON_TAG: String = "exchange-entry-button"

/** Тег канонического заголовка окна биржи. */
internal const val EXCHANGE_TITLE_TAG: String = "exchange-title"

/** Тег информационной строки текущих цен окна биржи. */
internal const val EXCHANGE_CURRENT_PRICES_TAG: String = "exchange-current-prices"

/** Тег значения текущей цены нефти в информационной строке. */
internal const val EXCHANGE_CURRENT_OIL_PRICE_TAG: String = "exchange-current-oil-price"

/** Тег значения текущей цены земли в информационной строке. */
internal const val EXCHANGE_CURRENT_LAND_PRICE_TAG: String = "exchange-current-land-price"

/** Тег заголовка колонки месяцев таблицы истории. */
internal const val EXCHANGE_COLUMN_MONTH_TAG: String = "exchange-column-month"

/** Тег заголовка колонки цен таблицы истории. */
internal const val EXCHANGE_COLUMN_PRICE_TAG: String = "exchange-column-price"

/** Тег вертикально прокручиваемой области таблицы истории. */
internal const val EXCHANGE_HISTORY_SCROLL_TAG: String = "exchange-history-scroll"

/** Тег области открытого шага покупки. */
internal const val EXCHANGE_STEP_TAG: String = "exchange-purchase-step"

/** Тег канонического вопроса количества открытого шага покупки. */
internal const val EXCHANGE_QUESTION_TAG: String = "exchange-question"

/** Тег поля ввода количества шага покупки. */
internal const val EXCHANGE_AMOUNT_FIELD_TAG: String = "exchange-amount-field"

/** Тег подсказки поля количества. */
internal const val EXCHANGE_AMOUNT_HINT_TAG: String = "exchange-amount-hint"

/** Тег кнопки подтверждения покупки. */
internal const val EXCHANGE_CONFIRM_BUTTON_TAG: String = "exchange-confirm-button"

/** Тег кнопки отмены шага покупки. */
internal const val EXCHANGE_CANCEL_BUTTON_TAG: String = "exchange-cancel-button"

/** Тег кнопки закрытия окна биржи. */
internal const val EXCHANGE_CLOSE_BUTTON_TAG: String = "exchange-close-button"

/** Хром адаптера: подпись кнопки входа в окно биржи — заголовок контент-слоя. */
internal const val EXCHANGE_ENTRY_LABEL: String = ExchangeMessages.TITLE

/** Хром адаптера: подпись действия покупки в строке актива. */
internal const val EXCHANGE_BUY_LABEL: String = "Купить"

/** Хром адаптера: подпись кнопки подтверждения покупки. */
private const val EXCHANGE_CONFIRM_LABEL: String = "Подтвердить"

/** Хром адаптера: подпись кнопки отмены шага покупки. */
private const val EXCHANGE_CANCEL_LABEL: String = "Отмена"

/** Хром адаптера: подпись кнопки закрытия окна. */
private const val EXCHANGE_CLOSE_LABEL: String = "Закрыть"

/** Хром адаптера: подсказка поля количества. */
private const val EXCHANGE_AMOUNT_HINT_LABEL: String = "Введите количество"

/** Хром адаптера: подсказка клавиш в футере окна биржи. */
private const val EXCHANGE_FOOTER_HINT: String = "Enter — подтвердить · Esc — закрыть"

/** Вес колонки месяца таблицы истории. */
private const val MONTH_COLUMN_WEIGHT: Float = 1f

/** Вес колонки цены таблицы истории. */
private const val PRICE_COLUMN_WEIGHT: Float = 1f

/** Тег подписи ряда истории актива. */
internal fun exchangeRowLabelTag(asset: StockAsset): String =
    "exchange-row-${assetCode(asset)}-label"

/** Тег подписи месяца записи истории с указанным индексом в срезе. */
internal fun exchangeRowRecordMonthTag(asset: StockAsset, index: Int): String =
    "exchange-row-${assetCode(asset)}-month-$index"

/** Тег цены записи истории с указанным индексом в срезе. */
internal fun exchangeRowRecordPriceTag(asset: StockAsset, index: Int): String =
    "exchange-row-${assetCode(asset)}-price-$index"

/** Тег действия покупки актива. */
internal fun exchangeBuyButtonTag(asset: StockAsset): String =
    "exchange-buy-${assetCode(asset)}"

/** Код актива в тегах: стабильная строка без игровых текстов. */
private fun assetCode(asset: StockAsset): String =
    when (asset) {
        StockAsset.OIL -> "oil"
        StockAsset.LAND -> "land"
    }

/**
 * Модальное окно биржи поверх доски экрана партии — только хром адаптера
 * (`game/gui-layout`, требования «Клавиша и кнопка биржи», «Модал биржи и оверлей
 * сообщения»; `game/exchange-ui`, требование «Тексты окна биржи и хром»; design
 * `add-exchange-ui` §«GUI-адаптер»).
 *
 * Окно собрано на общей рамке модального окна: шапка с меткой клавиши `F3` и «×»,
 * футер с подсказкой клавиш и кнопкой «Закрыть».
 *
 * Все игровые тексты приходят готовыми: заголовок — константа контент-слоя
 * ([ExchangeMessages.TITLE]), подписи рядов истории — готовые строки состояния
 * ([ExchangeHistoryRowState.label]), подписи колонок — константы контент-слоя
 * ([ExchangeMessages.COLUMN_MONTH], [ExchangeMessages.COLUMN_PRICE]), вопрос шага
 * покупки — готовое поле состояния ([ExchangePanelState.purchaseQuestion]), подписи
 * информационной строки — константы панели показателей ([StatusPanel.OIL_PRICE],
 * [StatusPanel.LAND_PRICE]). Вёрстка только размещает значения состояния: история,
 * текущие цены и разобранное количество не вычисляются и не хранятся. Подписи кнопок
 * и подсказка — хром UI-адаптера.
 *
 * Окно рисуется до оверлея сообщений, поэтому сообщение всегда остаётся выше и
 * перехватывает ввод. Шаг покупки существует только при выбранном активе
 * ([ExchangePanelState.purchaseAsset] не `null`): канонический вопрос, поле количества
 * и кнопки «Подтвердить»/«Отмена»; «Закрыть» доступна в любом состоянии. Поле
 * показывает текст как его ввёл игрок, подтверждение доступно только при
 * [ExchangePanelState.canConfirm]. Фокус: открытый шаг забирает фокус в поле; закрытие
 * шага или окна возвращает фокус корню экрана (эффект экрана партии).
 *
 * Компоновка при полном срезе истории (до 12 записей на ряд): закреплённые рамка
 * и «Закрыть» всегда имеют ненулевую высоту; текущие цены, шаг покупки и таблица
 * истории делят тело между собой, история — единственная прокручиваемая область.
 * Поэтому в окне по умолчанию (1280×800) хвост 12-месячного среза доступен
 * прокруткой, а элементы шага и закрытия остаются видимыми и нажимаемыми.
 *
 * @param panel готовое состояние окна: ряды истории, текущие цены и шаг покупки
 * @param onSelectAsset выбор актива для покупки (открытие или замена шага)
 * @param onAmountChange ввод текста количества
 * @param onConfirm подтверждение покупки (колбэк вызывается только при активной кнопке)
 * @param onCancelStep отмена шага покупки (окно остаётся открытым)
 * @param onClose закрытие окна
 */
@Composable
internal fun ExchangeWindow(
    panel: ExchangePanelState,
    onSelectAsset: (StockAsset) -> Unit,
    onAmountChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancelStep: () -> Unit,
    onClose: () -> Unit,
) {
    val amountFocus = remember { FocusRequester() }
    val purchaseAsset = panel.purchaseAsset
    val p = commersantPalette()

    ModalFrame(
        overlayTag = EXCHANGE_PANEL_OVERLAY_TAG,
        title = ExchangeMessages.TITLE,
        titleTag = EXCHANGE_TITLE_TAG,
        onClose = onClose,
        keyHint = "F3",
        footerHint = EXCHANGE_FOOTER_HINT,
        widthMin = 520.dp,
        widthMax = 760.dp,
        bodyScroll = false,
        footer = {
            AppGhostButton(
                label = EXCHANGE_CLOSE_LABEL,
                onClick = onClose,
                tag = EXCHANGE_CLOSE_BUTTON_TAG,
                compact = true,
            )
        },
    ) {
        // История — единственная прокручиваемая область: закреплённый шаг и «Закрыть»
        // не сжимаются до нулевой высоты при полном срезе (24 строки).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .testTag(EXCHANGE_HISTORY_SCROLL_TAG),
        ) {
            ExchangeColumnHeader()
            HorizontalDivider(color = p.border)
            ExchangeHistorySection(
                asset = StockAsset.OIL,
                row = panel.oilHistory,
                onBuy = { onSelectAsset(StockAsset.OIL) },
            )
            ExchangeHistorySection(
                asset = StockAsset.LAND,
                row = panel.landHistory,
                onBuy = { onSelectAsset(StockAsset.LAND) },
            )
        }
        if (purchaseAsset != null) {
            AppCard(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .testTag(EXCHANGE_STEP_TAG),
            ) {
                Text(
                    text = panel.purchaseQuestion.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = p.fg,
                    modifier = Modifier.testTag(EXCHANGE_QUESTION_TAG),
                )
                OutlinedTextField(
                    value = panel.amount,
                    onValueChange = { onAmountChange(digitsOnly(it)) },
                    singleLine = true,
                    textStyle = CommersantNumber.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = p.bg0,
                        unfocusedContainerColor = p.bg0,
                        focusedTextColor = p.fg,
                        unfocusedTextColor = p.fg,
                        cursorColor = p.accent,
                        focusedBorderColor = p.accent,
                        unfocusedBorderColor = p.borderStrong,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .focusRequester(amountFocus)
                        .testTag(EXCHANGE_AMOUNT_FIELD_TAG),
                )
                if (panel.parsedQuantity == null) {
                    AppHint(
                        text = EXCHANGE_AMOUNT_HINT_LABEL,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .testTag(EXCHANGE_AMOUNT_HINT_TAG),
                    )
                }
                Row(modifier = Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppPrimaryButton(
                        label = EXCHANGE_CONFIRM_LABEL,
                        onClick = onConfirm,
                        enabled = panel.canConfirm,
                        tag = EXCHANGE_CONFIRM_BUTTON_TAG,
                    )
                    AppGhostButton(
                        label = EXCHANGE_CANCEL_LABEL,
                        onClick = onCancelStep,
                        tag = EXCHANGE_CANCEL_BUTTON_TAG,
                        compact = true,
                    )
                }
            }
        }
        CurrentPricesLine(prices = panel.currentPrices)
    }

    LaunchedEffect(purchaseAsset) {
        if (purchaseAsset != null) {
            amountFocus.requestFocus()
        }
    }
}

/**
 * Строка текущих цен: подписи контент-слоя панели показателей и готовые значения
 * снапшота из состояния окна; закреплена под таблицей истории.
 */
@Composable
private fun CurrentPricesLine(prices: ExchangeCurrentPriceState) {
    Row(
        modifier = Modifier
            .padding(top = 16.dp)
            .testTag(EXCHANGE_CURRENT_PRICES_TAG),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppStat(
            label = StatusPanel.OIL_PRICE,
            value = prices.oil,
            valueTag = EXCHANGE_CURRENT_OIL_PRICE_TAG,
            tone = AppTone.ACCENT,
            modifier = Modifier.weight(1f),
        )
        AppStat(
            label = StatusPanel.LAND_PRICE,
            value = prices.land,
            valueTag = EXCHANGE_CURRENT_LAND_PRICE_TAG,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Заголовок таблицы истории: подписи колонок контент-слоя общего UI-модуля. */
@Composable
private fun ExchangeColumnHeader() {
    val p = commersantPalette()
    Row(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp)) {
        ExchangeCell(
            text = ExchangeMessages.COLUMN_MONTH,
            modifier = Modifier
                .weight(MONTH_COLUMN_WEIGHT)
                .testTag(EXCHANGE_COLUMN_MONTH_TAG),
            color = p.fgMuted,
            style = MaterialTheme.typography.labelMedium,
        )
        ExchangeCell(
            text = ExchangeMessages.COLUMN_PRICE,
            modifier = Modifier
                .weight(PRICE_COLUMN_WEIGHT)
                .testTag(EXCHANGE_COLUMN_PRICE_TAG),
            color = p.fgMuted,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
        )
    }
}

/**
 * Ряд истории актива: подпись ряда и действие «Купить» из состояния, затем записи
 * среза состояния (месяц и цена) в порядке снимка. Вёрстка строки среза не строит и
 * значения не пересчитывает.
 */
@Composable
private fun ExchangeHistorySection(
    asset: StockAsset,
    row: ExchangeHistoryRowState,
    onBuy: () -> Unit,
) {
    val p = commersantPalette()
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.titleSmall,
                color = p.fg,
                modifier = Modifier.testTag(exchangeRowLabelTag(asset)),
            )
            Spacer(modifier = Modifier.weight(1f))
            AppGhostButton(
                label = EXCHANGE_BUY_LABEL,
                onClick = onBuy,
                tag = exchangeBuyButtonTag(asset),
                compact = true,
            )
        }
        row.records.forEachIndexed { index, record ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
            ) {
                ExchangeCell(
                    text = record.month,
                    modifier = Modifier
                        .weight(MONTH_COLUMN_WEIGHT)
                        .testTag(exchangeRowRecordMonthTag(asset, index)),
                    color = p.fgMuted,
                    style = CommersantNumber.medium,
                )
                ExchangeCell(
                    text = record.price,
                    modifier = Modifier
                        .weight(PRICE_COLUMN_WEIGHT)
                        .testTag(exchangeRowRecordPriceTag(asset, index)),
                    color = p.fg,
                    style = CommersantNumber.medium,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

/** Ячейка таблицы истории: одна строка без вычислений; ширина задаётся весом колонки. */
@Composable
private fun ExchangeCell(
    text: String,
    modifier: Modifier,
    color: Color,
    textAlign: TextAlign = TextAlign.Start,
    style: TextStyle? = null,
) {
    Text(
        text = text,
        style = style ?: MaterialTheme.typography.bodyMedium,
        color = color,
        textAlign = textAlign,
        modifier = modifier,
    )
}
