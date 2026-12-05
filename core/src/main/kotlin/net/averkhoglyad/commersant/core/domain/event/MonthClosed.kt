package net.averkhoglyad.commersant.core.domain.event

import net.averkhoglyad.commersant.core.domain.session.Estate
import java.time.YearMonth

/**
 * Месяц закрыт: календарная граница пройдена, месячный расчёт уже применён к снимку.
 *
 * @property closedMonth закрывшийся месяц, а не наступивший: 30 апреля 1999 → `1999-04`
 * @property estate имущество партии на момент закрытия месяца (из снимка партии,
 *   к которому применён расчёт; месячный расчёт имущество не меняет): уровни и
 *   стоимости авто и дома, запасы нефти и земли
 * @property taxes начисления месяца в фиксированном порядке: налог, счёт за дом, счёт за землю
 * @property bankUpdate предыдущие и текущие суммы вкладов и кредитов игрока
 * @property priceUpdates обновления цен активов за закрытый месяц
 * @property payoutReport отчёт о выплатах месяца: пункты и итог-сальдо; строится
 *   движком после расчёта, по умолчанию пуст до сборки отчёта
 */
data class MonthClosed(
    val closedMonth: YearMonth,
    val estate: Estate,
    val taxes: List<TaxCharge>,
    val bankUpdate: BankUpdate,
    val priceUpdates: List<PriceUpdate>,
    val payoutReport: PayoutReport = PayoutReport(),
) : GameEvent
