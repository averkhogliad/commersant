package net.averkhoglyad.commersant.ui.shared.startup

import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.money.MoneyMath

/**
 * Операция банковской панели: вклад или заём.
 *
 * `when` по этому перечислению в [PartyComponent] исчерпывающий: новая операция ломает
 * компиляцию, а не молча остаётся без интента движку
 * (design `add-bank-mechanics-ui` §2).
 */
enum class BankOperationKind {

    /** Вклад: сумма списывается с баланса игрока. */
    DEPOSIT,

    /** Заём: сумма зачисляется на баланс игрока. */
    LOAN,
}

/**
 * Состояние банковской панели партии.
 *
 * Поле суммы — текст поля ввода, а не денежная величина: промежуточные состояния
 * («`,`, `-`, `0.`») обязаны быть представимы, разбор выполняется на границе
 * подтверждения. [parsedAmount] разбирает без `NumberFormat`/`Locale`: `trim()`,
 * запятая приводится к точке, затем `BigDecimal`; нечисловой текст даёт `null`.
 * Разобранная сумма нормализуется [MoneyMath.normalize] к scale 2, поэтому `0.001`
 * даёт `0.00`. [canConfirm] считается по нормализованному значению: подтверждение
 * доступно только при разобранной положительной сумме
 * (design `add-bank-mechanics-ui` §2; delta `game/bank-ui` «Проверка суммы ввода»).
 *
 * @property operation выбранная операция; по умолчанию вклад
 * @property amount текст поля суммы как его ввёл игрок
 */
data class BankPanelState(
    val operation: BankOperationKind = BankOperationKind.DEPOSIT,
    val amount: String = "",
) {

    /** Разобранная и нормализованная сумма; `null` — текст не является числом. */
    val parsedAmount: BigDecimal?
        get() {
            val text = amount.trim().replace(COMMA, DOT)
            if (text.isEmpty()) {
                return null
            }
            return try {
                MoneyMath.normalize(BigDecimal(text))
            } catch (_: NumberFormatException) {
                null
            }
        }

    /** Подтверждение доступно только при разобранной положительной сумме. */
    val canConfirm: Boolean
        get() = parsedAmount?.signum()?.let { it > 0 } == true

    private companion object {
        /** Разделитель дробной части, принятый полем ввода. */
        const val COMMA: Char = ','

        /** Канонический разделитель дробной части [BigDecimal]. */
        const val DOT: Char = '.'
    }
}
