package net.averkhoglyad.commersant.core.domain.event

import java.math.BigDecimal

/**
 * Начисление месяца: вид и денежная сумма к списанию с баланса игрока.
 *
 * @property kind вид начисления
 * @property amount сумма в деньгах, `BigDecimal` scale 2
 */
data class TaxCharge(
    val kind: TaxKind,
    val amount: BigDecimal,
)
