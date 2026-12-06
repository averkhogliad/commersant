package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.ui.shared.content.BankMessages

/**
 * Фабрика сообщений результата банковской операции для единой очереди сообщений партии.
 *
 * Игровые тексты отказа — константы контент-слоя общего UI-модуля ([BankMessages], корпус §14.3);
 * формулировки успеха — хром UI-адаптера (design `add-bank-mechanics-ui` §4–§5).
 * Сообщение встаёт в ту же очередь, что начисления и поздравления: отдельного канала
 * и оверлея у операций нет.
 */
object BankOperationMessages {

    /** Хром адаптера: успешный вклад; сумма — целые гробли. */
    private const val DEPOSIT_OPENED_PREFIX: String = "Вклад открыт: "

    /** Хром адаптера: успешный заём; сумма — целые гробли. */
    private const val LOAN_TAKEN_PREFIX: String = "Заём получен: "

    /**
     * Сообщение успешной операции: заголовка нет, строка называет операцию и
     * применённую сумму целым числом гроблей. `when` по подтипу [BankOperation]
     * исчерпывающий, без `else`: новая операция ломает компиляцию.
     */
    fun accepted(operation: BankOperation): PartyMessage =
        PartyMessage(
            title = null,
            line = when (operation) {
                is BankOperation.OpenDeposit -> DEPOSIT_OPENED_PREFIX + PartyMoneyFormat.formatGrobels(operation.amount)
                is BankOperation.TakeLoan -> LOAN_TAKEN_PREFIX + PartyMoneyFormat.formatGrobels(operation.amount)
            },
        )

    /**
     * Сообщение отказа: заголовок и строка — канонические тексты банка (§14.3).
     * `when` по [BankOperationRejectionReason.entries] исчерпывающий, без `else`:
     * новая причина ломает компиляцию, причина без текста невозможна.
     */
    fun rejected(reason: BankOperationRejectionReason): PartyMessage =
        PartyMessage(
            title = BankMessages.SORRY,
            line = when (reason) {
                BankOperationRejectionReason.INSUFFICIENT_FUNDS,
                BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED,
                BankOperationRejectionReason.NON_POSITIVE_AMOUNT,
                -> BankMessages.TOO_MUCH
            },
        )
}
