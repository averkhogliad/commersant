package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal

/**
 * Интент банковской операции игрока: положить вклад ([OpenDeposit]) или взять
 * заём/кредит ([TakeLoan]).
 *
 * Операция — только намерение вызывающего: правила применения и явный результат
 * живут в чистой функции `BankOperations.apply` (`core/application/bank`).
 * Сумма операции — денежная величина `BigDecimal` со scale 2 (`MoneyMath`).
 *
 * Источник: `openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`;
 * design §«Модель банковских операций и результата».
 *
 * @property amount сумма операции
 */
sealed class BankOperation(
    open val amount: BigDecimal,
) {

    /** Вклад: сумма списывается с баланса игрока. */
    data class OpenDeposit(override val amount: BigDecimal) : BankOperation(amount)

    /** Заём/кредит: сумма зачисляется на баланс игрока. */
    data class TakeLoan(override val amount: BigDecimal) : BankOperation(amount)
}

/**
 * Явный результат применения банковской операции: применено ([Accepted]) или
 * отказ с причиной ([Rejected]).
 *
 * Отказ не меняет снимок партии: вызывающий получает входной снимок тождественно
 * (`openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`,
 * «Отказ при непроходимой проверке»).
 */
sealed class BankOperationResult {

    /** Операция применена: снимок партии обновлён. */
    data object Accepted : BankOperationResult()

    /** Операция отклонена; снимок партии остался входным. */
    data class Rejected(val reason: BankOperationRejectionReason) : BankOperationResult()
}

/**
 * Причина отказа банковской операции.
 *
 * `INSUFFICIENT_FUNDS` объединяет отказ вклада сверх баланса: лимит вклада и есть
 * баланс, отдельная причина лимита вклада не вводится (design §«Модель банковских
 * операций и результата»).
 */
enum class BankOperationRejectionReason {

    /** Сумма вклада больше баланса игрока до списания. */
    INSUFFICIENT_FUNDS,

    /** Сумма кредита больше заглушечного лимита (удвоенный баланс до зачисления). */
    LOAN_LIMIT_EXCEEDED,

    /** Сумма операции нулевая или отрицательная. */
    NON_POSITIVE_AMOUNT,
}
