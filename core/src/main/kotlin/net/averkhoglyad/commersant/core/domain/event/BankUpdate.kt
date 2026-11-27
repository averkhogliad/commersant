package net.averkhoglyad.commersant.core.domain.event

import java.math.BigDecimal

/**
 * Банковское обновление месяца: вклады и кредиты игрока до и после начисления процентов.
 *
 * Присутствует в payload всегда, в том числе при нулевых суммах (`0.00 → 0.00`).
 *
 * @property deposits изменение суммы вкладов
 * @property loans изменение суммы кредитов
 * @property depositPayout сумма выплаты вклада по сроку; `null` — выплаты по сроку не было
 * @property loanRepayment сумма погашения кредита по сроку; `null` — погашения по сроку не было
 */
data class BankUpdate(
    val deposits: MoneyDelta,
    val loans: MoneyDelta,
    val depositPayout: BigDecimal? = null,
    val loanRepayment: BigDecimal? = null,
)
