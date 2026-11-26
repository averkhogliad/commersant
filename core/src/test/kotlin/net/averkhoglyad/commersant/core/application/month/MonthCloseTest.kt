package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.PriceAsset
import net.averkhoglyad.commersant.core.domain.event.PriceUpdate
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Источник случайности с заранее заданной последовательностью розыгрышей.
 *
 * Фиксирует запрошенные диапазоны и падает на непредусмотренном розыгрыше: тесты доказывают
 * и диапазоны, и точное число обращений, и отсутствие «вероятностных» ветвей (`nextDouble`).
 */
private class ScriptedRandomSource(vararg values: Int) : RandomSource {

    private val queue = ArrayDeque(values.toList())

    /** Диапазоны всех запрошенных розыгрышей в порядке вызова. */
    val requestedBounds = mutableListOf<IntRange>()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        requestedBounds += fromInclusive until untilExclusive
        val value = queue.removeFirstOrNull()
            ?: error("unexpected nextInt($fromInclusive, $untilExclusive): no scripted values left")
        check(value in fromInclusive until untilExclusive) {
            "scripted value $value is out of requested range [$fromInclusive, $untilExclusive)"
        }
        return value
    }

    override fun nextDouble(): Double = error("MonthClose must not draw doubles")

    /** Число неиспользованных розыгрышей; ненулевое значение означает лишний вызов. */
    val remaining: Int get() = queue.size
}

private val APRIL_30 = LocalDate.of(1999, 4, 30)
private val MAY_1 = LocalDate.of(1999, 5, 1)

private fun session(
    balance: String = "1000.00",
    depositsTotal: String = "1000.00",
    loansTotal: String = "500.00",
    landPrice: String = "250.00",
    oilPrice: String = "30.00",
    creditInterest: Int = 10,
    debtInterest: Int = 20,
): GameSession {
    val base = TestGameSessions.assembled()
    return base.copy(
        world = base.world.copy(
            landPrice = BigDecimal(landPrice),
            globalOilPrice = BigDecimal(oilPrice),
            creditInterest = creditInterest,
            debtInterest = debtInterest,
        ),
        player = base.player.copy(
            balance = BigDecimal(balance),
            depositsTotal = BigDecimal(depositsTotal),
            loansTotal = BigDecimal(loansTotal),
        ),
    )
}

private fun close(
    session: GameSession,
    random: RandomSource,
    previousDate: LocalDate = APRIL_30,
    nextDate: LocalDate = MAY_1,
): MonthCloseResult = MonthClose.close(
    session = session,
    previousDate = previousDate,
    nextDate = nextDate,
    random = random,
)

private fun MonthCloseResult.chargeAmounts(): List<BigDecimal> = event.taxes.map { charge -> charge.amount }

class MonthCloseTest {

    // R-M5, R-M5b: начисления месяца — по одному розыгрышу каждое, диапазон 0.01..1000.00

    @Test
    fun `charges and prices use five draws in fixed order`() {
        val random = ScriptedRandomSource(10_000, 20_000, 5_000, 500, 500)

        close(session(), random)

        assertEquals(
            listOf(1..100_000, 1..100_000, 1..100_000, -500..500, -500..500),
            random.requestedBounds,
        )
        assertEquals(0, random.remaining)
    }

    @Test
    fun `charge amounts cover both bounds of 0_01 to 1000_00`() {
        val lowest = close(session(), ScriptedRandomSource(1, 1, 1, 0, 0))
        val highest = close(
            session(balance = "100000.00"),
            ScriptedRandomSource(100_000, 100_000, 100_000, 0, 0),
        )

        assertEquals(
            listOf(BigDecimal("0.01"), BigDecimal("0.01"), BigDecimal("0.01")),
            lowest.chargeAmounts(),
        )
        assertEquals(
            listOf(BigDecimal("1000.00"), BigDecimal("1000.00"), BigDecimal("1000.00")),
            highest.chargeAmounts(),
        )
    }

    @Test
    fun `charges are ordered income house land in payload`() {
        val result = close(session(), ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0))

        assertEquals(
            listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND),
            result.event.taxes.map { charge -> charge.kind },
        )
        assertEquals(
            listOf(BigDecimal("100.00"), BigDecimal("200.00"), BigDecimal("50.00")),
            result.chargeAmounts(),
        )
    }

    @Test
    fun `charges are applied every month regardless of original periodicity`() {
        for (month in 1..12) {
            val closedMonth = YearMonth.of(1999, month)
            val result = close(
                session = session(),
                random = ScriptedRandomSource(1, 1, 1, 0, 0),
                previousDate = closedMonth.atEndOfMonth(),
                nextDate = closedMonth.atEndOfMonth().plusDays(1),
            )

            assertEquals(
                listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND),
                result.event.taxes.map { charge -> charge.kind },
            )
        }
    }

    // R-M5: списание с баланса, отрицательный баланс без банкротства

    @Test
    fun `balance decreases by the sum of all charges`() {
        val result = close(session(balance = "1000.00"), ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0))

        assertEquals(BigDecimal("650.00"), result.session.player.balance)
        assertEquals(BigDecimal("100.00"), result.event.taxes.first().amount)
    }

    @Test
    fun `negative balance is allowed and no bankruptcy happens`() {
        val result = close(session(balance = "50.00"), ScriptedRandomSource(6_000, 3_000, 1_000, 0, 0))

        assertEquals(BigDecimal("-50.00"), result.session.player.balance)
        assertEquals(3, result.event.taxes.size)
    }

    // R-M6: проценты по текущим ставкам ядра, без влияния на баланс

    @Test
    fun `deposits and loans accrue by core interest rates`() {
        val original = session(
            balance = "1000.00",
            depositsTotal = "1000.00",
            loansTotal = "500.00",
            creditInterest = 10,
            debtInterest = 20,
        )

        val result = close(original, ScriptedRandomSource(1, 1, 1, 0, 0))

        assertEquals(BigDecimal("1100.00"), result.session.player.depositsTotal)
        assertEquals(BigDecimal("600.00"), result.session.player.loansTotal)
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
                loans = MoneyDelta(BigDecimal("500.00"), BigDecimal("600.00")),
            ),
            result.event.bankUpdate,
        )
        assertEquals(BigDecimal("999.97"), result.session.player.balance)
    }

    @Test
    fun `zero bank amounts stay zero and bank update is present`() {
        val original = session(depositsTotal = "0.00", loansTotal = "0.00")

        val result = close(original, ScriptedRandomSource(1, 1, 1, 0, 0))

        assertEquals(BigDecimal("0.00"), result.session.player.depositsTotal)
        assertEquals(BigDecimal("0.00"), result.session.player.loansTotal)
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
                loans = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            ),
            result.event.bankUpdate,
        )
    }

    @Test
    fun `interest does not recalculate rates nor monthly bank arrays`() {
        val base = session(depositsTotal = "1000.00", loansTotal = "500.00")
        val original = base.copy(
            monthly = base.monthly.copy(
                deposits = List(12) { MoneyMath.of(100 + it) },
                loans = List(12) { MoneyMath.of(200 + it) },
                loanRates = List(12) { 1.5 + it },
                depositRates = List(12) { 2.5 + it },
                loanDue = List(12) { 10.0 + it },
                depositMaturity = List(12) { 20.0 + it },
            ),
        )

        val result = close(original, ScriptedRandomSource(1, 1, 1, 0, 0))

        assertEquals(original.world.creditInterest, result.session.world.creditInterest)
        assertEquals(original.world.debtInterest, result.session.world.debtInterest)
        assertEquals(original.monthly.deposits, result.session.monthly.deposits)
        assertEquals(original.monthly.loans, result.session.monthly.loans)
        assertEquals(original.monthly.loanRates, result.session.monthly.loanRates)
        assertEquals(original.monthly.depositRates, result.session.monthly.depositRates)
        assertEquals(original.monthly.loanDue, result.session.monthly.loanDue)
        assertEquals(original.monthly.depositMaturity, result.session.monthly.depositMaturity)
    }

    // R-M7: цены земли и нефти, диапазон -5%..+5%, HALF_UP, не ниже 0.01

    @Test
    fun `prices change within minus and plus five percent`() {
        val result = close(session(landPrice = "250.00", oilPrice = "30.00"), ScriptedRandomSource(1, 1, 1, -500, 500))

        assertEquals(
            listOf(
                PriceUpdate(PriceAsset.LAND, BigDecimal("250.00"), BigDecimal("237.50")),
                PriceUpdate(PriceAsset.OIL, BigDecimal("30.00"), BigDecimal("31.50")),
            ),
            result.event.priceUpdates,
        )
    }

    @Test
    fun `prices update both world values and payload histories of the next month`() {
        val original = session(landPrice = "250.00", oilPrice = "30.00")

        val result = close(original, ScriptedRandomSource(10_000, 20_000, 5_000, 500, 500))

        assertEquals(BigDecimal("262.50"), result.session.world.landPrice)
        assertEquals(BigDecimal("31.50"), result.session.world.globalOilPrice)
        assertEquals(
            listOf(
                PriceUpdate(PriceAsset.LAND, BigDecimal("250.00"), BigDecimal("262.50")),
                PriceUpdate(PriceAsset.OIL, BigDecimal("30.00"), BigDecimal("31.50")),
            ),
            result.event.priceUpdates,
        )
        assertEquals(BigDecimal("262.50"), result.session.monthly.landHistory[MAY_1.monthValue - 1])
        assertEquals(BigDecimal("31.50"), result.session.monthly.oilHistory[MAY_1.monthValue - 1])
        assertEquals(
            original.monthly.landHistory.filterIndexed { index, _ -> index != MAY_1.monthValue - 1 },
            result.session.monthly.landHistory.filterIndexed { index, _ -> index != MAY_1.monthValue - 1 },
        )
        assertEquals(
            original.monthly.oilHistory.filterIndexed { index, _ -> index != MAY_1.monthValue - 1 },
            result.session.monthly.oilHistory.filterIndexed { index, _ -> index != MAY_1.monthValue - 1 },
        )
    }

    @Test
    fun `zero price change keeps prices equal and is carried by payload`() {
        val original = session(landPrice = "250.00", oilPrice = "30.00")

        val result = close(original, ScriptedRandomSource(1, 1, 1, 0, 0))

        assertEquals(original.world.landPrice, result.session.world.landPrice)
        assertEquals(original.world.globalOilPrice, result.session.world.globalOilPrice)
        assertEquals(
            listOf(
                PriceUpdate(PriceAsset.LAND, BigDecimal("250.00"), BigDecimal("250.00")),
                PriceUpdate(PriceAsset.OIL, BigDecimal("30.00"), BigDecimal("30.00")),
            ),
            result.event.priceUpdates,
        )
    }

    @Test
    fun `price is rounded half up to two decimals`() {
        val result = close(session(landPrice = "251.00", oilPrice = "30.00"), ScriptedRandomSource(1, 1, 1, 1, 0))

        assertEquals(BigDecimal("251.03"), result.session.world.landPrice)
    }

    @Test
    fun `price never drops below one kopeck`() {
        val result = close(session(landPrice = "0.01", oilPrice = "0.01"), ScriptedRandomSource(1, 1, 1, -500, -500))

        assertEquals(BigDecimal("0.01"), result.session.world.landPrice)
        assertEquals(BigDecimal("0.01"), result.session.world.globalOilPrice)
    }

    // Граница месяца и неприкосновенность остального состояния

    @Test
    fun `closed month is the month of the previous date`() {
        val result = close(session(), ScriptedRandomSource(1, 1, 1, 0, 0))

        assertEquals(YearMonth.of(1999, 4), result.event.closedMonth)
    }

    @Test
    fun `december to january writes history index zero`() {
        val original = session(landPrice = "250.00", oilPrice = "30.00")

        val result = close(
            session = original,
            random = ScriptedRandomSource(1, 1, 1, 500, 500),
            previousDate = LocalDate.of(1999, 12, 31),
            nextDate = LocalDate.of(2000, 1, 1),
        )

        assertEquals(YearMonth.of(1999, 12), result.event.closedMonth)
        assertEquals(BigDecimal("262.50"), result.session.monthly.landHistory[0])
        assertEquals(BigDecimal("31.50"), result.session.monthly.oilHistory[0])
    }

    @Test
    fun `heating oil cost and asset price tables stay unchanged`() {
        val original = session()

        val result = close(original, ScriptedRandomSource(1, 1, 1, 500, 500))

        assertEquals(original.world.heatingOilCost, result.session.world.heatingOilCost)
        assertEquals(original.prices, result.session.prices)
    }

    // R-M7: формулы и пороги оригинала не применяются

    @Test
    fun `no probabilistic draw and no original threshold is applied`() {
        val random = ScriptedRandomSource(1, 1, 1, 0, 0)

        val result = close(session(), random)

        assertEquals(3, result.event.taxes.size)
        assertEquals(2, result.event.priceUpdates.size)
        assertEquals(0, random.remaining)
    }
}
