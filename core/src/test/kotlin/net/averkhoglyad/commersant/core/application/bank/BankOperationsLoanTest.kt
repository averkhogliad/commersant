package net.averkhoglyad.commersant.core.application.bank

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Кредитная ветка [BankOperations.apply] по требованиям
 * `openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`:
 * «Операция кредита», «Лимит кредита», «Слот-ставка кредита записывается при
 * открытии», «Отказ при непроходимой проверке».
 */
class BankOperationsLoanTest {

    // Успешное применение: баланс, суммы, слот, срок и слот-ставка

    @Test
    fun `successful loan credits balance and writes loan slot due and rate`() {
        val input = session(balance = MoneyMath.of(500), creditInterest = 20, debtInterest = 11)

        val outcome = loan(input, MoneyMath.of(300))
        val actual = outcome.session

        assertEquals(BankOperationResult.Accepted, outcome.result)
        assertEquals(MoneyMath.of(800), actual.player.balance)
        assertEquals(MoneyMath.of(300), actual.bank.loansTotal)
        assertEquals(
            input.bank.loans.replacing(MARCH_SLOT, MoneyMath.of(300)),
            actual.bank.loans,
        )
        assertEquals(
            input.bank.loanDue.replacing(MARCH_SLOT, BankOperations.LOAN_TERM_MONTHS),
            actual.bank.loanDue,
        )
        assertEquals(
            input.bank.loanRates.replacing(MARCH_SLOT, 20.0),
            actual.bank.loanRates,
        )
        assertEquals(MoneyMath.of(300), actual.bank.loans[MARCH_SLOT])
        assertEquals(2.0, actual.bank.loanDue[MARCH_SLOT])
        assertEquals(20.0, actual.bank.loanRates[MARCH_SLOT])
    }

    // Границы лимита: равенство удвоенному балансу применяется, +0.01 отклоняется

    @Test
    fun `loan equal to double balance is accepted and above it is rejected`() {
        val input = session(balance = MoneyMath.of(500))

        val accepted = loan(input, MoneyMath.of(1_000))

        assertEquals(BankOperationResult.Accepted, accepted.result)
        assertEquals(MoneyMath.of(1_500), accepted.session.player.balance)
        assertEquals(MoneyMath.of(1_000), accepted.session.bank.loansTotal)
        assertEquals(MoneyMath.of(1_000), accepted.session.bank.loans[MARCH_SLOT])

        val rejectedOutcome = loan(input, BigDecimal("1000.01"))

        assertEquals(
            BankOperationResult.Rejected(BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED),
            rejectedOutcome.result,
        )
        assertEquals(input, rejectedOutcome.session)
    }

    // Неположительная сумма отклоняется

    @Test
    fun `non positive loan amount is rejected`() {
        val input = session(balance = MoneyMath.of(500))

        listOf(BigDecimal("0.00"), BigDecimal("-100.00")).forEach { amount ->
            val outcome = loan(input, amount)

            assertEquals(
                BankOperationResult.Rejected(BankOperationRejectionReason.NON_POSITIVE_AMOUNT),
                outcome.result,
                "amount $amount",
            )
            assertEquals(input, outcome.session, "amount $amount")
        }
    }

    // Отказ: снимок тождественен входному, включая слот-ставки и мировые ставки

    @Test
    fun `rejected loan returns input snapshot identically including slot rates and world rates`() {
        val applied = loan(
            session(balance = MoneyMath.of(500), creditInterest = 20, debtInterest = 11),
            MoneyMath.of(300),
        )
        val input = applied.session

        val outcome = loan(input, BigDecimal("1600.01"))

        assertEquals(
            BankOperationResult.Rejected(BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED),
            outcome.result,
        )
        assertEquals(input, outcome.session)
        assertEquals(input.bank.loanRates, outcome.session.bank.loanRates)
        assertEquals(input.bank.depositRates, outcome.session.bank.depositRates)
        assertEquals(input.bank.loanDue, outcome.session.bank.loanDue)
        assertEquals(input.world.creditInterest, outcome.session.world.creditInterest)
        assertEquals(input.world.debtInterest, outcome.session.world.debtInterest)
    }

    // Применённый кредит не меняет вкладные величины

    @Test
    fun `applied loan keeps deposit sums slots maturity and rates untouched`() {
        val seeded = BankOperations
            .apply(BankOperation.OpenDeposit(MoneyMath.of(200)), session(balance = MoneyMath.of(500)))
            .session

        val outcome = loan(seeded, MoneyMath.of(300))
        val actual = outcome.session

        assertEquals(BankOperationResult.Accepted, outcome.result)
        assertEquals(seeded.bank.depositsTotal, actual.bank.depositsTotal)
        assertEquals(seeded.bank.deposits, actual.bank.deposits)
        assertEquals(seeded.bank.depositMaturity, actual.bank.depositMaturity)
        assertEquals(seeded.bank.depositRates, actual.bank.depositRates)
    }

    // Срок интента: слот получает срок операции, диапазон 1..11 валидируется движком

    @Test
    fun `explicit loan term is written to the operation slot`() {
        val input = session(balance = MoneyMath.of(500))

        val outcome = BankOperations.apply(
            BankOperation.TakeLoan(MoneyMath.of(300), term = 5),
            input,
        )

        assertEquals(BankOperationResult.Accepted, outcome.result)
        assertEquals(5.0, outcome.session.bank.loanDue[MARCH_SLOT])
    }

    @Test
    fun `loan term boundaries one and eleven are accepted`() {
        val input = session(balance = MoneyMath.of(500))

        listOf(
            BankOperation.MIN_TERM_MONTHS,
            BankOperation.MAX_TERM_MONTHS,
        ).forEach { term ->
            val outcome = BankOperations.apply(
                BankOperation.TakeLoan(MoneyMath.of(100), term = term),
                input,
            )

            assertEquals(
                BankOperationResult.Accepted,
                outcome.result,
                "term $term",
            )
            assertEquals(term.toDouble(), outcome.session.bank.loanDue[MARCH_SLOT], "term $term")
        }
    }

    @Test
    fun `loan term outside one to eleven is rejected without changing the snapshot`() {
        val input = session(balance = MoneyMath.of(500))

        listOf(0, 12, -3).forEach { term ->
            val outcome = BankOperations.apply(
                BankOperation.TakeLoan(MoneyMath.of(300), term = term),
                input,
            )

            assertEquals(
                BankOperationResult.Rejected(BankOperationRejectionReason.TERM_OUT_OF_BOUNDS),
                outcome.result,
                "term $term",
            )
            assertEquals(input, outcome.session, "term $term")
        }
    }

    private fun session(
        balance: BigDecimal,
        date: LocalDate = MARCH_DATE,
        creditInterest: Int = 20,
        debtInterest: Int = 11,
    ): GameSession {
        val base = TestGameSessions.assembled(date)
        return base.copy(
            world = base.world.copy(
                creditInterest = creditInterest,
                debtInterest = debtInterest,
            ),
            player = base.player.copy(balance = balance),
        )
    }

    private fun loan(session: GameSession, amount: BigDecimal): BankOperationOutcome =
        BankOperations.apply(BankOperation.TakeLoan(amount), session)

    private fun <T> List<T>.replacing(index: Int, value: T): List<T> =
        mapIndexed { position, existing -> if (position == index) value else existing }

    private companion object {
        /** Март: `monthValue = 3`, слот списка — `3 − 1 = 2`. */
        const val MARCH_SLOT: Int = 2

        val MARCH_DATE: LocalDate = LocalDate.of(1999, 3, 1)
    }
}
