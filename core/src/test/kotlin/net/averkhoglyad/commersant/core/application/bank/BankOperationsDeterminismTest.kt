package net.averkhoglyad.commersant.core.application.bank

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame

/**
 * Детерминизм [BankOperations.apply] по требованию
 * `openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`,
 * «Детерминизированное применение без источника случайности»: результат операции
 * определяется только снимком партии и суммой операции.
 *
 * Сценарий «Одна и та же операция даёт один и тот же результат»: два независимо
 * собранных равных снимка ([TestGameSessions.assembled]) дают равные балансы,
 * [BankState] и [BankOperationResult] для вклада и кредита, включая записанные
 * слот-ставки. Источник случайности тест не создаёт и не принимает — это
 * проверяется инспекцией исходника теста.
 */
class BankOperationsDeterminismTest {

    @Test
    fun `equal snapshots produce equal deposit outcomes`() {
        val first = session(balance = MoneyMath.of(1_000), creditInterest = 20, debtInterest = 11)
        val second = session(balance = MoneyMath.of(1_000), creditInterest = 20, debtInterest = 11)
        assertNotSame(first, second)
        assertEquals(first, second)

        val firstOutcome = deposit(first, MoneyMath.of(400))
        val secondOutcome = deposit(second, MoneyMath.of(400))

        assertEquals(BankOperationResult.Accepted, firstOutcome.result)
        assertEquals(firstOutcome.result, secondOutcome.result)
        assertEquals(firstOutcome.session.player.balance, secondOutcome.session.player.balance)
        assertEquals(MoneyMath.of(600), firstOutcome.session.player.balance)
        assertEquals(firstOutcome.session.bank, secondOutcome.session.bank)
        assertEquals(firstOutcome.session, secondOutcome.session)
        assertEquals(11.0, firstOutcome.session.bank.depositRates[MARCH_SLOT])
        assertEquals(
            firstOutcome.session.bank.depositRates[MARCH_SLOT],
            secondOutcome.session.bank.depositRates[MARCH_SLOT],
        )
        assertEquals(firstOutcome.session.bank.loanRates, secondOutcome.session.bank.loanRates)
    }

    @Test
    fun `equal snapshots produce equal loan outcomes`() {
        val first = session(balance = MoneyMath.of(500), creditInterest = 20, debtInterest = 11)
        val second = session(balance = MoneyMath.of(500), creditInterest = 20, debtInterest = 11)
        assertNotSame(first, second)
        assertEquals(first, second)

        val firstOutcome = loan(first, MoneyMath.of(300))
        val secondOutcome = loan(second, MoneyMath.of(300))

        assertEquals(BankOperationResult.Accepted, firstOutcome.result)
        assertEquals(firstOutcome.result, secondOutcome.result)
        assertEquals(firstOutcome.session.player.balance, secondOutcome.session.player.balance)
        assertEquals(MoneyMath.of(800), firstOutcome.session.player.balance)
        assertEquals(firstOutcome.session.bank, secondOutcome.session.bank)
        assertEquals(firstOutcome.session, secondOutcome.session)
        assertEquals(20.0, firstOutcome.session.bank.loanRates[MARCH_SLOT])
        assertEquals(
            firstOutcome.session.bank.loanRates[MARCH_SLOT],
            secondOutcome.session.bank.loanRates[MARCH_SLOT],
        )
        assertEquals(firstOutcome.session.bank.depositRates, secondOutcome.session.bank.depositRates)
    }

    @Test
    fun `test source does not create or import a random source`() {
        val text = determinismTestSource().readText()
        val forbiddenType = "Random" + "Source"
        val forbiddenPackage = "ports" + ".random"

        assertFalse(forbiddenType in text, "determinism test must not mention $forbiddenType")
        assertFalse(forbiddenPackage in text, "determinism test must not import $forbiddenPackage")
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

    private fun loan(session: GameSession, amount: BigDecimal): BankOperationOutcome =
        BankOperations.apply(BankOperation.TakeLoan(amount), session)

    /**
     * Корень модуля `core`: из Gradle рабочий каталог теста — каталог модуля, из IDE —
     * корень репозитория.
     */
    private fun determinismTestSource(): File {
        val root = listOf(File("").absoluteFile, File("core").absoluteFile)
            .firstOrNull { candidate -> File(candidate, "src/main/kotlin").isDirectory }
            ?: error("cannot locate core module root from ${File("").absolutePath}")

        return File(
            root,
            "src/test/kotlin/net/averkhoglyad/commersant/core/application/bank/BankOperationsDeterminismTest.kt",
        )
    }

    private companion object {
        /** Март: `monthValue = 3`, слот списка — `3 − 1 = 2`. */
        const val MARCH_SLOT: Int = 2

        val MARCH_DATE: LocalDate = LocalDate.of(1999, 3, 1)
    }
}
