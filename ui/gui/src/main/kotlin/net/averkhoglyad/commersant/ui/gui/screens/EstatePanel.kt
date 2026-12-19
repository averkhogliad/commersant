package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.gui.widgets.AppCard
import net.averkhoglyad.commersant.ui.gui.widgets.AppGhostButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppHint
import net.averkhoglyad.commersant.ui.gui.widgets.AppPrimaryButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppStat
import net.averkhoglyad.commersant.ui.gui.widgets.AppTone
import net.averkhoglyad.commersant.ui.gui.widgets.AppValueRow
import net.averkhoglyad.commersant.ui.gui.widgets.ModalFrame
import net.averkhoglyad.commersant.ui.gui.widgets.digitsOnly
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.EstateAsset
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat
import java.math.BigDecimal
import kotlin.math.roundToLong

/** Тег модального оверлея панели имущества поверх доски экрана партии. */
internal const val ESTATE_PANEL_OVERLAY_TAG: String = "estate-panel-overlay"

/** Тег кнопки входа в панель имущества на доске партии. */
internal const val ESTATE_ENTRY_BUTTON_TAG: String = "estate-entry-button"

/** Тег канонического заголовка панели имущества. */
internal const val ESTATE_TITLE_TAG: String = "estate-title"

/** Тег значения баланса на панели имущества. */
internal const val ESTATE_BALANCE_VALUE_TAG: String = "estate-balance-value"

/** Тег значения авто: уровень и стоимость из снапшота. */
internal const val ESTATE_CAR_VALUE_TAG: String = "estate-car-value"

/** Тег значения дома: уровень и стоимость из снапшота. */
internal const val ESTATE_HOUSE_VALUE_TAG: String = "estate-house-value"

/** Тег значения запаса нефти. */
internal const val ESTATE_OIL_VALUE_TAG: String = "estate-oil-value"

/** Тег значения запаса земли. */
internal const val ESTATE_LAND_VALUE_TAG: String = "estate-land-value"

/** Тег текущей цены земли. */
internal const val ESTATE_LAND_PRICE_VALUE_TAG: String = "estate-land-price-value"

/** Тег текущей цены нефти. */
internal const val ESTATE_OIL_PRICE_VALUE_TAG: String = "estate-oil-price-value"

/** Тег действия «Продать» в строке авто. */
internal const val ESTATE_CAR_SELL_TAG: String = "estate-car-sell"

/** Тег действия «Продать» в строке дома. */
internal const val ESTATE_HOUSE_SELL_TAG: String = "estate-house-sell"

/** Тег действия «Продать» в строке нефти. */
internal const val ESTATE_OIL_SELL_TAG: String = "estate-oil-sell"

/** Тег действия «Продать» в строке земли. */
internal const val ESTATE_LAND_SELL_TAG: String = "estate-land-sell"

/** Тег области открытого шага продажи. */
internal const val ESTATE_STEP_TAG: String = "estate-step"

/** Тег строки подтверждения уровневого актива (авто и дом). */
internal const val ESTATE_CONFIRM_PROMPT_TAG: String = "estate-confirm-prompt"

/** Тег канонического вопроса количества для запасного актива. */
internal const val ESTATE_QUESTION_TAG: String = "estate-question"

/** Тег поля ввода количества запасов. */
internal const val ESTATE_AMOUNT_FIELD_TAG: String = "estate-amount-field"

/** Тег подсказки «Введите количество». */
internal const val ESTATE_AMOUNT_HINT_TAG: String = "estate-amount-hint"

/** Тег кнопки подтверждения операции с имуществом. */
internal const val ESTATE_CONFIRM_BUTTON_TAG: String = "estate-confirm-button"

/** Тег кнопки отмены открытого шага продажи. */
internal const val ESTATE_CANCEL_BUTTON_TAG: String = "estate-cancel-button"

/** Тег кнопки закрытия панели имущества. */
internal const val ESTATE_CLOSE_BUTTON_TAG: String = "estate-close-button"

/** Хром адаптера: подпись кнопки входа в панель имущества. */
internal const val ESTATE_ENTRY_LABEL: String = "Имущество"

/** Хром адаптера: подпись действия продажи в строке имущества. */
internal const val ESTATE_SELL_LABEL: String = "Продать"

/** Хром адаптера: подпись кнопки подтверждения операции. */
private const val ESTATE_CONFIRM_LABEL: String = "Подтвердить"

/** Хром адаптера: подпись кнопки отмены шага. */
private const val ESTATE_CANCEL_LABEL: String = "Отмена"

/** Хром адаптера: подпись кнопки закрытия панели. */
private const val ESTATE_CLOSE_LABEL: String = "Закрыть"

/** Хром адаптера: подсказка поля количества. */
private const val ESTATE_AMOUNT_HINT_LABEL: String = "Введите количество"

/** Хром адаптера: подсказка клавиш в футере окна имущества. */
private const val ESTATE_FOOTER_HINT: String = "Enter — подтвердить · Esc — закрыть"

/** Хром адаптера: разделитель уровня и стоимости уровневого актива. */
private const val ESTATE_LEVEL_VALUE_SEPARATOR: String = " / "

/** Хром адаптера: разделитель действия и актива в строке подтверждения. */
private const val ESTATE_CONFIRM_PROMPT_SEPARATOR: String = ": "

/** Хром адаптера: знак вопроса в строке подтверждения уровневого актива. */
private const val ESTATE_CONFIRM_PROMPT_SUFFIX: String = "?"

/** Хром адаптера: заголовок карточки активов окна имущества. */
private const val ESTATE_ASSETS_CARD_TITLE: String = "Активы"

/** Хром адаптера: заголовок карточки цен окна имущества. */
private const val ESTATE_PRICES_CARD_TITLE: String = "Цены"

/**
 * Модальный оверлей панели имущества поверх доски экрана партии.
 *
 * Окно собрано на общей рамке модального окна: шапка с меткой клавиши `F4` и «×»,
 * тело, футер с подсказкой клавиш и кнопкой «Закрыть». Заголовок и вопрос количества —
 * константы контент-слоя общего UI-модуля ([EstateMessages], корпус §14.4–§14.6);
 * подписи действий и кнопок — хром UI-адаптера. Баланс, уровни и стоимости авто и
 * дома, запасы нефти и земли, текущие цены — только значения снапшота [session]:
 * оверлей рисует их целыми числами, ничего не вычисляя и не кэшируя. Запасы показаны
 * с каноническими единицами контент-слоя ([EstateMessages.BARRELS]/[EstateMessages.ACRES]);
 * главная доска показывает запасы без единиц (`game/gui-layout`). Уровень 0 —
 * отсутствие актива — рисуется существующей строкой («0 / 0») без новых элементов,
 * действие «Продать» остаётся.
 *
 * Раскладка — список имущества и отдельная область шага (design
 * `polish-estate-bank-panels` §4). Каждая строка имущества содержит действие «Продать»:
 * клик транслируется в [onSelectAsset] и открывает или заменяет шаг продажи выбранного
 * актива. Действия покупки и переключателя направления нет: GUI предлагает только
 * продажу (delta `game/estate-trade-ui` «Действия продажи в списке имущества»).
 *
 * Область шага существует только при открытом шаге ([EstatePanelState.asset] не `null`).
 * Для авто и дома шаг — строка подтверждения без поля количества; для нефти и земли —
 * канонический вопрос, поле ввода целого количества (фильтр [digitsOnly] отсекает нецифровые
 * символы) и подсказка. Кнопки «Подтвердить» и «Отмена» живут
 * только внутри шага, «Закрыть» доступна всегда. Поле показывает текст как его ввёл
 * игрок; разбор и бизнес-правила остаются в состоянии и движке. Панель — слой, не
 * экран: оверлей сообщений рисуется после неё и остаётся сверху (design
 * `add-estate-trade-ui` §2, §6, §8).
 *
 * @param session полный снапшот партии: источник имущества, баланса и текущих цен
 * @param panel состояние панели: открытый шаг продажи и текст количества
 * @param onSelectAsset выбор актива (открытие или замена шага продажи)
 * @param onAmountChange ввод текста количества
 * @param onConfirm подтверждение операции (колбэк вызывается только при активной кнопке)
 * @param onCancelStep отмена шага продажи (панель остаётся открытой)
 * @param onClose закрытие панели
 */
@Composable
internal fun EstatePanelOverlay(
    session: GameSession,
    panel: EstatePanelState,
    onSelectAsset: (EstateAsset) -> Unit,
    onAmountChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancelStep: () -> Unit,
    onClose: () -> Unit,
) {
    val amountFocus = remember { FocusRequester() }
    val estate = session.estate
    val p = commersantPalette()

    ModalFrame(
        overlayTag = ESTATE_PANEL_OVERLAY_TAG,
        title = EstateMessages.PROPERTY_TITLE,
        titleTag = ESTATE_TITLE_TAG,
        onClose = onClose,
        keyHint = "F4",
        footerHint = ESTATE_FOOTER_HINT,
        widthMin = 640.dp,
        widthMax = 900.dp,
        footer = {
            AppGhostButton(
                label = ESTATE_CLOSE_LABEL,
                onClick = onClose,
                tag = ESTATE_CLOSE_BUTTON_TAG,
                compact = true,
            )
        },
    ) {
        AppStat(
            label = StatusPanel.ON_ACCOUNT,
            value = PartyMoneyFormat.formatGrobels(session.player.balance),
            valueTag = ESTATE_BALANCE_VALUE_TAG,
            tone = AppTone.ACCENT,
            modifier = Modifier.fillMaxWidth(),
        )
        AppCard(
            modifier = Modifier.padding(top = 16.dp),
            title = ESTATE_ASSETS_CARD_TITLE.uppercase(),
        ) {
            EstateAssetRow(
                label = StatusPanel.CAR,
                value = levelValue(estate.carLevel, estate.carValue),
                valueTag = ESTATE_CAR_VALUE_TAG,
                sellTag = ESTATE_CAR_SELL_TAG,
                onSell = { onSelectAsset(EstateAsset.CAR) },
            )
            EstateAssetRow(
                label = StatusPanel.HOUSE,
                value = levelValue(estate.houseLevel, estate.houseValue),
                valueTag = ESTATE_HOUSE_VALUE_TAG,
                sellTag = ESTATE_HOUSE_SELL_TAG,
                onSell = { onSelectAsset(EstateAsset.HOUSE) },
            )
            // Единицы запасов — канонические строки контент-слоя ([EstateMessages], §14.4:
            // «Нефть - N баррелей», «Земли - N акров»); значение — поле снапшота.
            EstateAssetRow(
                label = StatusPanel.OIL,
                value = stockValue(estate.oil) + EstateMessages.BARRELS,
                valueTag = ESTATE_OIL_VALUE_TAG,
                sellTag = ESTATE_OIL_SELL_TAG,
                onSell = { onSelectAsset(EstateAsset.OIL) },
            )
            EstateAssetRow(
                label = StatusPanel.LAND,
                value = stockValue(estate.land) + EstateMessages.ACRES,
                valueTag = ESTATE_LAND_VALUE_TAG,
                sellTag = ESTATE_LAND_SELL_TAG,
                onSell = { onSelectAsset(EstateAsset.LAND) },
            )
        }
        AppCard(
            modifier = Modifier.padding(top = 16.dp),
            title = ESTATE_PRICES_CARD_TITLE.uppercase(),
        ) {
            AppValueRow(
                label = StatusPanel.LAND_PRICE,
                value = PartyMoneyFormat.formatGrobels(session.world.landPrice),
                valueTag = ESTATE_LAND_PRICE_VALUE_TAG,
            )
            AppValueRow(
                label = StatusPanel.OIL_PRICE,
                value = PartyMoneyFormat.formatGrobels(session.world.globalOilPrice),
                valueTag = ESTATE_OIL_PRICE_VALUE_TAG,
            )
        }
        val asset = panel.asset
        if (asset != null) {
            AppCard(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .testTag(ESTATE_STEP_TAG),
            ) {
                if (panel.isStock) {
                    Text(
                        text = question(asset),
                        style = MaterialTheme.typography.bodyLarge,
                        color = p.fg,
                        modifier = Modifier.testTag(ESTATE_QUESTION_TAG),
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
                            .testTag(ESTATE_AMOUNT_FIELD_TAG),
                    )
                    if (panel.parsedQuantity == null) {
                        AppHint(
                            text = ESTATE_AMOUNT_HINT_LABEL,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .testTag(ESTATE_AMOUNT_HINT_TAG),
                        )
                    }
                } else {
                    Text(
                        text = confirmPrompt(asset),
                        style = MaterialTheme.typography.bodyLarge,
                        color = p.fg,
                        modifier = Modifier.testTag(ESTATE_CONFIRM_PROMPT_TAG),
                    )
                }
                Row(modifier = Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppPrimaryButton(
                        label = ESTATE_CONFIRM_LABEL,
                        onClick = onConfirm,
                        enabled = panel.canConfirm,
                        tag = ESTATE_CONFIRM_BUTTON_TAG,
                    )
                    AppGhostButton(
                        label = ESTATE_CANCEL_LABEL,
                        onClick = onCancelStep,
                        tag = ESTATE_CANCEL_BUTTON_TAG,
                        compact = true,
                    )
                }
            }
        }
    }

    LaunchedEffect(panel.asset) {
        if (panel.isStock) {
            amountFocus.requestFocus()
        }
    }
}

/**
 * Строка имущества: подпись контент-слоя общего UI-модуля, значение снапшота и действие «Продать».
 * Действие транслирует выбор актива наружу; шаг продажи рисуется отдельной областью.
 */
@Composable
private fun EstateAssetRow(
    label: String,
    value: String,
    valueTag: String,
    sellTag: String,
    onSell: () -> Unit,
) {
    AppValueRow(
        label = label,
        value = value,
        valueTag = valueTag,
        action = {
            AppGhostButton(
                label = ESTATE_SELL_LABEL,
                onClick = onSell,
                tag = sellTag,
                compact = true,
            )
        },
    )
}

/** Вопрос количества — канонический текст контент-слоя общего UI-модуля для запасного актива. */
private fun question(asset: EstateAsset): String =
    when (asset) {
        EstateAsset.OIL -> EstateMessages.ASK_BARRELS
        EstateAsset.LAND -> EstateMessages.ASK_ACRES
        EstateAsset.CAR, EstateAsset.HOUSE -> ""
    }

/**
 * Строка подтверждения уровневого актива: хром адаптера с подписью актива из
 * контент-слоя общего UI-модуля ([StatusPanel]); количества у уровневого шага нет.
 */
private fun confirmPrompt(asset: EstateAsset): String =
    ESTATE_SELL_LABEL + ESTATE_CONFIRM_PROMPT_SEPARATOR + assetLabel(asset) +
            ESTATE_CONFIRM_PROMPT_SUFFIX

/** Подпись актива — подписи панели показателей ([StatusPanel]) дословно. */
private fun assetLabel(asset: EstateAsset): String =
    when (asset) {
        EstateAsset.CAR -> StatusPanel.CAR
        EstateAsset.HOUSE -> StatusPanel.HOUSE
        EstateAsset.OIL -> StatusPanel.OIL
        EstateAsset.LAND -> StatusPanel.LAND
    }

/** Уровень и стоимость уровневого актива: значения снапшота целым видом. */
private fun levelValue(level: Int, value: BigDecimal): String =
    level.toString() + ESTATE_LEVEL_VALUE_SEPARATOR + PartyMoneyFormat.formatGrobels(value)

/** Запас актива: не-денежная величина снапшота целым видом; единица — контент-слой. */
private fun stockValue(value: Double): String = value.roundToLong().toString()
