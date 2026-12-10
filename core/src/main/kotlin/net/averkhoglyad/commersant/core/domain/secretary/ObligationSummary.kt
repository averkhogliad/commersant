package net.averkhoglyad.commersant.core.domain.secretary

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal

/**
 * Денежная сводка горизонта журнала обязательств (`game/secretary` R3).
 *
 * Считаются только денежные строки банка: «к выплате» — сумма сумм строк кредита,
 * «к поступлению» — сумма сумм строк вклада, «итог» — разность поступления и выплаты.
 * День рождения (строка без суммы) и отопление (расход нефти) в сводку не входят.
 * Пустой набор банковских строк даёт нули.
 *
 * @property payable сумма к выплате по кредитам; у пустого набора — `0.00`
 * @property receivable сумма к поступлению по вкладам; у пустого набора — `0.00`
 * @property net итог `receivable − payable`; у пустого набора — `0.00`
 */
data class ObligationSummary(
    val payable: BigDecimal = MoneyMath.of(0),
    val receivable: BigDecimal = MoneyMath.of(0),
    val net: BigDecimal = MoneyMath.of(0),
)
