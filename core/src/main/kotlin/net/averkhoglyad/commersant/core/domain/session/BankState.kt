package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal

/**
 * Единое банковское состояние партии: суммы вкладов и кредитов и месячные массивы
 * вкладов, кредитов, ставок и сроков.
 *
 * Состав и структура повторяют карту памяти оригинала (`reverse/STATE_7.48.md` §8);
 * `P` — измерение игрока оригинала, в ремейке игрок один, поэтому величины
 * пер-игрокового состояния хранятся без него (решение design `add-bank-state`):
 * - [depositsTotal] — `deposits_sum[p]`, `3FFAh + P×6`;
 * - [loansTotal] — `loans_sum[p]`, `4018h + P×6`;
 * - [deposits] — `deposits[m][p]`, `401Eh + M×30 + P×6`;
 * - [loans] — `loans[m][p]`, `4186h + M×30 + P×6`;
 * - [loanRates] — `loan_rate[m][p]`, `430Ch + M×5 + P`;
 * - [depositRates] — `deposit_rate[m][p]`, `4348h + M×5 + P`;
 * - [depositMaturity] — `deposit_maturity[m][p]`, `437Eh + M×10 + P×2` (§9, фаза 10);
 * - [loanDue] — `loan_due[m][p]`, `43F6h + M×10 + P×2`.
 *
 * Индекс месячного списка `month - 1` соответствует месяцу `1..12`; каждый список
 * содержит ровно [MONTHS_COUNT] записей. Суммы вкладов и кредитов (итоговые и месячные) —
 * денежные `BigDecimal` со scale 2; ставки и сроки — не-денежные `Double`
 * (`game/money`).
 *
 * На старте все величины обнуляются без розыгрышей (`reverse/STATE_7.48.md` §8.1.0,
 * `docs/original/2_economy_and_assets.md` §10.4). Начисление процентов месяца
 * увеличивает суммы месячных слотов и пересчитывает из них итоговые суммы; ставки,
 * сроки и массивы ставок/сроков блок начисления не пересчитывает
 * (`reverse/STATE_7.48.md` §10, блок 4). Пересчёт ставок и обработку сроков при
 * закрытии месяца задаёт дельта `game/month` (изменения `add-month-recalc`,
 * `add-bank-accrual`, `add-bank-payouts`). Мировые ставки
 * `credit_interest` / `debt_interest` — глобальные
 * параметры [World], в банковское состояние не входят.
 *
 * Источник: `reverse/STATE_7.48.md` §8 (карта памяти, адреса полей), §8.1.0 (стартовое
 * обнуление), §10 блок 4 (начисление); `docs/original/2_economy_and_assets.md` §10.4
 * (месячные массивы `m = 1..12`).
 */
data class BankState(
    /** Сумма вкладов, `deposits_sum[p]`; на старте `0.00`. */
    val depositsTotal: BigDecimal,
    /** Сумма кредитов, `loans_sum[p]`; на старте `0.00`. */
    val loansTotal: BigDecimal,
    /** Месячные суммы вкладов, `deposits[m][p]`; 12 записей. */
    val deposits: List<BigDecimal>,
    /** Месячные суммы кредитов, `loans[m][p]`; 12 записей. */
    val loans: List<BigDecimal>,
    /** Ставки кредита по месяцам, `loan_rate[m][p]`; 12 записей. */
    val loanRates: List<Double>,
    /** Ставки вклада по месяцам, `deposit_rate[m][p]`; 12 записей. */
    val depositRates: List<Double>,
    /** Сроки выплаты вклада по месяцам, `deposit_maturity`; 12 записей. */
    val depositMaturity: List<Double>,
    /** Сроки погашения кредита по месяцам, `loan_due[m][p]`; 12 записей. */
    val loanDue: List<Double>,
) {
    init {
        val sizes = listOf(
            deposits.size,
            loans.size,
            loanRates.size,
            depositRates.size,
            depositMaturity.size,
            loanDue.size,
        )
        require(sizes.all { it == MONTHS_COUNT }) {
            "all monthly bank arrays must have $MONTHS_COUNT entries, were $sizes"
        }
    }

    companion object {
        /** Число месяцев в году — длина каждого месячного массива банка. */
        const val MONTHS_COUNT: Int = 12
    }
}
