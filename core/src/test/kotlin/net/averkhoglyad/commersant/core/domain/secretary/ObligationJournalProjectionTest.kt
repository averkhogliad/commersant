package net.averkhoglyad.commersant.core.domain.secretary

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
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
import kotlin.test.assertTrue

/**
 * Сценарии `game/secretary` R1–R5 (change `add-secretary-ui`, задачи 1.1):
 * состав строк по видам, сроки и суммы, сводка горизонта, порядок, детерминизм,
 * неизменность снимка и негативный скоуп (без счетов и мафии).
 */
class ObligationJournalProjectionTest {

    // R1, R2: состав строк стартовой партии и банковских слотов

    @Test
    fun `start session has no bank rows and keeps birthday and heating`() {
        val journal = project(session())

        assertEquals(2, journal.rows.size)
        assertFalse(journal.rows.any { it is ObligationRow.LoanRepayment || it is ObligationRow.DepositPayout })

        val birthday = journal.rows.filterIsInstance<ObligationRow.Birthday>().single()
        assertEquals(LocalDate.of(2000, 3, 15), birthday.date)
        assertEquals(2, birthday.termMonths)

        val heating = journal.rows.filterIsInstance<ObligationRow.Heating>().single()
        assertEquals(MoneyMath.of(5), heating.amount)
    }

    @Test
    fun `loan and deposit slots produce rows with terms and amounts`() {
        val journal = project(
            session(
                birthday = JUNE_BIRTHDAY,
                loans = moneySlot(index = 3, amount = 500),
                loanDue = termSlot(index = 3, term = 4.0),
                deposits = moneySlot(index = 5, amount = 200),
                depositMaturity = termSlot(index = 5, term = 2.0),
            ),
        )

        assertEquals(
            listOf(
                ObligationRow.DepositPayout(termMonths = 2, amount = MoneyMath.of(200)),
                ObligationRow.LoanRepayment(termMonths = 4, amount = MoneyMath.of(500)),
                ObligationRow.Birthday(termMonths = 5, date = LocalDate.of(2000, 6, 15)),
                ObligationRow.Heating(amount = MoneyMath.of(5)),
            ),
            journal.rows,
        )
    }

    @Test
    fun `settled slot removes its bank row and summary amount`() {
        val beforeSettlement = project(
            session(loans = moneySlot(index = 3, amount = 500), loanDue = termSlot(index = 3, term = 1.0)),
        )
        assertEquals(MoneyMath.of(500), beforeSettlement.summary.payable)
        assertTrue(beforeSettlement.rows.any { it is ObligationRow.LoanRepayment })

        val afterSettlement = project(session())

        assertFalse(afterSettlement.rows.any { it is ObligationRow.LoanRepayment })
        assertEquals(MoneyMath.of(0), afterSettlement.summary.payable)
        assertEquals(MoneyMath.of(0), afterSettlement.summary.net)
    }

    @Test
    fun `zero amount or non-positive term produces no bank row`() {
        val journal = project(
            session(
                loans = moneySlot(index = 0, amount = MoneyMath.of(0)),
                loanDue = termSlot(index = 0, term = 5.0),
                deposits = moneySlot(index = 1, amount = 100),
                depositMaturity = termSlot(index = 1, term = 0.0),
            ),
        )

        assertFalse(journal.rows.any { it is ObligationRow.LoanRepayment || it is ObligationRow.DepositPayout })
    }

    @Test
    fun `fractional slot term rounds up to whole months`() {
        val journal = project(
            session(loans = moneySlot(index = 0, amount = 100), loanDue = termSlot(index = 0, term = 1.5)),
        )

        val loan = journal.rows.filterIsInstance<ObligationRow.LoanRepayment>().single()
        assertEquals(2, loan.termMonths)
    }

    // R3: денежная сводка горизонта

    @Test
    fun `summary counts loan payable deposit receivable and their difference`() {
        val journal = project(
            session(
                loans = moneySlot(index = 0, amount = 500),
                loanDue = termSlot(index = 0, term = 4.0),
                deposits = moneySlot(index = 1, amount = 200),
                depositMaturity = termSlot(index = 1, term = 2.0),
            ),
        )

        assertEquals(MoneyMath.of(500), journal.summary.payable)
        assertEquals(MoneyMath.of(200), journal.summary.receivable)
        assertEquals(MoneyMath.of(-300), journal.summary.net)
    }

    @Test
    fun `summary is zero without bank obligations`() {
        val journal = project(session())

        assertEquals(ObligationSummary(), journal.summary)
        assertEquals(MoneyMath.of(0), journal.summary.payable)
        assertEquals(MoneyMath.of(0), journal.summary.receivable)
        assertEquals(MoneyMath.of(0), journal.summary.net)
    }

    @Test
    fun `several loans are summed and ordered by term`() {
        val journal = project(
            session(
                loans = moneySlots(0 to 250, 2 to 100),
                loanDue = terms(0 to 6.0, 2 to 3.0),
            ),
        )

        val loans = journal.rows.filterIsInstance<ObligationRow.LoanRepayment>()
        assertEquals(listOf(3, 6), loans.map { loan -> loan.termMonths })
        assertEquals(listOf(MoneyMath.of(100), MoneyMath.of(250)), loans.map { loan -> loan.amount })
        assertEquals(MoneyMath.of(350), journal.summary.payable)
    }

    // R4: порядок строк и границы состава

    @Test
    fun `rows are ordered by term with birthday in months and heating last`() {
        val journal = project(
            session(
                birthday = JUNE_BIRTHDAY,
                deposits = moneySlot(index = 0, amount = 200),
                depositMaturity = termSlot(index = 0, term = 1.0),
                loans = moneySlot(index = 1, amount = 500),
                loanDue = termSlot(index = 1, term = 3.0),
            ),
        )

        assertEquals(
            listOf(
                ObligationRow.DepositPayout::class,
                ObligationRow.LoanRepayment::class,
                ObligationRow.Birthday::class,
                ObligationRow.Heating::class,
            ),
            journal.rows.map { row -> row::class },
        )
        assertEquals(5, (journal.rows[2] as ObligationRow.Birthday).termMonths)
    }

    @Test
    fun `birthday today has todays date and zero months`() {
        val journal = project(
            session(
                date = LocalDate.of(2000, 3, 15),
                birthday = LocalDate.of(1975, 3, 15),
            ),
        )

        val birthday = journal.rows.filterIsInstance<ObligationRow.Birthday>().single()
        assertEquals(LocalDate.of(2000, 3, 15), birthday.date)
        assertEquals(0, birthday.termMonths)
    }

    @Test
    fun `passed birthday moves to the next year`() {
        val journal = project(
            session(
                date = LocalDate.of(2000, 4, 1),
                birthday = LocalDate.of(1975, 3, 15),
            ),
        )

        val birthday = journal.rows.filterIsInstance<ObligationRow.Birthday>().single()
        assertEquals(LocalDate.of(2001, 3, 15), birthday.date)
        assertEquals(11, birthday.termMonths)
    }

    @Test
    fun `taxes and mafia produce no journal rows or amounts`() {
        val journal = project(
            session(
                mafiaPercent = 50,
                houseTaxMultiplier = 0.21,
                landTaxMultiplier = 0.07,
            ),
        )

        assertEquals(
            listOf(ObligationRow.Birthday::class, ObligationRow.Heating::class),
            journal.rows.map { row -> row::class },
        )
        assertEquals(ObligationSummary(), journal.summary)
    }

    @Test
    fun `journal amounts are snapshot values only`() {
        val session = session(
            loans = moneySlot(index = 2, amount = 321),
            loanDue = termSlot(index = 2, term = 4.0),
            deposits = moneySlot(index = 3, amount = 123),
            depositMaturity = termSlot(index = 3, term = 2.0),
            heating = MoneyMath.of(7),
        )

        val snapshotAmounts = (
            session.bank.loans +
                session.bank.deposits +
                session.world.heatingOilCost
            ).toSet()
        val journalAmounts = project(session).rows.mapNotNull { row ->
            when (row) {
                is ObligationRow.LoanRepayment -> row.amount
                is ObligationRow.DepositPayout -> row.amount
                is ObligationRow.Heating -> row.amount
                is ObligationRow.Birthday -> null
            }
        }

        assertTrue(journalAmounts.isNotEmpty())
        journalAmounts.forEach { amount ->
            assertTrue(amount in snapshotAmounts, "$amount is not a snapshot value")
        }
    }

    // R5: детерминизм проекции и неизменность снимка

    @Test
    fun `equal snapshots produce equal journals and snapshot stays unchanged`() {
        val first = session(
            loans = moneySlot(index = 2, amount = 300),
            loanDue = termSlot(index = 2, term = 3.0),
            deposits = moneySlot(index = 4, amount = 100),
            depositMaturity = termSlot(index = 4, term = 1.0),
        )
        val second = session(
            loans = moneySlot(index = 2, amount = 300),
            loanDue = termSlot(index = 2, term = 3.0),
            deposits = moneySlot(index = 4, amount = 100),
            depositMaturity = termSlot(index = 4, term = 1.0),
        )
        assertNotSame(first, second)
        assertEquals(first, second)
        val before = first.deepCopy()

        val firstJournal = project(first)
        val secondJournal = project(second)

        assertEquals(firstJournal, secondJournal)
        assertEquals(firstJournal.rows, secondJournal.rows)
        assertEquals(firstJournal.summary, secondJournal.summary)
        assertEquals(before, first)
    }

    @Test
    fun `projection source does not reference a random source`() {
        val text = projectionSource().readText()
        val forbiddenType = "Random" + "Source"
        val forbiddenPackage = "ports" + ".random"

        assertFalse(forbiddenType in text, "projection must not mention $forbiddenType")
        assertFalse(forbiddenPackage in text, "projection must not import $forbiddenPackage")
    }

    // Фиксаторы снимка и слотов

    private fun project(session: GameSession): ObligationJournal =
        ObligationJournalProjection.project(session)

    private fun session(
        date: LocalDate = GameSession.START_DATE,
        birthday: LocalDate = DEFAULT_BIRTHDAY,
        loans: List<BigDecimal> = moneyZeros(),
        loanDue: List<Double> = termZeros(),
        deposits: List<BigDecimal> = moneyZeros(),
        depositMaturity: List<Double> = termZeros(),
        heating: BigDecimal = MoneyMath.of(5),
        mafiaPercent: Int = 0,
        houseTaxMultiplier: Double = 0.07,
        landTaxMultiplier: Double = 0.01,
    ): GameSession {
        val base = TestGameSessions.assembled(date)
        return base.copy(
            world = base.world.copy(
                heatingOilCost = heating,
                houseTaxMultiplier = houseTaxMultiplier,
                landTaxMultiplier = landTaxMultiplier,
            ),
            player = base.player.copy(
                birthday = birthday,
                mafiaPercent = mafiaPercent,
            ),
            bank = base.bank.copy(
                loans = loans,
                loanDue = loanDue,
                deposits = deposits,
                depositMaturity = depositMaturity,
            ),
        )
    }

    private fun moneySlot(index: Int, amount: Int): List<BigDecimal> =
        moneySlot(index = index, amount = MoneyMath.of(amount))

    private fun moneySlot(index: Int, amount: BigDecimal): List<BigDecimal> =
        List(BankState.MONTHS_COUNT) { month ->
            if (month == index) amount else MoneyMath.of(0)
        }

    private fun moneySlots(vararg slots: Pair<Int, Int>): List<BigDecimal> =
        List(BankState.MONTHS_COUNT) { month ->
            MoneyMath.of(slots.firstOrNull { slot -> slot.first == month }?.second ?: 0)
        }

    private fun termSlot(index: Int, term: Double): List<Double> =
        List(BankState.MONTHS_COUNT) { month ->
            if (month == index) term else 0.0
        }

    private fun terms(vararg slots: Pair<Int, Double>): List<Double> =
        List(BankState.MONTHS_COUNT) { month ->
            slots.firstOrNull { slot -> slot.first == month }?.second ?: 0.0
        }

    private fun moneyZeros(): List<BigDecimal> = List(BankState.MONTHS_COUNT) { MoneyMath.of(0) }

    private fun termZeros(): List<Double> = List(BankState.MONTHS_COUNT) { 0.0 }

    /** Копия снимка через конструкторы: проверка неизменности входного объекта. */
    private fun GameSession.deepCopy(): GameSession = copy(
        world = world.copy(brokenCarModels = world.brokenCarModels.toList()),
        player = player.copy(),
        estate = estate.copy(),
        bank = bank.copy(
            deposits = bank.deposits.toList(),
            loans = bank.loans.toList(),
            loanRates = bank.loanRates.toList(),
            depositRates = bank.depositRates.toList(),
            depositMaturity = bank.depositMaturity.toList(),
            loanDue = bank.loanDue.toList(),
        ),
        monthly = monthly.copy(
            landHistory = monthly.landHistory.toList(),
            oilHistory = monthly.oilHistory.toList(),
        ),
    )

    /**
     * Корень модуля `core`: из Gradle рабочий каталог теста — каталог модуля, из IDE —
     * корень репозитория.
     */
    private fun projectionSource(): File {
        val root = listOf(File("").absoluteFile, File("core").absoluteFile)
            .firstOrNull { candidate -> File(candidate, "src/main/kotlin").isDirectory }
            ?: error("cannot locate core module root from ${File("").absolutePath}")

        return File(
            root,
            "src/main/kotlin/net/averkhoglyad/commersant/core/domain/secretary/ObligationJournalProjection.kt",
        )
    }

    private companion object {
        val DEFAULT_BIRTHDAY: LocalDate = LocalDate.of(1975, 3, 15)
        val JUNE_BIRTHDAY: LocalDate = LocalDate.of(1975, 6, 15)
    }
}
