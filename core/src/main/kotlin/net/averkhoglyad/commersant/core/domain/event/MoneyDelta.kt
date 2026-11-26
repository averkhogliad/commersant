package net.averkhoglyad.commersant.core.domain.event

import java.math.BigDecimal

/**
 * Изменение денежной величины за закрытый месяц.
 *
 * @property previous значение до месячного расчёта
 * @property current значение после месячного расчёта
 */
data class MoneyDelta(
    val previous: BigDecimal,
    val current: BigDecimal,
)
