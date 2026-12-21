package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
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
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Источник случайности с заранее заданной последовательностью розыгрышей.
 *
 * Целые и дробные розыгрыши скрипторируются раздельными очередями; общий журнал [calls]
 * фиксирует фактический порядок обращений. Тест падает на непредусмотренном розыгрыше:
 * так доказываются и диапазоны, и точное число обращений, и порядок фаз.
 */
private class ScriptedRandomSource(vararg values: Int) : RandomSource {

    private val intQueue = ArrayDeque(values.toList())
    private val doubleQueue = ArrayDeque<Double>()

    /** Диапазоны всех запрошенных `nextInt` в порядке вызова. */
    val requestedBounds = mutableListOf<IntRange>()

    /** Выданные значения `nextDouble` в порядке вызова. */
    val requestedDoubles = mutableListOf<Double>()

    /** Журнал всех розыгрышей в фактическом порядке: `int(from,until)` и `double`. */
    val calls = mutableListOf<String>()

    /** Добавляет скриптованные значения `nextDouble` (отопление и последующие фазы). */
    fun withDoubles(vararg values: Double): ScriptedRandomSource = apply {
        doubleQueue.addAll(values.toList())
    }

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        requestedBounds += fromInclusive until untilExclusive
        calls += "int($fromInclusive,$untilExclusive)"
        val value = intQueue.removeFirstOrNull()
            ?: error("unexpected nextInt($fromInclusive, $untilExclusive): no scripted values left")
        check(value in fromInclusive until untilExclusive) {
            "scripted value $value is out of requested range [$fromInclusive, $untilExclusive)"
        }
        return value
    }

    override fun nextDouble(): Double {
        calls += "double"
        val value = doubleQueue.removeFirstOrNull()
            ?: error("unexpected nextDouble(): no scripted values left")
        requestedDoubles += value
        return value
    }

    /** Число неиспользованных розыгрышей; ненулевое значение означает лишний вызов. */
    val remaining: Int get() = intQueue.size + doubleQueue.size
}

private val APRIL_30 = LocalDate.of(1999, 4, 30)
private val MAY_1 = LocalDate.of(1999, 5, 1)
private val MAY_31 = LocalDate.of(1999, 5, 31)
private val JUNE_1 = LocalDate.of(1999, 6, 1)

private fun session(
    balance: String = "1000.00",
    depositsTotal: String = "1000.00",
    loansTotal: String = "500.00",
    landPrice: String = "250.00",
    oilPrice: String = "30.00",
    creditInterest: Int = 10,
    debtInterest: Int = 20,
    houseTaxMultiplier: Double = 0.07,
    landTaxMultiplier: Double = 0.01,
    notability: Double = 8_000.0,
): GameSession {
    val base = TestGameSessions.assembled()
    return base.copy(
        world = base.world
            .withPriceRevision(
                landPrice = BigDecimal(landPrice),
                oilPrice = BigDecimal(oilPrice),
            )
            .copy(
                creditInterest = creditInterest,
                debtInterest = debtInterest,
                houseTaxMultiplier = houseTaxMultiplier,
                landTaxMultiplier = landTaxMultiplier,
            ),
        player = base.player.copy(
            notability = notability,
            balance = BigDecimal(balance),
        ),
        bank = base.bank.copy(
            depositsTotal = BigDecimal(depositsTotal),
            loansTotal = BigDecimal(loansTotal),
        ),
    )
}

/**
 * Скрипт закрытия месяца: три начисления, условные розыгрыши долей фазы A, четыре
 * `nextDouble` ставок блока 5 (пара долговой, затем пара кредитной), условный clamp
 * долговой ставки, порог блока 6c и при `R < 0.75` — розыгрыши `UpdatePrices`
 * (земля, затем нефть; сбросы условные). `nextDouble` отопления, ставок и порога
 * добавляются отдельными очередями в порядке вызова.
 *
 * @param clampDraw значение `nextInt(0, 9)` для clamp-а; `null` — ставка не превышает
 *   порог и розыгрыш не потребляется
 * @param priceRecalcR порог блока 6c; по умолчанию `0.75` — пересчёта нет
 * @param landLossDraw значение raw-розыгрыша `nextInt(0, month×20)` — вычитаемое земли
 * @param landGainDraw значение raw-розыгрыша `nextInt(0, 200)` — добавка земли
 * @param landReset `true` — пересчёт земли в тесте выходит за границы, потребляется
 *   розыгрыш сброса [landResetDraw]
 * @param oilGainDraw значение raw-розыгрыша `nextInt(0, month×2)` — добавка нефти
 * @param oilLossDraw значение raw-розыгрыша `nextInt(0, 20)` — вычитаемое нефти
 * @param oilReset `true` — пересчёт нефти в тесте выходит за границы, потребляется
 *   розыгрыш сброса [oilResetDraw]
 * @param r1 `R1` долговой пары блока 5
 * @param r2 `R2` долговой пары блока 5
 * @param r3 `R1` кредитной пары блока 5; по умолчанию равен [r1] — кредитная ставка
 *   повторяет прежние ожидания тестов
 * @param r4 `R2` кредитной пары блока 5; по умолчанию равен [r2]
 */
private fun monthRandom(
    closedMonth: Int,
    incomeChargeCents: Int = 1,
    houseChargeCents: Int = 1,
    landChargeCents: Int = 1,
    houseShareDraw: Int = 0,
    landShareDraw: Int = 0,
    clampDraw: Int? = 0,
    priceRecalcR: Double = 0.75,
    landGainDraw: Int = 1,
    landLossDraw: Int = 1,
    landResetDraw: Int = 0,
    oilGainDraw: Int = 1,
    oilLossDraw: Int = 1,
    oilResetDraw: Int = 0,
    landReset: Boolean = false,
    oilReset: Boolean = false,
    heating: Double = 0.5,
    r1: Double = 0.5,
    r2: Double = 0.0,
    r3: Double = r1,
    r4: Double = r2,
): ScriptedRandomSource {
    val pricesRecalculated = priceRecalcR < 0.75
    val values = buildList {
        add(incomeChargeCents)
        add(houseChargeCents)
        add(landChargeCents)
        if (closedMonth % 3 == 0) add(houseShareDraw)
        if (closedMonth % 4 == 0) add(landShareDraw)
        if (clampDraw != null) add(clampDraw)
        if (pricesRecalculated) {
            // Порядок raw-розыгрышей UpdatePrices: земля — вычитаемое, затем добавка;
            // нефть — добавка, затем вычитаемое.
            add(landLossDraw)
            add(landGainDraw)
            if (landReset) add(landResetDraw)
            add(oilGainDraw)
            add(oilLossDraw)
            if (oilReset) add(oilResetDraw)
        }
    }
    return ScriptedRandomSource(*values.toIntArray()).withDoubles(heating, r1, r2, r3, r4, priceRecalcR)
}

private fun close(
    session: GameSession,
    random: RandomSource,
    previousDate: LocalDate = MAY_31,
    nextDate: LocalDate = JUNE_1,
): MonthCloseResult = MonthClose.close(
    session = session,
    previousDate = previousDate,
    nextDate = nextDate,
    random = random,
)

private fun MonthCloseResult.chargeAmounts(): List<BigDecimal> = event.taxes.map { charge -> charge.amount }

/**
 * Сессия с заданными месячными слотами банка: [depositSlots] и [loanSlots] —
 * отображения «индекс месяца `0..11` — пара `сумма` / `ставка слота`». Прочие поля
 * банка и снимка берутся из [session]; заданные слоты заменяют нулевые записи.
 */
private fun sessionWithSlots(
    depositSlots: Map<Int, Pair<String, Double>> = emptyMap(),
    loanSlots: Map<Int, Pair<String, Double>> = emptyMap(),
    balance: String = "1000.00",
    depositsTotal: String = "0.00",
    loansTotal: String = "0.00",
): GameSession {
    val base = session(balance = balance, depositsTotal = depositsTotal, loansTotal = loansTotal)
    val deposits = base.bank.deposits.toMutableList()
    val depositRates = base.bank.depositRates.toMutableList()
    depositSlots.forEach { (index, slot) ->
        deposits[index] = BigDecimal(slot.first)
        depositRates[index] = slot.second
    }
    val loans = base.bank.loans.toMutableList()
    val loanRates = base.bank.loanRates.toMutableList()
    loanSlots.forEach { (index, slot) ->
        loans[index] = BigDecimal(slot.first)
        loanRates[index] = slot.second
    }
    return base.copy(
        bank = base.bank.copy(
            deposits = deposits,
            depositRates = depositRates,
            loans = loans,
            loanRates = loanRates,
        ),
    )
}

/** Ожидание RE-формулы блока 4: слот `slot + slot × rate / 100`, `HALF_UP` scale 2. */
private fun accruedSlot(slot: BigDecimal, rate: Double): BigDecimal {
    val factor = BigDecimal.valueOf(rate).divide(BigDecimal.valueOf(100L))
    return MoneyMath.normalize(slot.add(MoneyMath.multiplyBy(slot, factor)))
}

class MonthCloseTest {

    // R-M5, R-M5b: начисления месяца — по одному розыгрышу каждое, диапазон 0.01..1000.00

    @Test
    fun `charges heating rates clamp threshold and price draws follow fixed order`() {
        val random = monthRandom(
            closedMonth = 5,
            incomeChargeCents = 10_000,
            houseChargeCents = 20_000,
            landChargeCents = 5_000,
            priceRecalcR = 0.0,
            landGainDraw = 20,
            landLossDraw = 10,
            oilGainDraw = 5,
            oilLossDraw = 2,
        )

        close(session(landPrice = "250.00", oilPrice = "160.00"), random)

        assertEquals(
            listOf(
                1..100_000,
                1..100_000,
                1..100_000,
                0..8,
                0..119,
                0..199,
                0..11,
                0..19,
            ),
            random.requestedBounds,
        )
        assertEquals(
            listOf(
                "int(1,100001)",
                "int(1,100001)",
                "int(1,100001)",
                "double",
                "double",
                "double",
                "double",
                "double",
                "int(0,9)",
                "double",
                "int(0,120)",
                "int(0,200)",
                "int(0,12)",
                "int(0,20)",
            ),
            random.calls,
        )
        assertEquals(listOf(0.5, 0.5, 0.0, 0.5, 0.0, 0.0), random.requestedDoubles)
        assertEquals(0, random.remaining)
    }

    @Test
    fun `charge amounts cover both bounds of 0_01 to 1000_00`() {
        val lowest = close(
            session(),
            monthRandom(5, incomeChargeCents = 1, houseChargeCents = 1, landChargeCents = 1),
        )
        val highest = close(
            session(balance = "100000.00"),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 100_000,
                houseChargeCents = 100_000,
                landChargeCents = 100_000,
            ),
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
        val result = close(
            session(),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 10_000,
                houseChargeCents = 20_000,
                landChargeCents = 5_000,
            ),
        )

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
                random = monthRandom(closedMonth = month),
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
        val result = close(
            session(balance = "1000.00"),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 10_000,
                houseChargeCents = 20_000,
                landChargeCents = 5_000,
            ),
        )

        assertEquals(BigDecimal("650.00"), result.session.player.balance)
        assertEquals(BigDecimal("100.00"), result.event.taxes.first().amount)
    }

    @Test
    fun `negative balance is allowed and no bankruptcy happens`() {
        val result = close(
            session(balance = "50.00"),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 6_000,
                houseChargeCents = 3_000,
                landChargeCents = 1_000,
            ),
        )

        assertEquals(BigDecimal("-50.00"), result.session.player.balance)
        assertEquals(3, result.event.taxes.size)
    }

    // R-M6, блок 4 (change add-bank-accrual): проценты по слотам, без влияния на баланс

    @Test
    fun `deposits and loans accrue by stored slot rates`() {
        val original = sessionWithSlots(
            depositSlots = mapOf(0 to ("1000.00" to 10.0)),
            loanSlots = mapOf(0 to ("500.00" to 20.0)),
            balance = "1000.00",
            depositsTotal = "1000.00",
            loansTotal = "500.00",
        )

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(BigDecimal("1100.00"), result.session.bank.deposits[0])
        assertEquals(BigDecimal("600.00"), result.session.bank.loans[0])
        assertEquals(BigDecimal("1100.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("600.00"), result.session.bank.loansTotal)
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
    fun `several non-zero slots are summed into totals`() {
        val original = sessionWithSlots(
            depositSlots = mapOf(0 to ("100.00" to 10.0), 11 to ("200.00" to 20.0)),
        )

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(BigDecimal("110.00"), result.session.bank.deposits[0])
        assertEquals(BigDecimal("240.00"), result.session.bank.deposits[11])
        assertEquals(BigDecimal("350.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
    }

    @Test
    fun `zero slots repair stale totals and publish zero bank update`() {
        val original = sessionWithSlots(depositsTotal = "1000.00", loansTotal = "500.00")

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("1000.00"), BigDecimal("0.00")),
                loans = MoneyDelta(BigDecimal("500.00"), BigDecimal("0.00")),
            ),
            result.event.bankUpdate,
        )
    }

    @Test
    fun `zero rate slot stays unchanged and enters the total`() {
        val original = sessionWithSlots(depositSlots = mapOf(3 to ("300.00" to 0.0)))

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(BigDecimal("300.00"), result.session.bank.deposits[3])
        assertEquals(BigDecimal("300.00"), result.session.bank.depositsTotal)
    }

    @Test
    fun `non-positive slots are skipped and not counted`() {
        val original = sessionWithSlots(
            depositSlots = mapOf(0 to ("-100.00" to 10.0)),
            loanSlots = mapOf(1 to ("0.00" to 20.0)),
        )

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(BigDecimal("-100.00"), result.session.bank.deposits[0])
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
    }

    @Test
    fun `slot accrual rounds once at the slot write with half up`() {
        val original = sessionWithSlots(depositSlots = mapOf(0 to ("333.33" to 1.5)))

        val result = close(original, monthRandom(closedMonth = 5))

        // 333.33 × 1.5 / 100 = 4.99995 → 5.00 (HALF_UP, scale 2); слот 338.33.
        assertEquals(BigDecimal("338.33"), result.session.bank.deposits[0])
        assertEquals(BigDecimal("338.33"), result.session.bank.depositsTotal)
    }

    @Test
    fun `accrual reads stored slot rates instead of world rates`() {
        val base = sessionWithSlots(
            depositSlots = mapOf(0 to ("1000.00" to 10.0)),
            loanSlots = mapOf(0 to ("500.00" to 20.0)),
        )
        // Ставка вклада слота = debtInterest, кредита = creditInterest (§15); значения
        // мировых ставок намеренно не совпадают со ставками слотов и зеркальны им:
        // заглушечное начисление по мировым ставкам дало бы 1350.00 и 725.00.
        val original = base.copy(world = base.world.copy(creditInterest = 35, debtInterest = 45))

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(BigDecimal("1100.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("600.00"), result.session.bank.loansTotal)
    }

    @Test
    fun `accrual changes only slot sums and totals`() {
        val base = sessionWithSlots(
            depositSlots = mapOf(0 to ("1000.00" to 10.0)),
            loanSlots = mapOf(2 to ("500.00" to 20.0)),
            depositsTotal = "1000.00",
            loansTotal = "500.00",
        )
        val original = base.copy(
            bank = base.bank.copy(
                depositMaturity = List(12) { 30.0 + it },
                loanDue = List(12) { 40.0 + it },
            ),
        )

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(original.bank.loanRates, result.session.bank.loanRates)
        assertEquals(original.bank.depositRates, result.session.bank.depositRates)
        // Обработка сроков (add-bank-payouts) тикает все ненулевые сроки на −1: слоты
        // и итоги меняет только начисление, сроки — отдельная фаза закрытия.
        assertEquals(List(12) { 29.0 + it }, result.session.bank.depositMaturity)
        assertEquals(List(12) { 39.0 + it }, result.session.bank.loanDue)
        assertEquals(BigDecimal("0.00"), result.session.bank.deposits[1])
        assertEquals(BigDecimal("0.00"), result.session.bank.loans[0])
        assertEquals(BigDecimal("999.97"), result.session.player.balance)
    }

    @Test
    fun `zero bank amounts stay zero and bank update is present`() {
        val original = session(depositsTotal = "0.00", loansTotal = "0.00")

        val result = close(original, monthRandom(closedMonth = 5))

        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
                loans = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            ),
            result.event.bankUpdate,
        )
    }

    @Test
    fun `rates are recalculated while slot rates stay unchanged and terms tick`() {
        val base = session(depositsTotal = "1000.00", loansTotal = "500.00")
        val original = base.copy(
            bank = base.bank.copy(
                deposits = List(12) { MoneyMath.of(100 + it) },
                loans = List(12) { MoneyMath.of(200 + it) },
                loanRates = List(12) { 1.5 + it },
                depositRates = List(12) { 2.5 + it },
                loanDue = List(12) { 10.0 + it },
                depositMaturity = List(12) { 20.0 + it },
            ),
        )

        val result = close(original, monthRandom(closedMonth = 5))

        // Блок 5: 8000 × (0.1 + 0 + 0.5/8) = 1300 → 1303 у обеих ставок по формуле;
        // clamp 6a заменяет долговую (1303 > 40) на nextInt(0, 9) + 31 = 31.
        assertEquals(1303, result.session.world.creditInterest)
        assertEquals(31, result.session.world.debtInterest)
        // Блок 4 начисляет суммы слотов по сохранённым ставкам, а ставки и сроки не трогает.
        assertEquals(
            List(12) { accruedSlot(MoneyMath.of(100 + it), 2.5 + it) },
            result.session.bank.deposits,
        )
        assertEquals(
            List(12) { accruedSlot(MoneyMath.of(200 + it), 1.5 + it) },
            result.session.bank.loans,
        )
        assertEquals(original.bank.loanRates, result.session.bank.loanRates)
        assertEquals(original.bank.depositRates, result.session.bank.depositRates)
        // Обработка сроков (add-bank-payouts) тикает все ненулевые сроки на −1, ставки
        // слотов остаются прежними.
        assertEquals(List(12) { 9.0 + it }, result.session.bank.loanDue)
        assertEquals(List(12) { 19.0 + it }, result.session.bank.depositMaturity)
    }

    // Блок 6c: условный плановый пересчёт цен формулами UpdatePrices §10

    @Test
    fun `prices are recalculated by formulas on fixed draws`() {
        // Сценарий дельты `game/month` «Цены пересчитаны по формулам»: наступает май,
        // raw-розыгрыши земли — вычитаемое `Random(100) = 0`, добавка `Random(200) = 199`;
        // нефти — добавка `Random(10) = 9`, вычитаемое `Random(20) = 0`.
        val random = monthRandom(
            closedMonth = 4,
            priceRecalcR = 0.0,
            landLossDraw = 0,
            landGainDraw = 199,
            oilGainDraw = 9,
            oilLossDraw = 0,
        )

        val result = close(
            session = session(landPrice = "250.00", oilPrice = "160.00"),
            random = random,
            previousDate = APRIL_30,
            nextDate = MAY_1,
        )

        // Земля: 250 + 199 − 0 = 449; нефть: 160 + 9 − 0 = 169.
        assertEquals(BigDecimal("449.00"), result.session.world.landPrice)
        assertEquals(BigDecimal("169.00"), result.session.world.globalOilPrice)
        assertEquals(
            listOf(
                PriceUpdate(PriceAsset.LAND, BigDecimal("250.00"), BigDecimal("449.00")),
                PriceUpdate(PriceAsset.OIL, BigDecimal("160.00"), BigDecimal("169.00")),
            ),
            result.event.priceUpdates,
        )
        assertEquals(BigDecimal("449.00"), result.session.monthly.landHistory[MAY_1.monthValue - 1])
        assertEquals(BigDecimal("169.00"), result.session.monthly.oilHistory[MAY_1.monthValue - 1])
        assertEquals(listOf(0..99, 0..199, 0..9, 0..19), random.requestedBounds.takeLast(4))
    }

    @Test
    fun `price draw dimensions use the arrived month 1 6 and 12`() {
        data class Case(val previousDate: LocalDate, val nextDate: LocalDate)

        val cases = listOf(
            Case(LocalDate.of(1999, 12, 31), LocalDate.of(2000, 1, 1)),
            Case(MAY_31, JUNE_1),
            Case(LocalDate.of(1999, 11, 30), LocalDate.of(1999, 12, 1)),
        )

        for (case in cases) {
            val nextMonth = case.nextDate.monthValue
            val random = monthRandom(
                closedMonth = case.previousDate.monthValue,
                priceRecalcR = 0.0,
                oilGainDraw = 1,
                oilLossDraw = 1,
            )

            close(
                session = session(landPrice = "250.00", oilPrice = "160.00"),
                random = random,
                previousDate = case.previousDate,
                nextDate = case.nextDate,
            )

            assertTrue(
                random.requestedBounds.contains(0 until nextMonth * 20),
                "land subtract draw for arrived month $nextMonth",
            )
            assertTrue(
                random.requestedBounds.contains(0 until nextMonth * 2),
                "oil add draw for arrived month $nextMonth",
            )
            assertEquals(0, random.remaining)
        }
    }

    @Test
    fun `land price resets below 22 and above 500`() {
        val below = close(
            session(landPrice = "23.00", oilPrice = "160.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                landGainDraw = 1,
                landLossDraw = 5,
                landReset = true,
                landResetDraw = 0,
            ),
        )
        val above = close(
            session(landPrice = "499.00", oilPrice = "160.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                landGainDraw = 199,
                landLossDraw = 0,
                landReset = true,
                landResetDraw = 199,
            ),
        )

        // 23 + 1 − 5 = 19 < 22 → сброс 0 + 200 = 200; 499 + 199 − 0 = 698 > 500 → 199 + 200 = 399.
        assertEquals(BigDecimal("200.00"), below.session.world.landPrice)
        assertEquals(BigDecimal("200.00"), below.event.priceUpdates.first().current)
        assertEquals(BigDecimal("399.00"), above.session.world.landPrice)
        assertEquals(BigDecimal("399.00"), above.event.priceUpdates.first().current)
    }

    @Test
    fun `oil price resets below 140 and above 180`() {
        val below = close(
            session(landPrice = "250.00", oilPrice = "141.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                oilGainDraw = 1,
                oilLossDraw = 3,
                oilReset = true,
                oilResetDraw = 19,
            ),
        )
        val above = close(
            session(landPrice = "250.00", oilPrice = "179.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                oilGainDraw = 5,
                oilLossDraw = 1,
                oilReset = true,
                oilResetDraw = 0,
            ),
        )

        // 141 + 1 − 3 = 139 < 140 → сброс 19 + 20 = 39; 179 + 5 − 1 = 183 > 180 → 0 + 20 = 20.
        assertEquals(BigDecimal("39.00"), below.session.world.globalOilPrice)
        assertEquals(BigDecimal("20.00"), above.session.world.globalOilPrice)
    }

    @Test
    fun `reset bounds 22 and 500 and 140 and 180 are inclusive`() {
        val landLowest = close(
            session(landPrice = "100.00", oilPrice = "160.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                landGainDraw = 1,
                landLossDraw = 79,
                oilGainDraw = 1,
                oilLossDraw = 1,
            ),
        )
        val landHighest = close(
            session(landPrice = "400.00", oilPrice = "160.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                landGainDraw = 199,
                landLossDraw = 99,
                oilGainDraw = 1,
                oilLossDraw = 1,
            ),
        )
        val oilLowest = close(
            session(landPrice = "250.00", oilPrice = "150.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                landGainDraw = 1,
                landLossDraw = 1,
                oilGainDraw = 9,
                oilLossDraw = 19,
            ),
        )
        val oilHighest = close(
            session(landPrice = "250.00", oilPrice = "170.00"),
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                landGainDraw = 1,
                landLossDraw = 1,
                oilGainDraw = 11,
                oilLossDraw = 1,
            ),
        )

        // Границы включительно: ровно 22 / 500 / 140 / 180 — сброс не выполняется.
        assertEquals(BigDecimal("22.00"), landLowest.session.world.landPrice)
        assertEquals(BigDecimal("500.00"), landHighest.session.world.landPrice)
        assertEquals(BigDecimal("140.00"), oilLowest.session.world.globalOilPrice)
        assertEquals(BigDecimal("180.00"), oilHighest.session.world.globalOilPrice)
    }

    @Test
    fun `update prices draws accept zero and upper bound of every raw dimension`() {
        // Наступает июнь: вычитаемое земли — [0..119], добавка земли — [0..199],
        // добавка нефти — [0..11], вычитаемое нефти — [0..19]. Первый прогон берёт
        // нижние границы вычитаемых и верхние — добавок, второй наоборот; значения
        // 0 и n−1 каждой размерности принимаются скриптованным источником.
        val upperGains = monthRandom(
            closedMonth = 5,
            priceRecalcR = 0.0,
            landLossDraw = 0,
            landGainDraw = 199,
            oilGainDraw = 0,
            oilLossDraw = 19,
        )
        val upperLosses = monthRandom(
            closedMonth = 5,
            priceRecalcR = 0.0,
            landLossDraw = 119,
            landGainDraw = 0,
            oilGainDraw = 11,
            oilLossDraw = 0,
        )

        val gains = close(session(landPrice = "250.00", oilPrice = "160.00"), upperGains)
        val losses = close(session(landPrice = "250.00", oilPrice = "160.00"), upperLosses)

        // 250 + 199 − 0 = 449; 160 + 0 − 19 = 141.
        assertEquals(BigDecimal("449.00"), gains.session.world.landPrice)
        assertEquals(BigDecimal("141.00"), gains.session.world.globalOilPrice)
        // 250 + 0 − 119 = 131; 160 + 11 − 0 = 171 — в границах сброса нет.
        assertEquals(BigDecimal("131.00"), losses.session.world.landPrice)
        assertEquals(BigDecimal("171.00"), losses.session.world.globalOilPrice)
        // Точные raw-границы: земля — вычитаемое, затем добавка; нефть — добавка,
        // затем вычитаемое.
        assertEquals(listOf(0..119, 0..199, 0..11, 0..19), upperGains.requestedBounds.takeLast(4))
        assertEquals(listOf(0..119, 0..199, 0..11, 0..19), upperLosses.requestedBounds.takeLast(4))
        assertEquals(0, upperGains.remaining)
        assertEquals(0, upperLosses.remaining)
    }

    @Test
    fun `update prices draws reject values outside raw bounds`() {
        // Значение n (вне `[0..n−1]`) отклоняется скриптованным источником: запрос
        // обёрточной границы `[1..n]` принял бы его, поэтому тест пинит raw-диапазон.
        assertFailsWith<IllegalStateException>("land subtract above month x 20 - 1") {
            close(session(), monthRandom(closedMonth = 5, priceRecalcR = 0.0, landLossDraw = 120))
        }
        assertFailsWith<IllegalStateException>("land add above 199") {
            close(session(), monthRandom(closedMonth = 5, priceRecalcR = 0.0, landGainDraw = 200))
        }
        assertFailsWith<IllegalStateException>("oil add above month x 2 - 1") {
            close(session(), monthRandom(closedMonth = 5, priceRecalcR = 0.0, oilGainDraw = 12))
        }
        assertFailsWith<IllegalStateException>("oil subtract above 19") {
            close(session(), monthRandom(closedMonth = 5, priceRecalcR = 0.0, oilLossDraw = 20))
        }
    }

    @Test
    fun `price recalculation updates world values payload and next month histories only`() {
        val original = session(landPrice = "250.00", oilPrice = "160.00")

        val result = close(
            original,
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 10_000,
                houseChargeCents = 20_000,
                landChargeCents = 5_000,
                priceRecalcR = 0.0,
                landGainDraw = 20,
                landLossDraw = 10,
                oilGainDraw = 5,
                oilLossDraw = 2,
            ),
        )

        assertEquals(BigDecimal("260.00"), result.session.world.landPrice)
        assertEquals(BigDecimal("163.00"), result.session.world.globalOilPrice)
        assertEquals(
            listOf(
                PriceUpdate(PriceAsset.LAND, BigDecimal("250.00"), BigDecimal("260.00")),
                PriceUpdate(PriceAsset.OIL, BigDecimal("160.00"), BigDecimal("163.00")),
            ),
            result.event.priceUpdates,
        )
        assertEquals(BigDecimal("260.00"), result.session.monthly.landHistory[JUNE_1.monthValue - 1])
        assertEquals(BigDecimal("163.00"), result.session.monthly.oilHistory[JUNE_1.monthValue - 1])
        assertEquals(
            original.monthly.landHistory.filterIndexed { index, _ -> index != JUNE_1.monthValue - 1 },
            result.session.monthly.landHistory.filterIndexed { index, _ -> index != JUNE_1.monthValue - 1 },
        )
        assertEquals(
            original.monthly.oilHistory.filterIndexed { index, _ -> index != JUNE_1.monthValue - 1 },
            result.session.monthly.oilHistory.filterIndexed { index, _ -> index != JUNE_1.monthValue - 1 },
        )
    }

    // Помесячная история цен в World (change add-price-history): закрытие месяца
    // дописывает ровно одну запись в каждый ряд независимо от результата пересчёта.

    @Test
    fun `price recalculation appends one world history entry per series`() {
        val original = session(landPrice = "250.00", oilPrice = "160.00")

        val result = close(
            original,
            monthRandom(
                closedMonth = 5,
                priceRecalcR = 0.0,
                landGainDraw = 20,
                landLossDraw = 10,
                oilGainDraw = 5,
                oilLossDraw = 2,
            ),
        )

        // Земля: 250 + 20 − 10 = 260; нефть: 160 + 5 − 2 = 163.
        assertEquals(
            listOf(BigDecimal("250.00"), BigDecimal("260.00")),
            result.session.world.landPriceHistory,
        )
        assertEquals(
            listOf(BigDecimal("160.00"), BigDecimal("163.00")),
            result.session.world.oilPriceHistory,
        )
        assertEquals(result.session.world.landPrice, result.session.world.landPriceHistory.last())
        assertEquals(result.session.world.globalOilPrice, result.session.world.oilPriceHistory.last())
        // Негатив: прежние записи рядов не меняются закрытием.
        assertEquals(original.world.landPriceHistory, result.session.world.landPriceHistory.dropLast(1))
        assertEquals(original.world.oilPriceHistory, result.session.world.oilPriceHistory.dropLast(1))
    }

    @Test
    fun `month close without recalculation appends the previous price`() {
        val original = session(landPrice = "250.00", oilPrice = "160.00")

        val result = close(original, monthRandom(closedMonth = 5, priceRecalcR = 0.75))

        assertEquals(emptyList(), result.event.priceUpdates)
        assertEquals(
            listOf(BigDecimal("250.00"), BigDecimal("250.00")),
            result.session.world.landPriceHistory,
        )
        assertEquals(
            listOf(BigDecimal("160.00"), BigDecimal("160.00")),
            result.session.world.oilPriceHistory,
        )
        assertEquals(original.world.landPriceHistory, result.session.world.landPriceHistory.dropLast(1))
        assertEquals(original.world.oilPriceHistory, result.session.world.oilPriceHistory.dropLast(1))
    }

    @Test
    fun `series of month closes adds exactly one entry per series per close`() {
        var current = session(landPrice = "250.00", oilPrice = "160.00")
        val startLandEntries = current.world.landPriceHistory.size
        val startOilEntries = current.world.oilPriceHistory.size
        val closes = listOf(
            Triple(MAY_31, JUNE_1, 5),
            Triple(LocalDate.of(1999, 6, 30), LocalDate.of(1999, 7, 1), 6),
            Triple(LocalDate.of(1999, 7, 31), LocalDate.of(1999, 8, 1), 7),
        )

        closes.forEachIndexed { index, (previousDate, nextDate, closedMonth) ->
            current = close(
                current,
                monthRandom(closedMonth = closedMonth),
                previousDate,
                nextDate,
            ).session

            assertEquals(startLandEntries + index + 1, current.world.landPriceHistory.size)
            assertEquals(startOilEntries + index + 1, current.world.oilPriceHistory.size)
            // Инвариант после каждой публикации: последняя запись равна текущей цене.
            assertEquals(current.world.landPrice, current.world.landPriceHistory.last())
            assertEquals(current.world.globalOilPrice, current.world.oilPriceHistory.last())
        }
    }

    @Test
    fun `threshold at 0_75 keeps prices payload and formula draws untouched`() {
        val original = session(landPrice = "250.00", oilPrice = "160.00")
        val random = monthRandom(closedMonth = 5, priceRecalcR = 0.75)

        val result = close(original, random)

        // Порог `R = 0.75` — не пересчёт: цены и payload пусты, розыгрыши формул не потреблены.
        assertEquals(BigDecimal("250.00"), result.session.world.landPrice)
        assertEquals(BigDecimal("160.00"), result.session.world.globalOilPrice)
        assertEquals(emptyList(), result.event.priceUpdates)
        assertEquals(BigDecimal("250.00"), result.session.monthly.landHistory[JUNE_1.monthValue - 1])
        assertEquals(BigDecimal("160.00"), result.session.monthly.oilHistory[JUNE_1.monthValue - 1])
        assertEquals(
            listOf(
                "int(1,100001)",
                "int(1,100001)",
                "int(1,100001)",
                "double",
                "double",
                "double",
                "double",
                "double",
                "int(0,9)",
                "double",
            ),
            random.calls,
        )
        assertEquals(0, random.remaining)
    }

    // Граница месяца и неприкосновенность остального состояния

    @Test
    fun `closed month is the month of the previous date`() {
        val result = close(session(), monthRandom(closedMonth = 5))

        assertEquals(YearMonth.of(1999, 5), result.event.closedMonth)
    }

    @Test
    fun `december to january writes current prices to history index zero without recalculation`() {
        val original = session(landPrice = "250.00", oilPrice = "160.00")

        val result = close(
            session = original,
            random = monthRandom(closedMonth = 12, priceRecalcR = 0.75),
            previousDate = LocalDate.of(1999, 12, 31),
            nextDate = LocalDate.of(2000, 1, 1),
        )

        // Блок 7 безусловен: порог не пройден, но истории наступившего января получают
        // текущие (неизменённые) цены.
        assertEquals(YearMonth.of(1999, 12), result.event.closedMonth)
        assertEquals(BigDecimal("250.00"), result.session.monthly.landHistory[0])
        assertEquals(BigDecimal("160.00"), result.session.monthly.oilHistory[0])
        assertEquals(emptyList(), result.event.priceUpdates)
    }

    // Фаза A: сезонный пересчёт стоимости отопления по закрывшемуся месяцу

    @Test
    fun `november heating uses winter divisor and round money scale`() {
        val result = close(
            session = session(oilPrice = "30.00"),
            random = monthRandom(closedMonth = 11, heating = 0.5),
            previousDate = LocalDate.of(1999, 11, 30),
            nextDate = LocalDate.of(1999, 12, 1),
        )

        // 30.00 × (1 + 0.5) / 2 = 22.50
        assertEquals(BigDecimal("22.50"), result.session.world.heatingOilCost)
    }

    @Test
    fun `autumn and summer heating divisors`() {
        val october = close(
            session = session(oilPrice = "30.00"),
            random = monthRandom(closedMonth = 10, heating = 1.0),
            previousDate = LocalDate.of(1999, 10, 31),
            nextDate = LocalDate.of(1999, 11, 1),
        )
        val july = close(
            session = session(oilPrice = "30.00"),
            random = monthRandom(closedMonth = 7, heating = 1.0),
            previousDate = LocalDate.of(1999, 7, 31),
            nextDate = LocalDate.of(1999, 8, 1),
        )

        // 30.00 × 2 / 3 и 30.00 × 2 / 4 с денежным округлением.
        assertEquals(BigDecimal("20.00"), october.session.world.heatingOilCost)
        assertEquals(BigDecimal("15.00"), july.session.world.heatingOilCost)
    }

    @Test
    fun `heating divisor is selected by closed month not by arrived month`() {
        val result = close(
            session = session(oilPrice = "30.00"),
            random = monthRandom(closedMonth = 10, heating = 0.5),
            previousDate = LocalDate.of(1999, 10, 31),
            nextDate = LocalDate.of(1999, 11, 1),
        )

        // Закрылся октябрь (K = 3): 30.00 × 1.5 / 3 = 15.00, а не зимние 22.50.
        assertEquals(BigDecimal("15.00"), result.session.world.heatingOilCost)
    }

    @Test
    fun `heating replaces snapshot value only and keeps oil stock and asset offers`() {
        val original = session(oilPrice = "30.00")

        val result = close(original, monthRandom(closedMonth = 5, heating = 0.5))

        assertEquals(BigDecimal("11.25"), result.session.world.heatingOilCost)
        assertEquals(original.estate.oil, result.session.estate.oil)
        assertEquals(original.assetOffers, result.session.assetOffers)
    }

    // Фаза A: пересчёт долей налогов по календарю

    @Test
    fun `house tax share is recalculated in a month divisible by three`() {
        val result = close(
            session = session(houseTaxMultiplier = 0.11, landTaxMultiplier = 0.04),
            random = monthRandom(closedMonth = 3, houseShareDraw = 8),
            previousDate = LocalDate.of(1999, 3, 31),
            nextDate = LocalDate.of(1999, 4, 1),
        )

        assertEquals(0.15, result.session.world.houseTaxMultiplier, 1e-12)
        assertEquals(0.04, result.session.world.landTaxMultiplier, 1e-12)
    }

    @Test
    fun `house tax share covers both bounds inclusively`() {
        val lowest = close(
            session = session(),
            random = monthRandom(closedMonth = 3, houseShareDraw = 0),
            previousDate = LocalDate.of(1999, 3, 31),
            nextDate = LocalDate.of(1999, 4, 1),
        )
        val highest = close(
            session = session(),
            random = monthRandom(closedMonth = 3, houseShareDraw = 14),
            previousDate = LocalDate.of(1999, 3, 31),
            nextDate = LocalDate.of(1999, 4, 1),
        )

        assertEquals(0.07, lowest.session.world.houseTaxMultiplier, 1e-12)
        assertEquals(0.21, highest.session.world.houseTaxMultiplier, 1e-12)
    }

    @Test
    fun `land tax share is recalculated in a month divisible by four`() {
        val lowest = close(
            session = session(houseTaxMultiplier = 0.11, landTaxMultiplier = 0.04),
            random = monthRandom(closedMonth = 4, landShareDraw = 0),
            previousDate = APRIL_30,
            nextDate = MAY_1,
        )
        val highest = close(
            session = session(),
            random = monthRandom(closedMonth = 4, landShareDraw = 6),
            previousDate = APRIL_30,
            nextDate = MAY_1,
        )

        assertEquals(0.01, lowest.session.world.landTaxMultiplier, 1e-12)
        assertEquals(0.11, lowest.session.world.houseTaxMultiplier, 1e-12)
        assertEquals(0.07, highest.session.world.landTaxMultiplier, 1e-12)
    }

    @Test
    fun `only matching tax share is recalculated`() {
        val march = close(
            session = session(houseTaxMultiplier = 0.11, landTaxMultiplier = 0.04),
            random = monthRandom(closedMonth = 3, houseShareDraw = 8),
            previousDate = LocalDate.of(1999, 3, 31),
            nextDate = LocalDate.of(1999, 4, 1),
        )
        val april = close(
            session = session(houseTaxMultiplier = 0.11, landTaxMultiplier = 0.04),
            random = monthRandom(closedMonth = 4, landShareDraw = 6),
            previousDate = APRIL_30,
            nextDate = MAY_1,
        )
        val december = close(
            session = session(houseTaxMultiplier = 0.11, landTaxMultiplier = 0.04),
            random = monthRandom(closedMonth = 12, houseShareDraw = 14, landShareDraw = 6),
            previousDate = LocalDate.of(1999, 12, 31),
            nextDate = LocalDate.of(2000, 1, 1),
        )

        assertEquals(0.04, march.session.world.landTaxMultiplier, 1e-12)
        assertEquals(0.11, april.session.world.houseTaxMultiplier, 1e-12)
        assertEquals(0.21, december.session.world.houseTaxMultiplier, 1e-12)
        assertEquals(0.07, december.session.world.landTaxMultiplier, 1e-12)
    }

    @Test
    fun `may keeps both tax shares and consumes no share draws`() {
        val original = session(houseTaxMultiplier = 0.13, landTaxMultiplier = 0.05)
        val random = monthRandom(
            closedMonth = 5,
            incomeChargeCents = 10_000,
            houseChargeCents = 20_000,
            landChargeCents = 5_000,
        )

        val result = close(original, random)

        assertEquals(0.13, result.session.world.houseTaxMultiplier, 1e-12)
        assertEquals(0.05, result.session.world.landTaxMultiplier, 1e-12)
        assertEquals(
            listOf(1..100_000, 1..100_000, 1..100_000, 0..8),
            random.requestedBounds,
        )
        assertEquals(
            listOf(
                "int(1,100001)",
                "int(1,100001)",
                "int(1,100001)",
                "double",
                "double",
                "double",
                "double",
                "double",
                "int(0,9)",
                "double",
            ),
            random.calls,
        )
        assertEquals(listOf(0.5, 0.5, 0.0, 0.5, 0.0, 0.75), random.requestedDoubles)
        assertEquals(0, random.remaining)
    }

    @Test
    fun `phase A draws follow three charges and precede price recalculation`() {
        val random = monthRandom(
            closedMonth = 12,
            houseShareDraw = 8,
            landShareDraw = 2,
            priceRecalcR = 0.0,
            landGainDraw = 10,
            landLossDraw = 1,
            oilGainDraw = 1,
            oilLossDraw = 1,
        )

        close(
            session = session(landPrice = "250.00", oilPrice = "160.00"),
            random = random,
            previousDate = LocalDate.of(1999, 12, 31),
            nextDate = LocalDate.of(2000, 1, 1),
        )

        // 3 начисления -> отопление -> доля дома (месяц кратен трём) -> доля земли
        // (кратен четырём) -> четыре розыгрыша ставок блока 5 -> clamp 6a (долговая
        // ставка 2403 > 40) -> порог 6c -> UpdatePrices: земля (вычитаемое, добавка),
        // нефть (добавка, вычитаемое); сбросы не потребляются.
        assertEquals(
            listOf(
                "int(1,100001)",
                "int(1,100001)",
                "int(1,100001)",
                "double",
                "int(0,15)",
                "int(0,7)",
                "double",
                "double",
                "double",
                "double",
                "int(0,9)",
                "double",
                "int(0,20)",
                "int(0,200)",
                "int(0,2)",
                "int(0,20)",
            ),
            random.calls,
        )
        assertEquals(listOf(0.5, 0.5, 0.0, 0.5, 0.0, 0.0), random.requestedDoubles)
        assertEquals(0, random.remaining)
    }

    // Блок 6c: порог не пройден — условная пустота payload вместо безусловных обновлений

    @Test
    fun `threshold not passed publishes no price updates and keeps taxes`() {
        val random = monthRandom(closedMonth = 5)

        val result = close(session(), random)

        assertEquals(3, result.event.taxes.size)
        assertEquals(emptyList(), result.event.priceUpdates)
        assertEquals(6, random.requestedDoubles.size)
        assertEquals(0, random.remaining)
    }

    // Блок 5: пересчёт банковских ставок по заметности + clamp 6a

    @Test
    fun `bank rate formula uses notability and arrived month divisor`() {
        // Формула: trunc(9000 × (0.1 + 0 + 0.5/(nextMonth + 2))) + 3.
        // nextMonth = 5 (наступивший май): trunc(1542.857…) + 3 = 1545.
        assertEquals(2403, MonthClose.recalculatedBankRate(9000.0, 1, 0.5, 0.0))
        assertEquals(1545, MonthClose.recalculatedBankRate(9000.0, 5, 0.5, 0.0))
        assertEquals(1224, MonthClose.recalculatedBankRate(9000.0, 12, 0.5, 0.0))
    }

    @Test
    fun `bank rate formula covers several notability month and pair values`() {
        // Таблица формулы trunc(notability × (1/10 + R2/8.0 + R1/(nextMonth + 2))) + 3:
        // нулевые пары дают нижнюю ветвь trunc(notability × 0.1) + 3, R2 — слагаемое
        // /8.0, R1 — делитель nextMonth + 2.
        val cases = listOf(
            // notability, nextMonth, R1, R2 — expected
            listOf(300.0, 1.0, 0.0, 0.0) to 33,
            listOf(300.0, 5.0, 0.5, 0.0) to 54,
            listOf(5_556.0, 6.0, 0.0, 0.0) to 558,
            listOf(9_000.0, 5.0, 0.5, 0.0) to 1545,
            listOf(9_000.0, 12.0, 0.5, 0.0) to 1224,
            listOf(9_000.0, 5.0, 0.0, 0.8) to 1803,
            listOf(9_000.0, 5.0, 0.5, 0.8) to 2445,
        )

        cases.forEach { (input, expected) ->
            val (notability, nextMonth, r1, r2) = input
            assertEquals(
                expected,
                MonthClose.recalculatedBankRate(notability, nextMonth.toInt(), r1, r2),
                "notability=$notability nextMonth=$nextMonth R1=$r1 R2=$r2",
            )
        }
    }

    @Test
    fun `may arrival assigns 1545 to the formula and clamps debt`() {
        val result = close(
            session(notability = 9000.0),
            monthRandom(closedMonth = 4, r1 = 0.5, r2 = 0.0, clampDraw = 0),
            previousDate = APRIL_30,
            nextDate = MAY_1,
        )

        // Блок 5 назначает кредитной ставке 1545 по её паре; долговая (та же пара по
        // умолчанию) до clamp-а тоже 1545; clamp 6a заменяет долговую (1545 > 40)
        // на nextInt(0, 9) + 31 = 31.
        assertEquals(1545, result.session.world.creditInterest)
        assertEquals(31, result.session.world.debtInterest)
        assertEquals(1545, MonthClose.recalculatedBankRate(9000.0, MAY_1.monthValue, 0.5, 0.0))
    }

    @Test
    fun `zero rate draws give the lower formula branch`() {
        val result = close(
            session(notability = 5556.0),
            monthRandom(closedMonth = 5, r1 = 0.0, r2 = 0.0, clampDraw = 0),
        )

        // trunc(5556 × 0.1) + 3 = 558; clamp 6a заменяет только долговую ставку.
        assertEquals(558, MonthClose.recalculatedBankRate(5556.0, JUNE_1.monthValue, 0.0, 0.0))
        assertEquals(558, result.session.world.creditInterest)
        assertEquals(31, result.session.world.debtInterest)
    }

    @Test
    fun `global oil price does not affect recalculated rates`() {
        fun closeWithOilPrice(oilPrice: String): MonthCloseResult = close(
            session(notability = 9000.0, oilPrice = oilPrice),
            monthRandom(closedMonth = 4, r1 = 0.5, r2 = 0.0, clampDraw = 0),
            previousDate = APRIL_30,
            nextDate = MAY_1,
        )

        val cheap = closeWithOilPrice("30.00")
        val expensive = closeWithOilPrice("170.00")

        assertEquals(1545, cheap.session.world.creditInterest)
        assertEquals(cheap.session.world.creditInterest, expensive.session.world.creditInterest)
        assertEquals(cheap.session.world.debtInterest, expensive.session.world.debtInterest)
    }

    @Test
    fun `debt clamp keeps forty and replaces forty one`() {
        val forty = close(
            session(notability = 375.0),
            monthRandom(closedMonth = 5, r1 = 0.0, r2 = 0.0, clampDraw = null),
        )
        val fortyOneLowest = close(
            session(notability = 385.0),
            monthRandom(closedMonth = 5, r1 = 0.0, r2 = 0.0, clampDraw = 0),
        )
        val fortyOneHighest = close(
            session(notability = 385.0),
            monthRandom(closedMonth = 5, r1 = 0.0, r2 = 0.0, clampDraw = 8),
        )
        val thirtyNine = close(
            session(notability = 365.0),
            monthRandom(closedMonth = 5, r1 = 0.0, r2 = 0.0, clampDraw = null),
        )

        // trunc(37.5) + 3 = 40 — порог не превышен, обе ставки равны 40, замены нет.
        assertEquals(40, forty.session.world.creditInterest)
        assertEquals(40, forty.session.world.debtInterest)
        // trunc(38.5) + 3 = 41 — долговая заменена: 0 → 31, 8 → 39; кредитная не меняется.
        assertEquals(41, fortyOneLowest.session.world.creditInterest)
        assertEquals(31, fortyOneLowest.session.world.debtInterest)
        assertEquals(39, fortyOneHighest.session.world.debtInterest)
        // trunc(36.5) + 3 = 39 — замены нет.
        assertEquals(39, thirtyNine.session.world.debtInterest)
    }

    @Test
    fun `clamp replacement covers the whole 31 to 39 range and never yields 30`() {
        // Все допустимые значения raw-розыгрыша Random(9) = [0..8]: замена даёт
        // 31 + draw, поэтому 31 и 39 достижимы, а 30 — нет.
        val replaced = (0..8).map { draw ->
            close(
                session(notability = 385.0),
                monthRandom(closedMonth = 5, r1 = 0.0, r2 = 0.0, clampDraw = draw),
            ).session.world.debtInterest
        }

        assertEquals((31..39).toList(), replaced)
    }

    @Test
    fun `four rate draws follow phase A shares and interest accrual`() {
        val random = monthRandom(
            closedMonth = 12,
            houseShareDraw = 8,
            landShareDraw = 2,
            clampDraw = 0,
            priceRecalcR = 0.0,
            landGainDraw = 10,
            landLossDraw = 1,
            oilGainDraw = 1,
            oilLossDraw = 1,
        )

        close(
            session = session(notability = 9000.0, landPrice = "250.00", oilPrice = "160.00"),
            random = random,
            previousDate = LocalDate.of(1999, 12, 31),
            nextDate = LocalDate.of(2000, 1, 1),
        )

        // 3 начисления -> отопление -> доли дома и земли -> четыре nextDouble блока 5
        // (после начисления процентов, блока 4) -> clamp 6a -> порог 6c ->
        // розыгрыши UpdatePrices (сбросы не потребляются).
        assertEquals(
            listOf(
                "int(1,100001)",
                "int(1,100001)",
                "int(1,100001)",
                "double",
                "int(0,15)",
                "int(0,7)",
                "double",
                "double",
                "double",
                "double",
                "int(0,9)",
                "double",
                "int(0,20)",
                "int(0,200)",
                "int(0,2)",
                "int(0,20)",
            ),
            random.calls,
        )
        assertEquals(listOf(0.5, 0.5, 0.0, 0.5, 0.0, 0.0), random.requestedDoubles)
        assertEquals(0, random.remaining)
    }

    @Test
    fun `interest accrues at rates before recalculation`() {
        val original = sessionWithSlots(
            depositSlots = mapOf(0 to ("1000.00" to 10.0)),
            loanSlots = mapOf(0 to ("500.00" to 20.0)),
            depositsTotal = "1000.00",
            loansTotal = "500.00",
        ).let { base -> base.copy(player = base.player.copy(notability = 9000.0)) }

        val result = close(
            original,
            monthRandom(closedMonth = 4, r1 = 0.5, r2 = 0.0, clampDraw = 0),
            previousDate = APRIL_30,
            nextDate = MAY_1,
        )

        // Блок 4 начисляет по сохранённым ставкам слотов (10% и 20%), а не по 1545/31
        // пересчёта блока 5.
        assertEquals(BigDecimal("1100.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("600.00"), result.session.bank.loansTotal)
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
                loans = MoneyDelta(BigDecimal("500.00"), BigDecimal("600.00")),
            ),
            result.event.bankUpdate,
        )
        // Блок 5 после начисления процентов заменяет обе ставки.
        assertEquals(1545, result.session.world.creditInterest)
        assertEquals(31, result.session.world.debtInterest)
    }

    // Отчёт о расходах месяца (change polish-month-report): состав, фильтрация и итог

    @Test
    fun `payout report always carries three tax items in fixed order with negative amounts`() {
        val result = close(
            session(),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 10_000,
                houseChargeCents = 20_000,
                landChargeCents = 30_000,
            ),
        )

        val report = result.event.payoutReport

        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL, PayoutKind.LAND_BILL),
            report.items.map { item -> item.kind },
        )
        assertEquals(
            listOf(BigDecimal("-100.00"), BigDecimal("-200.00"), BigDecimal("-300.00")),
            report.items.map { item -> item.amount },
        )
        assertEquals(
            listOf(PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF),
            report.items.map { item -> item.direction },
        )
        assertEquals(BigDecimal("-600.00"), report.total)
        assertEquals(emptyList(), report.items.filter { item -> item.amount.signum() == 0 })
    }

    @Test
    fun `payout report tax items and total equal negative charges without bank events`() {
        val result = close(
            session(),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 10_000,
                houseChargeCents = 20_000,
                landChargeCents = 5_000,
            ),
        )

        val report = result.event.payoutReport
        val chargesTotal = result.event.taxes.fold(BigDecimal.ZERO) { sum, charge -> sum.add(charge.amount) }
        val itemsTotal = report.items.fold(BigDecimal.ZERO) { sum, item -> sum.add(item.amount) }

        assertEquals(chargesTotal.negate(), itemsTotal)
        assertEquals(itemsTotal, report.total)
        assertEquals(BigDecimal("-350.00"), report.total)
        // Без событий срока банковских пунктов нет; отчёт непуст за счёт трёх налоговых.
        assertEquals(3, report.items.size)
        assertNull(result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
    }

    @Test
    fun `payout report allows a negative total and stays non-empty without bank items`() {
        val result = close(
            session(balance = "100000.00"),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 100_000,
                houseChargeCents = 100_000,
                landChargeCents = 100_000,
            ),
        )

        val report = result.event.payoutReport

        assertEquals(3, report.items.size)
        assertEquals(BigDecimal("-3000.00"), report.total)
        assertTrue(report.total.signum() < 0)
    }

    // Критерий приёмки T1 №3, delta-сценарий «Строка, округляющаяся до нуля, скрыта»:
    // 100.00, 0.49, 50.00 → строки -100.00 и -50.00, итог -150.00.

    @Test
    fun `payout report drops a charge that rounds to zero grobels`() {
        val result = close(
            session(),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 10_000,
                houseChargeCents = 49,
                landChargeCents = 5_000,
            ),
        )

        val report = result.event.payoutReport

        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.LAND_BILL),
            report.items.map { item -> item.kind },
        )
        assertEquals(
            listOf(BigDecimal("-100.00"), BigDecimal("-50.00")),
            report.items.map { item -> item.amount },
        )
        assertEquals(BigDecimal("-150.00"), report.total)
        // Начисления месяца не фильтруются: скрывается только строка отчёта.
        assertEquals(
            listOf(BigDecimal("100.00"), BigDecimal("0.49"), BigDecimal("50.00")),
            result.event.taxes.map { charge -> charge.amount },
        )
    }

    // Критерии приёмки T1 №3 и №5: -0.49 скрыт, -0.50 показан; итог — сумма
    // округлённых отображаемых строк: 0.50 + 0.50 → -2.00.

    @Test
    fun `payout report keeps half grobel rows and totals their rounded values`() {
        val result = close(
            session(),
            monthRandom(
                closedMonth = 5,
                incomeChargeCents = 50,
                houseChargeCents = 50,
                landChargeCents = 49,
            ),
        )

        val report = result.event.payoutReport

        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL),
            report.items.map { item -> item.kind },
        )
        assertEquals(
            listOf(BigDecimal("-0.50"), BigDecimal("-0.50")),
            report.items.map { item -> item.amount },
        )
        assertEquals(BigDecimal("-2.00"), report.total)
    }

    // Критерий приёмки T1 №4: все суб-гроблевые начисления дают пустой отчёт с итогом
    // 0.00; начисления и прочие поля payload сохраняются, лишних розыгрышей нет.

    @Test
    fun `payout report is empty when every charge is sub-grobel`() {
        val random = monthRandom(
            closedMonth = 5,
            incomeChargeCents = 49,
            houseChargeCents = 30,
            landChargeCents = 49,
        )

        val result = close(session(), random)

        val report = result.event.payoutReport

        assertEquals(emptyList(), report.items)
        assertEquals(BigDecimal("0.00"), report.total)
        assertEquals(
            listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND),
            result.event.taxes.map { charge -> charge.kind },
        )
        assertEquals(
            listOf(BigDecimal("0.49"), BigDecimal("0.30"), BigDecimal("0.49")),
            result.event.taxes.map { charge -> charge.amount },
        )
        assertEquals(BigDecimal("998.72"), result.session.player.balance)
        assertNull(result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
        assertEquals(emptyList(), result.event.priceUpdates)
        assertEquals(0, random.remaining)
    }
}
