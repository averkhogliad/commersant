package net.averkhoglyad.commersant.core.domain.event

/**
 * Банковское обновление месяца: вклады и кредиты игрока до и после начисления процентов.
 *
 * Присутствует в payload всегда, в том числе при нулевых суммах (`0.00 → 0.00`).
 *
 * @property deposits изменение суммы вкладов
 * @property loans изменение суммы кредитов
 */
data class BankUpdate(
    val deposits: MoneyDelta,
    val loans: MoneyDelta,
)
