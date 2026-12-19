package net.averkhoglyad.commersant.core.application.bank

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Вкладная ветка [BankOperations.apply] по требованиям
 * `openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`:
 * «Операция вклада», «Лимит вклада», «Отказ при непроходимой проверке»,
 * «Слот-ставка вклада записывается при открытии».
 */
class BankOperationsDepositTest {

    // Успешное применение: баланс, суммы, слот, срок и слот-ставка

    @Test
    fun `successful deposit debits balance and writes deposit slot maturity and rate`() {
        val input = session(balance = MoneyMath.of(1_000), creditInterest = 20, debtInterest = 11)

        val outcome = deposit(input, MoneyMath.of(400))
        val actual = outcome.session

        assertEquals(BankOperationResult.Accepted, outcome.result)
        assertEquals(MoneyMath.of(600), actual.player.balance)
        assertEquals(MoneyMath.of(400), actual.bank.depositsTotal)
        assertEquals(input.bank.deposits.replacing(MARCH_SLOT, MoneyMath.of(400)), actual.bank.deposits)
        assertEquals(
            input.bank.depositMaturity.replacing(MARCH_SLOT, BankOperations.DEPOSIT_TERM_MONTHS),
            actual.bank.depositMaturity,
        )
        assertEquals(input.bank.depositRates.replacing(MARCH_SLOT, 11.0), actual.bank.depositRates)
        assertEquals(MoneyMath.of(400), actual.bank.deposits[MARCH_SLOT])
        assertEquals(3.0, actual.bank.depositMaturity[MARCH_SLOT])
        assertEquals(11.0, actual.bank.depositRates[MARCH_SLOT])
    }

    // Два вклада одного месяца накапливаются в слоте

    @Test
    fun `two deposits in one month accumulate in the slot`() {
        val input = session(balance = MoneyMath.of(1_000), debtInterest = 11)

        val first = deposit(input, MoneyMath.of(100))
        val second = deposit(first.session, MoneyMath.of(100))

        assertEquals(BankOperationResult.Accepted, second.result)
        assertEquals(MoneyMath.of(800), second.session.player.balance)
        assertEquals(MoneyMath.of(200), second.session.bank.depositsTotal)
        assertEquals(MoneyMath.of(200), second.session.bank.deposits[MARCH_SLOT])
        assertEquals(3.0, second.session.bank.depositMaturity[MARCH_SLOT])
        assertEquals(11.0, second.session.bank.depositRates[MARCH_SLOT])
    }

    // Границы лимита включительные

    @Test
    fun `deposit equal to balance is accepted`() {
        val input = session(balance = MoneyMath.of(700))

        val outcome = deposit(input, MoneyMath.of(700))

        assertEquals(BankOperationResult.Accepted, outcome.result)
        assertEquals(MoneyMath.of(0), outcome.session.player.balance)
        assertEquals(MoneyMath.of(700), outcome.session.bank.depositsTotal)
        assertEquals(MoneyMath.of(700), outcome.session.bank.deposits[MARCH_SLOT])
    }

    // Отказы: сумма сверх баланса и неположительная сумма

    @Test
    fun `deposit above balance is rejected with insufficient funds`() {
        val input = session(balance = MoneyMath.of(500))

        val outcome = deposit(input, BigDecimal("500.01"))

        assertEquals(
            BankOperationResult.Rejected(BankOperationRejectionReason.INSUFFICIENT_FUNDS),
            outcome.result,
        )
        assertEquals(input, outcome.session)
    }

    @Test
    fun `non positive deposit amount is rejected`() {
        val input = session(balance = MoneyMath.of(500))

        listOf(BigDecimal("0.00"), BigDecimal("-100.00")).forEach { amount ->
            val outcome = deposit(input, amount)

            assertEquals(
                BankOperationResult.Rejected(BankOperationRejectionReason.NON_POSITIVE_AMOUNT),
                outcome.result,
                "amount $amount",
            )
            assertEquals(input, outcome.session, "amount $amount")
        }
    }

    @Test
    fun `rejected deposit returns input snapshot identically including slot rates and world rates`() {
        val applied = deposit(session(balance = MoneyMath.of(500), debtInterest = 11), MoneyMath.of(300))
        val input = applied.session

        val outcome = deposit(input, MoneyMath.of(300))

        assertEquals(
            BankOperationResult.Rejected(BankOperationRejectionReason.INSUFFICIENT_FUNDS),
            outcome.result,
        )
        assertEquals(input, outcome.session)
        assertEquals(input.bank.loanRates, outcome.session.bank.loanRates)
        assertEquals(input.bank.depositRates, outcome.session.bank.depositRates)
        assertEquals(input.bank.depositMaturity, outcome.session.bank.depositMaturity)
        assertEquals(input.world.creditInterest, outcome.session.world.creditInterest)
        assertEquals(input.world.debtInterest, outcome.session.world.debtInterest)
    }

    // Срок интента: слот получает срок операции, диапазон 1..11 валидируется движком

    @Test
    fun `explicit deposit term is written to the operation slot`() {
        val input = session(balance = MoneyMath.of(1_000))

        val outcome = BankOperations.apply(
            BankOperation.OpenDeposit(MoneyMath.of(400), term = 7),
            input,
        )

        assertEquals(BankOperationResult.Accepted, outcome.result)
        assertEquals(7.0, outcome.session.bank.depositMaturity[MARCH_SLOT])
    }

    @Test
    fun `deposit term boundaries one and eleven are accepted`() {
        val input = session(balance = MoneyMath.of(1_000))

        listOf(
            BankOperation.MIN_TERM_MONTHS,
            BankOperation.MAX_TERM_MONTHS,
        ).forEach { term ->
            val outcome = BankOperations.apply(
                BankOperation.OpenDeposit(MoneyMath.of(100), term = term),
                input,
            )

            assertEquals(
                BankOperationResult.Accepted,
                outcome.result,
                "term $term",
            )
            assertEquals(term.toDouble(), outcome.session.bank.depositMaturity[MARCH_SLOT], "term $term")
        }
    }

    @Test
    fun `deposit term outside one to eleven is rejected without changing the snapshot`() {
        val input = session(balance = MoneyMath.of(1_000))

        listOf(0, 12, -3).forEach { term ->
            val outcome = BankOperations.apply(
                BankOperation.OpenDeposit(MoneyMath.of(400), term = term),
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

    // Денежный масштаб результатов

    @Test
    fun `applied deposit amounts keep money scale two`() {
        val outcome = deposit(session(balance = MoneyMath.of(1_000)), BigDecimal("400"))

        val bank = outcome.session.bank
        listOf(
            outcome.session.player.balance,
            bank.depositsTotal,
            bank.deposits[MARCH_SLOT],
        ).forEach { value ->
            assertEquals(MoneyMath.MONEY_SCALE, value.scale(), "$value must have money scale")
        }
    }

    // Исчерпывающие `when` на обеих sealed-иерархиях — без `else`

    @Test
    fun `operation and result hierarchies are exhaustive without else`() {
        val operations = listOf(
            BankOperation.OpenDeposit(MoneyMath.of(100)),
            BankOperation.TakeLoan(MoneyMath.of(100)),
        )

        val operationLabels = operations.map { operation ->
            when (operation) {
                is BankOperation.OpenDeposit -> "deposit"
                is BankOperation.TakeLoan -> "loan"
            }
        }

        val results = listOf(
            BankOperationResult.Accepted,
            BankOperationResult.Rejected(BankOperationRejectionReason.INSUFFICIENT_FUNDS),
            BankOperationResult.Rejected(BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED),
            BankOperationResult.Rejected(BankOperationRejectionReason.NON_POSITIVE_AMOUNT),
        )

        val resultLabels = results.map { result ->
            when (result) {
                is BankOperationResult.Accepted -> "accepted"
                is BankOperationResult.Rejected -> "rejected ${result.reason}"
            }
        }

        assertEquals(listOf("deposit", "loan"), operationLabels)
        assertEquals(
            listOf(
                "accepted",
                "rejected INSUFFICIENT_FUNDS",
                "rejected LOAN_LIMIT_EXCEEDED",
                "rejected NON_POSITIVE_AMOUNT",
            ),
            resultLabels,
        )
    }

    // Детерминизм: файл не создаёт и не принимает источник случайности

    @Test
    fun `deposit branch does not create or accept a random source`() {
        val text = bankOperationsSource().readText()

        assertTrue("RandomSource" !in text, "BankOperations must not create or accept RandomSource")
    }

    // KDoc `apply` несёт RE-ссылку §15 и пояснение неинтуитивной связки веток

    @Test
    fun `apply documentation references original bank section fifteen`() {
        val text = bankOperationsSource().readText()
        val requiredReferences = listOf(
            "reverse/STATE_7.48.md",
            "§15",
            "430Ch",
            "4348h",
            "debtInterest",
            "неинтуитивна",
        )

        requiredReferences.forEach { reference ->
            assertTrue(
                reference in text,
                "BankOperations documentation must reference '$reference'",
            )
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

    private fun deposit(session: GameSession, amount: BigDecimal): BankOperationOutcome =
        BankOperations.apply(BankOperation.OpenDeposit(amount), session)

    private fun <T> List<T>.replacing(index: Int, value: T): List<T> =
        mapIndexed { position, existing -> if (position == index) value else existing }

    /**
     * Корень модуля `core`: из Gradle рабочий каталог теста — каталог модуля, из IDE —
     * корень репозитория.
     */
    private fun bankOperationsSource(): File {
        val root = listOf(File("").absoluteFile, File("core").absoluteFile)
            .firstOrNull { candidate -> File(candidate, "src/main/kotlin").isDirectory }
            ?: error("cannot locate core module root from ${File("").absolutePath}")

        return File(
            root,
            "src/main/kotlin/net/averkhoglyad/commersant/core/application/bank/BankOperation.kt",
        )
    }

    private companion object {
        /** Март: `monthValue = 3`, слот списка — `3 − 1 = 2`. */
        const val MARCH_SLOT: Int = 2

        val MARCH_DATE: LocalDate = LocalDate.of(1999, 3, 1)
    }
}
