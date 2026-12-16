package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages

/**
 * Построение готового состояния окна биржи из снимка партии (`game/exchange-ui`,
 * требования «Срез истории по месяцам», «Информационная строка текущей цены»,
 * «Проекция таблицы из снимка»; design `add-exchange-ui` §«Отображение истории (срез)»).
 *
 * Единственная точка преобразования значений снимка в представление: срез «последние до
 * 12 записей» полных рядов `World.oilPriceHistory` / `World.landPriceHistory` (включая
 * текущую), подписи месяцев по индексу записи среза из контент-слоя и строки текущих
 * цен. Бизнес-вычислений нет: значения — элементы рядов снимка и его текущие цены;
 * форматируются только представление цен ([PartyMoneyFormat]) и подпись индекса
 * ([ExchangeMessages.monthLabel]). Календарные месяцы и даты UI не вычисляет. Поля
 * шага покупки ([ExchangePanelState.purchaseAsset], [ExchangePanelState.amount]) в
 * проекцию снимка не входят и остаются значениями по умолчанию: их ведёт компонент
 * окна и сохраняет при публикациях снимка.
 */
internal object ExchangePanelContent {

    /** Размер среза истории — «за год по месяцам»: последние до 12 записей включительно. */
    const val HISTORY_WINDOW_SIZE: Int = 12

    /** Собирает состояние окна из текущего снимка партии. */
    fun state(session: GameSession): ExchangePanelState {
        val world = session.world
        return ExchangePanelState(
            oilHistory = row(label = ExchangeMessages.ROW_OIL, history = world.oilPriceHistory),
            landHistory = row(label = ExchangeMessages.ROW_LAND, history = world.landPriceHistory),
            currentPrices = ExchangeCurrentPriceState(
                oil = PartyMoneyFormat.formatGrobels(world.globalOilPrice),
                land = PartyMoneyFormat.formatGrobels(world.landPrice),
            ),
        )
    }

    /**
     * Готовый ряд таблицы: срез последних до [HISTORY_WINDOW_SIZE] записей полного ряда
     * в порядке снимка (от старых к текущей) с подписью месяца — индексом в срезе (1..k).
     */
    private fun row(label: String, history: List<BigDecimal>): ExchangeHistoryRowState {
        val slice = history.takeLast(HISTORY_WINDOW_SIZE)
        return ExchangeHistoryRowState(
            label = label,
            records = slice.mapIndexed { index, price ->
                ExchangeHistoryRecordState(
                    month = ExchangeMessages.monthLabel(index + 1),
                    price = PartyMoneyFormat.formatGrobels(price),
                )
            },
        )
    }
}
