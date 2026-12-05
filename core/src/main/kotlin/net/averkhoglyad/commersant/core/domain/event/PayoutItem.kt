package net.averkhoglyad.commersant.core.domain.event

import java.math.BigDecimal

/**
 * Пункт отчёта о выплатах закрытого месяца.
 *
 * Пункт иммутабелен и не содержит текстов: подпись статьи — забота контента, а не
 * payload события.
 *
 * @property kind вид статьи отчёта
 * @property amount знаковая денежная сумма, `BigDecimal` scale 2: списание отрицательно,
 *   поступление положительно
 * @property direction направление пункта; хранится явно и не выводится из знака суммы
 */
data class PayoutItem(
    val kind: PayoutKind,
    val amount: BigDecimal,
    val direction: PayoutDirection,
)
