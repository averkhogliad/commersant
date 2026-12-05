package net.averkhoglyad.commersant.core.domain.event

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal

/**
 * Отчёт о выплатах закрытого месяца: пункты в фиксированном порядке и итог-сальдо.
 *
 * Отчёт иммутабелен и не содержит текстов или ссылок на UI. Пустой отчёт допустим на
 * уровне типа: движок его не производит, но потребитель обрабатывает пустой список.
 *
 * @property items пункты отчёта
 * @property total итог, равный сумме знаковых сумм пунктов; `BigDecimal` scale 2,
 *   отрицательный итог допустим
 */
data class PayoutReport(
    val items: List<PayoutItem> = emptyList(),
    val total: BigDecimal = MoneyMath.of(0),
)
