package net.averkhoglyad.commersant.core.domain.event

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal

/**
 * Отчёт о расходах закрытого месяца: пункты в фиксированном порядке и итог.
 *
 * Отчёт иммутабелен и не содержит текстов или ссылок на UI. Пустой отчёт допустим:
 * все начисления месяца округлились до нуля целых гроблей, и отображать нечего.
 *
 * @property items отображаемые расходные пункты; пункт, сумма которого после округления
 *   `HALF_UP` до целых гроблей равна `0`, в отчёт не входит
 * @property total итог, равный отрицательной сумме округлённых (`HALF_UP` до целых
 *   гроблей) значений отображаемых пунктов; `BigDecimal` scale 2; у пустого отчёта —
 *   `0.00`
 */
data class PayoutReport(
    val items: List<PayoutItem> = emptyList(),
    val total: BigDecimal = MoneyMath.of(0),
)
