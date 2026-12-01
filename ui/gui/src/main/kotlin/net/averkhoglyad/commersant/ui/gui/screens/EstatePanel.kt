package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import kotlin.math.roundToLong
import net.averkhoglyad.commersant.core.domain.content.EstateMessages
import net.averkhoglyad.commersant.core.domain.content.StatusPanel
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.shared.startup.EstateAsset
import net.averkhoglyad.commersant.ui.shared.startup.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.startup.EstateTradeDirection
import net.averkhoglyad.commersant.ui.shared.startup.PartyMoneyFormat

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

/** Тег переключателя актива «Машина». */
internal const val ESTATE_CAR_OPTION_TAG: String = "estate-car-option"

/** Тег переключателя актива «Дом». */
internal const val ESTATE_HOUSE_OPTION_TAG: String = "estate-house-option"

/** Тег переключателя актива «Нефть». */
internal const val ESTATE_OIL_OPTION_TAG: String = "estate-oil-option"

/** Тег переключателя актива «Земля». */
internal const val ESTATE_LAND_OPTION_TAG: String = "estate-land-option"

/** Тег переключателя направления «Купить». */
internal const val ESTATE_BUY_OPTION_TAG: String = "estate-buy-option"

/** Тег переключателя направления «Продать». */
internal const val ESTATE_SELL_OPTION_TAG: String = "estate-sell-option"

/** Тег канонического вопроса количества для запасного актива. */
internal const val ESTATE_QUESTION_TAG: String = "estate-question"

/** Тег поля ввода количества запасов. */
internal const val ESTATE_AMOUNT_FIELD_TAG: String = "estate-amount-field"

/** Тег подсказки «Введите количество». */
internal const val ESTATE_AMOUNT_HINT_TAG: String = "estate-amount-hint"

/** Тег кнопки подтверждения операции с имуществом. */
internal const val ESTATE_CONFIRM_BUTTON_TAG: String = "estate-confirm-button"

/** Тег кнопки закрытия панели имущества. */
internal const val ESTATE_CLOSE_BUTTON_TAG: String = "estate-close-button"

/** Хром адаптера: подпись кнопки входа в панель имущества. */
internal const val ESTATE_ENTRY_LABEL: String = "Имущество"

/** Хром адаптера: подпись направления «Купить». */
private const val ESTATE_BUY_LABEL: String = "Купить"

/** Хром адаптера: подпись направления «Продать». */
private const val ESTATE_SELL_LABEL: String = "Продать"

/** Хром адаптера: подпись кнопки подтверждения операции. */
private const val ESTATE_CONFIRM_LABEL: String = "Подтвердить"

/** Хром адаптера: подпись кнопки закрытия панели. */
private const val ESTATE_CLOSE_LABEL: String = "Закрыть"

/** Хром адаптера: подсказка поля количества. */
private const val ESTATE_AMOUNT_HINT_LABEL: String = "Введите количество"

/** Хром адаптера: разделитель уровня и стоимости уровневого актива. */
private const val ESTATE_LEVEL_VALUE_SEPARATOR: String = " / "

/**
 * Модальный оверлей панели имущества поверх доски экрана партии.
 *
 * Заголовок и вопрос количества — константы контента ядра ([EstateMessages], корпус
 * §14.4–§14.6); подписи кнопок и подсказка — хром UI-адаптера. Баланс, уровни и
 * стоимости авто и дома, запасы нефти и земли, текущие цены — только значения снапшота
 * [session]: оверлей рисует их целыми числами, ничего не вычисляя и не кэшируя.
 * Актив и направление — измерения состояния [panel]; актив не выбран по умолчанию,
 * подтверждение доступно только при `canConfirm`. Поле количества появляется только
 * для запасных активов ([EstatePanelState.isStock]) и показывает текст как его ввёл
 * игрок; разбор и бизнес-правила остаются в состоянии и движке. Панель — слой, не
 * экран: оверлей сообщений рисуется после неё и остаётся сверху (design
 * `add-estate-trade-ui` §2, §6, §8).
 *
 * @param session полный снапшот партии: источник имущества, баланса и текущих цен
 * @param panel состояние панели: актив, направление и текст количества
 * @param onSelectAsset выбор актива
 * @param onSelectDirection выбор направления сделки
 * @param onAmountChange ввод текста количества
 * @param onConfirm подтверждение операции (колбэк вызывается только при активной кнопке)
 * @param onClose закрытие панели
 */
@Composable
internal fun EstatePanelOverlay(
    session: GameSession,
    panel: EstatePanelState,
    onSelectAsset: (EstateAsset) -> Unit,
    onSelectDirection: (EstateTradeDirection) -> Unit,
    onAmountChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
) {
    val amountFocus = remember { FocusRequester() }
    val estate = session.estate

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
            .testTag(ESTATE_PANEL_OVERLAY_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.padding(24.dp),
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = EstateMessages.PROPERTY_TITLE,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag(ESTATE_TITLE_TAG),
                )
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    EstateValueRow(
                        label = StatusPanel.ON_ACCOUNT,
                        value = PartyMoneyFormat.formatGrobels(session.player.balance),
                        valueTag = ESTATE_BALANCE_VALUE_TAG,
                    )
                    EstateValueRow(
                        label = StatusPanel.CAR,
                        value = levelValue(estate.carLevel, estate.carValue),
                        valueTag = ESTATE_CAR_VALUE_TAG,
                    )
                    EstateValueRow(
                        label = StatusPanel.HOUSE,
                        value = levelValue(estate.houseLevel, estate.houseValue),
                        valueTag = ESTATE_HOUSE_VALUE_TAG,
                    )
                    EstateValueRow(
                        label = StatusPanel.OIL,
                        value = stockValue(estate.oil),
                        valueTag = ESTATE_OIL_VALUE_TAG,
                    )
                    EstateValueRow(
                        label = StatusPanel.LAND,
                        value = stockValue(estate.land),
                        valueTag = ESTATE_LAND_VALUE_TAG,
                    )
                    EstateValueRow(
                        label = StatusPanel.LAND_PRICE,
                        value = PartyMoneyFormat.formatGrobels(session.world.landPrice),
                        valueTag = ESTATE_LAND_PRICE_VALUE_TAG,
                    )
                    EstateValueRow(
                        label = StatusPanel.OIL_PRICE,
                        value = PartyMoneyFormat.formatGrobels(session.world.globalOilPrice),
                        valueTag = ESTATE_OIL_PRICE_VALUE_TAG,
                    )
                }
                Row(modifier = Modifier.padding(top = 16.dp)) {
                    EstateAsset.entries.forEachIndexed { index, asset ->
                        if (index > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        EstateOptionButton(
                            label = assetLabel(asset),
                            selected = panel.asset == asset,
                            tag = assetTag(asset),
                            onClick = { onSelectAsset(asset) },
                        )
                    }
                }
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    EstateOptionButton(
                        label = ESTATE_BUY_LABEL,
                        selected = panel.direction == EstateTradeDirection.BUY,
                        tag = ESTATE_BUY_OPTION_TAG,
                        onClick = { onSelectDirection(EstateTradeDirection.BUY) },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    EstateOptionButton(
                        label = ESTATE_SELL_LABEL,
                        selected = panel.direction == EstateTradeDirection.SELL,
                        tag = ESTATE_SELL_OPTION_TAG,
                        onClick = { onSelectDirection(EstateTradeDirection.SELL) },
                    )
                }
                if (panel.isStock) {
                    Text(
                        text = question(panel.asset),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .testTag(ESTATE_QUESTION_TAG),
                    )
                    OutlinedTextField(
                        value = panel.amount,
                        onValueChange = onAmountChange,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .focusRequester(amountFocus)
                            .testTag(ESTATE_AMOUNT_FIELD_TAG),
                    )
                    if (panel.parsedQuantity == null) {
                        Text(
                            text = ESTATE_AMOUNT_HINT_LABEL,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .testTag(ESTATE_AMOUNT_HINT_TAG),
                        )
                    }
                }
                Row(modifier = Modifier.padding(top = 16.dp)) {
                    Button(
                        onClick = onConfirm,
                        enabled = panel.canConfirm,
                        modifier = Modifier.testTag(ESTATE_CONFIRM_BUTTON_TAG),
                    ) {
                        Text(ESTATE_CONFIRM_LABEL)
                    }
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .testTag(ESTATE_CLOSE_BUTTON_TAG),
                    ) {
                        Text(ESTATE_CLOSE_LABEL)
                    }
                }
            }
        }
    }

    LaunchedEffect(panel.isStock) {
        if (panel.isStock) {
            amountFocus.requestFocus()
        }
    }
}

/** Строка значения панели: подпись контента ядра и значение снапшота как есть. */
@Composable
private fun EstateValueRow(label: String, value: String, valueTag: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(start = 16.dp)
                .testTag(valueTag),
        )
    }
}

/** Переключатель панели: выбранный — заливка, второй — контур. */
@Composable
private fun EstateOptionButton(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    if (selected) {
        Button(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(label) }
    }
}

/** Подпись актива — подписи панели показателей ([StatusPanel]) дословно. */
private fun assetLabel(asset: EstateAsset): String =
    when (asset) {
        EstateAsset.CAR -> StatusPanel.CAR
        EstateAsset.HOUSE -> StatusPanel.HOUSE
        EstateAsset.OIL -> StatusPanel.OIL
        EstateAsset.LAND -> StatusPanel.LAND
    }

/** Тег переключателя актива. */
private fun assetTag(asset: EstateAsset): String =
    when (asset) {
        EstateAsset.CAR -> ESTATE_CAR_OPTION_TAG
        EstateAsset.HOUSE -> ESTATE_HOUSE_OPTION_TAG
        EstateAsset.OIL -> ESTATE_OIL_OPTION_TAG
        EstateAsset.LAND -> ESTATE_LAND_OPTION_TAG
    }

/** Вопрос количества — канонический текст контента ядра для запасного актива. */
private fun question(asset: EstateAsset?): String =
    when (asset) {
        EstateAsset.OIL -> EstateMessages.ASK_BARRELS
        EstateAsset.LAND -> EstateMessages.ASK_ACRES
        EstateAsset.CAR, EstateAsset.HOUSE, null -> ""
    }

/** Уровень и стоимость уровневого актива: значения снапшота целым видом. */
private fun levelValue(level: Int, value: BigDecimal): String =
    level.toString() + ESTATE_LEVEL_VALUE_SEPARATOR + PartyMoneyFormat.formatGrobels(value)

/** Запас актива: не-денежная величина снапшота целым видом. */
private fun stockValue(value: Double): String = value.roundToLong().toString()
