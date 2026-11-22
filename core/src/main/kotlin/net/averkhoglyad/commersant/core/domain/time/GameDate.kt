package net.averkhoglyad.commersant.core.domain.time

/**
 * Игровая дата.
 *
 * Диапазоны повторяют модель оригинала: `month` 1..13 (13 — транзитный месяц
 * перехода года), `day` 1..32 (порог — длина месяца + 1).
 * Источник: `docs/original/6_technical_constraints.md` §2.4.2.
 */
data class GameDate(
    val year: Int,
    val month: Int,
    val day: Int,
) {
    init {
        require(year >= MIN_YEAR) { "year must be >= $MIN_YEAR, was $year" }
        require(month in MIN_MONTH..MAX_MONTH) { "month must be in $MIN_MONTH..$MAX_MONTH, was $month" }
        require(day in MIN_DAY..MAX_DAY) { "day must be in $MIN_DAY..$MAX_DAY, was $day" }
    }

    /** Транзитный месяц: в оригинале `month == 13` запускает годовой переход. */
    val isYearTransition: Boolean
        get() = month == MAX_MONTH

    companion object {
        const val MIN_YEAR: Int = 1999
        const val MIN_MONTH: Int = 1
        const val MAX_MONTH: Int = 13
        const val MIN_DAY: Int = 1
        const val MAX_DAY: Int = 32

        val START: GameDate = GameDate(year = MIN_YEAR, month = 1, day = 1)
    }
}
