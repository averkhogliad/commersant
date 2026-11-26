package net.averkhoglyad.commersant.core.domain.event

import java.time.YearMonth

/**
 * Месяц закрыт: календарная граница пройдена, месячный расчёт уже применён к снимку.
 *
 * @property closedMonth закрывшийся месяц, а не наступивший: 30 апреля 1999 → `1999-04`
 * @property taxes начисления месяца в фиксированном порядке: налог, счёт за дом, счёт за землю
 * @property bankUpdate предыдущие и текущие суммы вкладов и кредитов игрока
 * @property priceUpdates обновления цен активов за закрытый месяц
 */
data class MonthClosed(
    val closedMonth: YearMonth,
    val taxes: List<TaxCharge>,
    val bankUpdate: BankUpdate,
    val priceUpdates: List<PriceUpdate>,
) : GameEvent
