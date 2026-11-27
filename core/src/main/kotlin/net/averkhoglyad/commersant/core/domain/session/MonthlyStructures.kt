package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal

/**
 * Месячные структуры партии: истории цен за 12 месяцев.
 *
 * На старте истории цен разыгрываются; индекс списка `month - 1` соответствует месяцу
 * `1..12`. История цены земли и история мировой цены нефти — денежные `BigDecimal`
 * со scale 2 (`openspec/changes/add-month-events/specs/game/money/spec.md`).
 *
 * Банковские суммы, ставки и сроки здесь не хранятся: они принадлежат единому
 * банковскому состоянию партии [BankState] (`GameSession.bank`).
 *
 * Источник: `docs/original/2 §10.4`; критерий AC-S5.
 */
data class MonthlyStructures(
    /** История цены земли, `[200..399]`. */
    val landHistory: List<BigDecimal>,
    /** История мировой цены нефти, `[20..39]`. */
    val oilHistory: List<BigDecimal>,
) {
    init {
        val sizes = listOf(
            landHistory.size,
            oilHistory.size,
        )
        require(sizes.all { it == MONTHS_COUNT }) {
            "all monthly arrays must have $MONTHS_COUNT entries, were $sizes"
        }
    }

    companion object {
        /** Число месяцев в году. */
        const val MONTHS_COUNT: Int = 12
    }
}
