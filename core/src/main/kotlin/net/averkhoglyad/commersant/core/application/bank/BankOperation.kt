package net.averkhoglyad.commersant.core.application.bank

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
/**
 * Результат применения банковской операции: снимок после применения и явный результат.
 *
 * Паттерн `MonthCloseResult`: [session] — источник истины, [result] лишь описывает
 * переход. При отказе [session] тождественно равен входному снимку (баланс,
 * банковское состояние, слоты сумм, сроков и ставок не тронуты).
 *
 * @property session снимок после применения операции (входной — при отказе)
 * @property result явный результат: применено или отказ с причиной
 */
data class BankOperationOutcome(
    val session: GameSession,
    val result: BankOperationResult,
)

/**
 * Чистое применение банковских интентов к снимку партии.
 *
 * Правила применения, отказов и записи слот-ставок — в KDoc [apply].
 */
object BankOperations {

    /**
     * Заглушечный срок вклада, сохранён для существующих тестов: прокси
     * [BankOperation.STUB_DEPOSIT_TERM_MONTHS] (три закрытия месяца).
     */
    val DEPOSIT_TERM_MONTHS: Double = BankOperation.STUB_DEPOSIT_TERM_MONTHS.toDouble()

    /**
     * Заглушечный срок погашения кредита, сохранён для существующих тестов: прокси
     * [BankOperation.STUB_LOAN_TERM_MONTHS] (два закрытия месяца).
     */
    val LOAN_TERM_MONTHS: Double = BankOperation.STUB_LOAN_TERM_MONTHS.toDouble()

    /** Заглушечный лимит кредита: удвоенный баланс игрока до зачисления. */
    const val LOAN_LIMIT_MULTIPLIER: Int = 2

    /**
     * Применяет интент [operation] к снимку [session] и сообщает явный результат.
     *
     * Функция не мутирует входной снимок и не использует источник случайности: результат
     * определяется только снимком партии и суммой операции, поток розыгрышей партии не
     * затрагивается (`openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`,
     * «Детерминизированное применение без источника случайности»).
     *
     * Вклад (`OpenDeposit`, сумма `S`, срок `T`, месяцев):
     * - `S ≤ 0` → отказ [BankOperationRejectionReason.NON_POSITIVE_AMOUNT];
     * - `T` вне диапазона 1..11 → отказ [BankOperationRejectionReason.TERM_OUT_OF_BOUNDS]
     *   (дельта `add-bank-term`, требование «Допустимый срок операции»);
     * - `S > player.balance` до списания → отказ
     *   [BankOperationRejectionReason.INSUFFICIENT_FUNDS]; граница включительная —
     *   вклад, равный балансу, применяется;
     * - при успехе: `balance := normalize(balance − S)`,
     *   `depositsTotal := depositsTotal + S`; слот месяца операции
     *   `m = session.date.monthValue` (индекс `m − 1`): `deposits[m−1] += S`,
     *   `depositMaturity[m−1] := T` (срок интента в месяцах),
     *   `depositRates[m−1] := world.debtInterest.toDouble()` (см. ниже).
     *
     * Заём (`TakeLoan`, сумма `S`, срок `T`, месяцев):
     * - `S ≤ 0` → отказ [BankOperationRejectionReason.NON_POSITIVE_AMOUNT];
     * - `T` вне диапазона 1..11 → отказ [BankOperationRejectionReason.TERM_OUT_OF_BOUNDS];
     * - `S > LOAN_LIMIT_MULTIPLIER × player.balance` до зачисления → отказ
     *   [BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED]; граница включительная —
     *   заём, равный удвоенному балансу, применяется;
     * - при успехе: `balance := normalize(balance + S)`,
     *   `loansTotal := loansTotal + S`; слот месяца операции
     *   `m = session.date.monthValue` (индекс `m − 1`): `loans[m−1] += S`,
     *   `loanDue[m−1] := T` (срок интента в месяцах),
     *   `loanRates[m−1] := world.creditInterest.toDouble()` (см. ниже).
     *
     * Слот-ставка при открытии операции повторяет RE-факт §15 `reverse/STATE_7.48.md`
     * («Банк (F1)», строки 2509–2534): в кредитной ветке оригинала
     * `430Ch[m][P] := credit_interest`, во вкладной ветке
     * `4348h[m][P] := debt_interest`. Связка веток **неинтуитивна и воспроизводится
     * дословно**: ставка слота кредита берётся из кредитной ставки ядра
     * `world.creditInterest`, ставка слота вклада — из долговой ставки ядра
     * `world.debtInterest`; «зеркальная» связка (вклад →
     * `creditInterest`, заём → `debtInterest`) оригиналом не используется и не
     * допускается. Значение — мировая ставка ядра на момент операции (из применяемого
     * снимка); `Int`
     * процентных пунктов переводится в `Double` без пересчёта масштаба. Отказ операции
     * ставок не пишет; мировые ставки ядра операциями не изменяются.
     *
     * Сроки и слоты записываются при операции; их ежемесячная обработка выполняется
     * месячным расчётом (`game/month`, изменение `add-bank-payouts`): тик сроков
     * при закрытии месяца, выплата вклада и погашение кредита при наступлении срока
     * (design `add-bank-payouts` §«Правила выплаты и погашения»). Повторная операция
     * того же месяца накапливает сумму слота и
     * перезаписывает срок и слот-ставку значениями последней операции — известное
     * упрощение заглушки (design §«Правила применения операций в чистой функции»).
     *
     * @param operation интент банковской операции
     * @param session снимок партии до применения
     * @return снимок после применения и явный результат; при отказе — входной снимок
     */
    fun apply(operation: BankOperation, session: GameSession): BankOperationOutcome =
        when (operation) {
            is BankOperation.OpenDeposit -> applyDeposit(operation, session)
            is BankOperation.TakeLoan -> applyLoan(operation, session)
        }

    private fun applyDeposit(
        operation: BankOperation.OpenDeposit,
        session: GameSession,
    ): BankOperationOutcome {
        val amount = MoneyMath.normalize(operation.amount)
        if (amount.signum() <= 0) {
            return rejected(session, BankOperationRejectionReason.NON_POSITIVE_AMOUNT)
        }
        if (operation.term !in BankOperation.MIN_TERM_MONTHS..BankOperation.MAX_TERM_MONTHS) {
            return rejected(session, BankOperationRejectionReason.TERM_OUT_OF_BOUNDS)
        }
        val balance = session.player.balance
        if (amount > balance) {
            return rejected(session, BankOperationRejectionReason.INSUFFICIENT_FUNDS)
        }

        val monthIndex = session.date.monthValue - 1
        val bank = session.bank
        val updatedBank = bank.copy(
            depositsTotal = MoneyMath.normalize(bank.depositsTotal + amount),
            deposits = bank.deposits.replaced(
                monthIndex,
                MoneyMath.normalize(bank.deposits[monthIndex] + amount),
            ),
            depositRates = bank.depositRates.replaced(
                monthIndex,
                session.world.debtInterest.toDouble(),
            ),
            depositMaturity = bank.depositMaturity.replaced(monthIndex, operation.term.toDouble()),
        )

        return BankOperationOutcome(
            session = session.copy(
                player = session.player.copy(balance = MoneyMath.normalize(balance - amount)),
                bank = updatedBank,
            ),
            result = BankOperationResult.Accepted,
        )
    }

    /**
     * Кредитная ветка ([BankOperation.TakeLoan]): зачисление суммы на баланс, рост
     * итоговой суммы кредитов и запись слота месяца операции — суммы, срока
     * `operation.term` интента и слот-ставки `loanRates[m−1] := world.creditInterest`
     * (связка RE §15 `430Ch`, `reverse/STATE_7.48.md`, «Банк (F1)», строки
     * 2509–2534). Лимит — [LOAN_LIMIT_MULTIPLIER] × баланс до зачисления, граница
     * включительная; срок вне 1..11 отклоняется до проверок суммы.
     */
    private fun applyLoan(
        operation: BankOperation.TakeLoan,
        session: GameSession,
    ): BankOperationOutcome {
        val amount = MoneyMath.normalize(operation.amount)
        if (amount.signum() <= 0) {
            return rejected(session, BankOperationRejectionReason.NON_POSITIVE_AMOUNT)
        }
        if (operation.term !in BankOperation.MIN_TERM_MONTHS..BankOperation.MAX_TERM_MONTHS) {
            return rejected(session, BankOperationRejectionReason.TERM_OUT_OF_BOUNDS)
        }
        val balance = session.player.balance
        val limit = MoneyMath.multiplyBy(balance, LOAN_LIMIT_MULTIPLIER.toBigDecimal())
        if (amount > limit) {
            return rejected(session, BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED)
        }

        val monthIndex = session.date.monthValue - 1
        val bank = session.bank
        val updatedBank = bank.copy(
            loansTotal = MoneyMath.normalize(bank.loansTotal + amount),
            loans = bank.loans.replaced(
                monthIndex,
                MoneyMath.normalize(bank.loans[monthIndex] + amount),
            ),
            loanRates = bank.loanRates.replaced(
                monthIndex,
                session.world.creditInterest.toDouble(),
            ),
            loanDue = bank.loanDue.replaced(monthIndex, operation.term.toDouble()),
        )

        return BankOperationOutcome(
            session = session.copy(
                player = session.player.copy(balance = MoneyMath.normalize(balance + amount)),
                bank = updatedBank,
            ),
            result = BankOperationResult.Accepted,
        )
    }

    private fun rejected(
        session: GameSession,
        reason: BankOperationRejectionReason,
    ): BankOperationOutcome =
        BankOperationOutcome(session = session, result = BankOperationResult.Rejected(reason))

    private fun <T> List<T>.replaced(index: Int, value: T): List<T> =
        mapIndexed { position, existing -> if (position == index) value else existing }
}
