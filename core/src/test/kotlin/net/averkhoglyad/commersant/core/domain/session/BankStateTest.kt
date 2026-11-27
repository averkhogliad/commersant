package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.io.File
import java.lang.reflect.Modifier
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BankStateTest {

    // Состав и инвариант «ровно 12 записей»: 12 — принимается

    @Test
    fun `accepts twelve entries in every monthly array`() {
        val state = monthsFilled()

        assertEquals(12, BankState.MONTHS_COUNT)
        assertEquals(BankState.MONTHS_COUNT, state.deposits.size)
        assertEquals(BankState.MONTHS_COUNT, state.loans.size)
        assertEquals(BankState.MONTHS_COUNT, state.loanRates.size)
        assertEquals(BankState.MONTHS_COUNT, state.depositRates.size)
        assertEquals(BankState.MONTHS_COUNT, state.depositMaturity.size)
        assertEquals(BankState.MONTHS_COUNT, state.loanDue.size)
    }

    @Test
    fun `rejects eleven thirteen and empty monthly arrays`() {
        val invalidStates = invalidSizeStates()

        invalidStates.forEach { (label, build) ->
            assertFailsWith<IllegalArgumentException>("$label must be rejected") {
                build()
            }
        }
    }

    // Месячный слот: индекс списка `month - 1` соответствует месяцу 1..12

    @Test
    fun `maps month to list slot by month minus one`() {
        val state = monthsFilled()

        for (month in 1..BankState.MONTHS_COUNT) {
            val slot = month - 1

            assertEquals(moneyValue(month), state.deposits[slot], "deposits slot for month $month")
            assertEquals(moneyValue(month), state.loans[slot], "loans slot for month $month")
            assertEquals(month.toDouble(), state.loanRates[slot], "loanRates slot for month $month")
            assertEquals(month.toDouble(), state.depositRates[slot], "depositRates slot for month $month")
            assertEquals(
                month.toDouble(),
                state.depositMaturity[slot],
                "depositMaturity slot for month $month",
            )
            assertEquals(month.toDouble(), state.loanDue[slot], "loanDue slot for month $month")
        }
    }

    // Граница денежных и не-денежных величин

    @Test
    fun `declares only numeric bank fields`() {
        val instanceFields = BankState::class.java.declaredFields
            .filterNot { field -> Modifier.isStatic(field.modifiers) }
            .associate { field -> field.name to field.type }

        val expected = mapOf(
            "depositsTotal" to BigDecimal::class.java,
            "loansTotal" to BigDecimal::class.java,
            "deposits" to List::class.java,
            "loans" to List::class.java,
            "loanRates" to List::class.java,
            "depositRates" to List::class.java,
            "depositMaturity" to List::class.java,
            "loanDue" to List::class.java,
        )

        assertEquals(expected, instanceFields)
    }

    @Test
    fun `monthly amounts are money values with scale two`() {
        val state = TestGameSessions.assembled().bank

        (listOf(state.depositsTotal, state.loansTotal) + state.deposits + state.loans).forEach { value ->
            assertEquals(MoneyMath.MONEY_SCALE, value.scale(), "$value must have money scale")
        }
    }

    // Документация и отсутствие UI-привязок

    @Test
    fun `documentation references original memory map and economy reference`() {
        val text = bankStateSource().readText()
        val requiredReferences = listOf(
            "reverse/STATE_7.48.md",
            "§8",
            "§10.4",
            "docs/original/2_economy_and_assets.md",
            "3FFAh",
            "4018h",
            "401Eh",
            "4186h",
            "430Ch",
            "4348h",
            "437Eh",
            "43F6h",
        )

        requiredReferences.forEach { reference ->
            assertTrue(reference in text, "BankState documentation must reference '$reference'")
        }
        assertTrue("commersant.ui" !in text, "BankState must not reference UI packages")
    }

    private fun monthsFilled(): BankState = BankState(
        depositsTotal = moneyValue(1),
        loansTotal = moneyValue(2),
        deposits = months { index -> moneyValue(index + 1) },
        loans = months { index -> moneyValue(index + 1) },
        loanRates = months { index -> (index + 1).toDouble() },
        depositRates = months { index -> (index + 1).toDouble() },
        depositMaturity = months { index -> (index + 1).toDouble() },
        loanDue = months { index -> (index + 1).toDouble() },
    )

    private fun invalidSizeStates(): List<Pair<String, () -> BankState>> {
        val valid = monthsFilled()
        val invalidSizes = listOf(11, 13, 0)

        return buildList {
            invalidSizes.forEach { size ->
                add("deposits size $size" to { valid.copy(deposits = moneyMonths(size)) })
                add("loans size $size" to { valid.copy(loans = moneyMonths(size)) })
                add("loanRates size $size" to { valid.copy(loanRates = doubleMonths(size)) })
                add("depositRates size $size" to { valid.copy(depositRates = doubleMonths(size)) })
                add("depositMaturity size $size" to { valid.copy(depositMaturity = doubleMonths(size)) })
                add("loanDue size $size" to { valid.copy(loanDue = doubleMonths(size)) })
            }
        }
    }

    private fun moneyMonths(size: Int): List<BigDecimal> = List(size) { index -> moneyValue(index + 1) }

    private fun doubleMonths(size: Int): List<Double> = List(size) { index -> (index + 1).toDouble() }

    private fun <T> months(value: (Int) -> T): List<T> = List(BankState.MONTHS_COUNT) { month -> value(month) }

    private fun moneyValue(value: Int): BigDecimal = MoneyMath.of(value)

    /**
     * Корень модуля `core`: из Gradle рабочий каталог теста — каталог модуля, из IDE —
     * корень репозитория.
     */
    private fun bankStateSource(): File {
        val root = listOf(File("").absoluteFile, File("core").absoluteFile)
            .firstOrNull { candidate -> File(candidate, "src/main/kotlin").isDirectory }
            ?: error("cannot locate core module root from ${File("").absolutePath}")

        return File(
            root,
            "src/main/kotlin/net/averkhoglyad/commersant/core/domain/session/BankState.kt",
        )
    }
}
