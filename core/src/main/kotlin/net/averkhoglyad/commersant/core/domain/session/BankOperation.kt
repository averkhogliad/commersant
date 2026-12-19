package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal

/**
 * Интент банковской операции игрока: положить вклад ([OpenDeposit]) или взять
 * заём/кредит ([TakeLoan]).
 *
 * Операция — только намерение вызывающего: правила применения и явный результат
 * живут в чистой функции `BankOperations.apply` (`core/application/bank`).
 * Сумма операции — денежная величина `BigDecimal` со scale 2 (`MoneyMath`);
 * срок операции [term] — целое число месяцев оригинала («На какой срок
 * [1-11 месяцев]:», §14.3), допустимый диапазон закреплён
 * [MIN_TERM_MONTHS]/[MAX_TERM_MONTHS], применением и отказом управляет движок.
 *
 * Значения по умолчанию [STUB_DEPOSIT_TERM_MONTHS]/[STUB_LOAN_TERM_MONTHS]
 * воспроизводят прежнее заглушечное поведение срока (вклад — три закрытия
 * месяца, кредит — два) для конструирований без срока.
 *
 * Источник: `openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`,
 * дельта `openspec/changes/add-bank-term/specs/game/bank-operations/spec.md`;
 * design `add-bank-term` §1.
 *
 * @property amount сумма операции
 * @property term срок операции в месяцах, допустимый диапазон 1..11
 */
sealed class BankOperation(
    open val amount: BigDecimal,
) {

    /**
     * Вклад: сумма списывается с баланса игрока.
     * Срок [term] фиксируется в слоте месяца операции как срок выплаты вклада.
     */
    data class OpenDeposit(
        override val amount: BigDecimal,
        val term: Int = STUB_DEPOSIT_TERM_MONTHS,
    ) : BankOperation(amount)

    /**
     * Заём/кредит: сумма зачисляется на баланс игрока.
     * Срок [term] фиксируется в слоте месяца операции как срок погашения кредита.
     */
    data class TakeLoan(
        override val amount: BigDecimal,
        val term: Int = STUB_LOAN_TERM_MONTHS,
    ) : BankOperation(amount)

    companion object {

        /** Минимальный срок операции оригинала: один месяц (§14.3). */
        const val MIN_TERM_MONTHS: Int = 1

        /** Максимальный срок операции оригинала: одиннадцать месяцев (§14.3). */
        const val MAX_TERM_MONTHS: Int = 11

        /** Заглушечный срок вклада по умолчанию: три закрытия месяца. */
        const val STUB_DEPOSIT_TERM_MONTHS: Int = 3

        /** Заглушечный срок кредита по умолчанию: два закрытия месяца. */
        const val STUB_LOAN_TERM_MONTHS: Int = 2
    }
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
 * операций и результата»). `TERM_OUT_OF_BOUNDS` — срок интента вне диапазона
 * 1..11 месяцев (дельта `add-bank-term`, требование «Допустимый срок операции»);
 * из UI недостижима — подтверждение гейтируется разбором диапазона, причина
 * защищает контракт для не-UI вызывающих.
 */
enum class BankOperationRejectionReason {

    /** Сумма вклада больше баланса игрока до списания. */
    INSUFFICIENT_FUNDS,

    /** Сумма кредита больше заглушечного лимита (удвоенный баланс до зачисления). */
    LOAN_LIMIT_EXCEEDED,

    /** Сумма операции нулевая или отрицательная. */
    NON_POSITIVE_AMOUNT,

    /** Срок операции вне диапазона 1..11 месяцев. */
    TERM_OUT_OF_BOUNDS,
}
