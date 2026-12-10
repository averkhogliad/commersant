package net.averkhoglyad.commersant.core.domain.secretary

import java.math.BigDecimal
import java.time.LocalDate

/**
 * Строка журнала обязательств партии (`game/secretary`, R1–R2, R4).
 *
 * Строка иммутабельна и не содержит текстов: подпись вида, обозначение срока и
 * форматирование даты — забота контент-слоя и рендеринга UI (ADR 0011), а не проекции
 * ядра. Срок строки — целые месяцы: срок банковского слота округляется вверх
 * (`add-secretary-ui` design §«Журнал — чистая проекция снимка»), день рождения несёт
 * полные календарные месяцы до ближайшей даты, у сегодняшнего дня рождения — `0`.
 *
 * Отопление — повторяющаяся строка без срока; в журнале она всегда последняя
 * (`game/secretary` R4). Суммы — значения снимка: `BigDecimal` scale 2 у банковских
 * строк и отопления, дата — честный календарь партии у дня рождения.
 */
sealed interface ObligationRow {

    /** Погашение кредита: сумма месячного слота и срок в целых месяцах до погашения. */
    data class LoanRepayment(
        /** Целые месяцы до погашения: срок слота `loanDue`, округлённый вверх. */
        val termMonths: Int,
        /** Сумма слота кредита снимка, `BigDecimal` scale 2. */
        val amount: BigDecimal,
    ) : ObligationRow

    /** Выплата вклада: сумма месячного слота и срок в целых месяцах до выплаты. */
    data class DepositPayout(
        /** Целые месяцы до выплаты: срок слота `depositMaturity`, округлённый вверх. */
        val termMonths: Int,
        /** Сумма слота вклада снимка, `BigDecimal` scale 2. */
        val amount: BigDecimal,
    ) : ObligationRow

    /** Ближайший наступающий день рождения игрока. */
    data class Birthday(
        /** Полные календарные месяцы до [date]; у сегодняшнего дня рождения — `0`. */
        val termMonths: Int,
        /** Ближайшая наступающая дата рождения по календарю партии. */
        val date: LocalDate,
    ) : ObligationRow

    /** Сезонное отопление наступающего месяца: повторяющийся расход нефти мира. */
    data class Heating(
        /** Стоимость отопления снимка `World.heatingOilCost`, `BigDecimal` scale 2. */
        val amount: BigDecimal,
    ) : ObligationRow
}
