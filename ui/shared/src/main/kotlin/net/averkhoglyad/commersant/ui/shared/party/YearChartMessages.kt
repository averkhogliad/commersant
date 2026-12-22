package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages

/**
 * Фабрика сцен годового графика из снимка партии (`game/year-review`, требования
 * «Две сцены годовых графиков при закрытии года», «Данные графика из снимка
 * партии»; design `add-year-price-charts` §«Источник точек — ряды истории из
 * снимка, срез как у биржи»).
 *
 * Сцены строятся только как реакция на `YearClosed`: снимок — единственный источник
 * точек, значения не пересчитываются и не вычисляются в UI. Срез — последние до
 * [ExchangePanelContent.HISTORY_WINDOW_SIZE] записей полных рядов
 * `World.oilPriceHistory` / `World.landPriceHistory` включительно с текущей ценой,
 * ровно то же правило среза, что у окна биржи. Заголовок актива — каноническая
 * строка ряда биржи из контент-слоя общего UI-модуля, без числа года; подпись
 * месяца — индекс записи среза (1..k, k ≤ 12).
 */
internal object YearChartMessages {

    /**
     * Две сцены годового обзора из текущего снимка: сначала график цены нефти,
     * затем график цены земли.
     */
    fun from(session: GameSession): List<PartyMessage> {
        val world = session.world
        return listOf(
            chart(label = ExchangeMessages.ROW_OIL, history = world.oilPriceHistory),
            chart(label = ExchangeMessages.ROW_LAND, history = world.landPriceHistory),
        )
    }

    /** Сцена графика: заголовок актива и срез последних до [ExchangePanelContent.HISTORY_WINDOW_SIZE] записей. */
    private fun chart(label: String, history: List<BigDecimal>): PartyMessage =
        PartyMessage(
            title = null,
            line = "",
            yearChart = YearChartMessage(
                label = label,
                points = history.takeLast(ExchangePanelContent.HISTORY_WINDOW_SIZE),
            ),
        )
}
