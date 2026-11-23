package net.averkhoglyad.commersant.core.domain.session

/**
 * Месячные структуры партии: истории цен и финансовые массивы за 12 месяцев.
 *
 * На старте истории цен разыгрываются, а обязательства, депозиты, кредиты и ставки
 * обнуляются. Индекс списка `month - 1` соответствует месяцу `1..12`.
 * Источник: `docs/original/2 §10.4`; критерий AC-S5.
 */
data class MonthlyStructures(
    /** История цены земли, `[200..399]`. */
    val landHistory: List<Double>,
    /** История мировой цены нефти, `[20..39]`. */
    val oilHistory: List<Double>,
    /** Срок погашения кредита по месяцам. */
    val loanDue: List<Double>,
    /** Срок погашения вклада по месяцам. */
    val depositMaturity: List<Double>,
    /** Суммы вкладов по месяцам. */
    val deposits: List<Double>,
    /** Суммы кредитов по месяцам. */
    val loans: List<Double>,
    /** Ставки кредита по месяцам. */
    val loanRates: List<Double>,
    /** Ставки вклада по месяцам. */
    val depositRates: List<Double>,
) {
    init {
        val sizes = listOf(
            landHistory.size,
            oilHistory.size,
            loanDue.size,
            depositMaturity.size,
            deposits.size,
            loans.size,
            loanRates.size,
            depositRates.size,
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
