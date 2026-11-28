package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.PriceAsset
import net.averkhoglyad.commersant.core.domain.event.PriceUpdate
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Ожидаемый розыгрыш скрипта месяца: границы запроса и выданное значение.
 *
 * Скрипт месяца задаётся списком ожиданий по порядку; источник проверяет каждое
 * обращение позиционно, поэтому тест доказывает и порядок фаз, и границы формул,
 * и точное число обращений одновременно.
 */
private sealed interface Draw {

    /** Ожидаемый `nextInt(fromInclusive, untilExclusive)`, возвращающий [value]. */
    data class Numbers(val fromInclusive: Int, val untilExclusive: Int, val value: Int) : Draw

    /** Ожидаемый `nextDouble()`, возвращающий [value]. */
    data class Real(val value: Double) : Draw
}

/** Ожидание целого розыгрыша: границы запроса и значение. */
private fun numbers(fromInclusive: Int, untilExclusive: Int, value: Int): Draw =
    Draw.Numbers(fromInclusive = fromInclusive, untilExclusive = untilExclusive, value = value)

/** Ожидание дробного розыгрыша: значение. */
private fun real(value: Double): Draw = Draw.Real(value)

/**
 * Источник случайности, проверяющий обращения к нему позиционно.
 *
 * В отличие от очередей «значений», скрипт задаёт последовательность ожидаемых
 * обращений: `n`-й вызов обязан совпасть с `n`-м элементом скрипта по типу, границам
 * и значению. Поэтому лишний розыгрыш (например, ролл 6b) не «съедает» чужое
 * значение молча, а падает на несовпадении; неопрошенный хвост скрипта виден через
 * [remaining]. Так проверяются инварианты «ровно N розыгрышей» и «порядок фаз».
 */
private class OrderScriptedRandomSource(script: List<Draw>) : RandomSource {

    private val script = script.toList()

    private var cursor = 0

    /** Журнал фактических обращений в порядке вызова: `int(from,until)` и `double`. */
    val calls = mutableListOf<String>()

    /** Число неопрошенных скриптованных розыгрышей: нехватка обращений месяца. */
    val remaining: Int get() = script.size - cursor

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        val call = "nextInt($fromInclusive, $untilExclusive)"
        calls += "int($fromInclusive,$untilExclusive)"
        val expected = nextExpected(call)
        if (expected !is Draw.Numbers ||
            expected.fromInclusive != fromInclusive ||
            expected.untilExclusive != untilExclusive
        ) {
            mismatch(expected, call)
        }
        check(expected.value in fromInclusive until untilExclusive) {
            "draw #${cursor + 1}: value ${expected.value} is outside [$fromInclusive, $untilExclusive)"
        }
        cursor++
        return expected.value
    }

    override fun nextDouble(): Double {
        val call = "nextDouble()"
        calls += "double"
        val expected = nextExpected(call)
        if (expected !is Draw.Real) mismatch(expected, call)
        check(expected.value >= 0.0 && expected.value < 1.0) {
            "draw #${cursor + 1}: value ${expected.value} is outside [0.0, 1.0)"
        }
        cursor++
        return expected.value
    }

    private fun nextExpected(call: String): Draw = script.getOrNull(cursor)
        ?: error(
            "unexpected $call at draw #${cursor + 1}: " +
                "the month drew more than the scripted ${script.size} draws",
        )

    private fun mismatch(expected: Draw, call: String): Nothing = throw IllegalStateException(
        "draw #${cursor + 1}: expected ${describe(expected)}, actual $call",
    )

    private fun describe(draw: Draw): String = when (draw) {
        is Draw.Numbers -> "nextInt(${draw.fromInclusive},${draw.untilExclusive}) = ${draw.value}"
        is Draw.Real -> "nextDouble() = ${draw.value}"
    }
}

private val MAY_31 = LocalDate.of(1999, 5, 31)
private val JUNE_1 = LocalDate.of(1999, 6, 1)
private val DECEMBER_31 = LocalDate.of(1999, 12, 31)
private val JANUARY_1 = LocalDate.of(2000, 1, 1)

/** Сессия закрытия мая: мировая цена нефти `30.00`, цена земли `250.00`. */
private fun maySession(notability: Double = 340.0): GameSession {
    val base = TestGameSessions.assembled()
    return base.copy(
        world = base.world.copy(
            landPrice = BigDecimal("250.00"),
            globalOilPrice = BigDecimal("30.00"),
        ),
        player = base.player.copy(notability = notability),
    )
}

/** Сессия закрытия декабря: цена земли `23.00`, мировая цена нефти `141.00`. */
private fun decemberSession(notability: Double = 9_000.0): GameSession {
    val base = TestGameSessions.assembled()
    return base.copy(
        world = base.world.copy(
            landPrice = BigDecimal("23.00"),
            globalOilPrice = BigDecimal("141.00"),
        ),
        player = base.player.copy(notability = notability),
    )
}

private fun close(
    session: GameSession,
    random: RandomSource,
    previousDate: LocalDate,
    nextDate: LocalDate,
): MonthCloseResult = MonthClose.close(
    session = session,
    previousDate = previousDate,
    nextDate = nextDate,
    random = random,
)

/** Слот банка теста: индекс месяца `0..11`, сумма, срок и ставка начисления. */
private data class TermSlot(
    val index: Int,
    val sum: String,
    val term: Double,
    val rate: Double = 0.0,
)

/** Сессия закрытия мая с заданными слотами вкладов и кредитов. */
private fun maySessionWithTerms(
    depositSlots: List<TermSlot> = emptyList(),
    loanSlots: List<TermSlot> = emptyList(),
): GameSession {
    val base = maySession()
    val deposits = base.bank.deposits.toMutableList()
    val depositMaturity = base.bank.depositMaturity.toMutableList()
    val depositRates = base.bank.depositRates.toMutableList()
    depositSlots.forEach { slot ->
        deposits[slot.index] = BigDecimal(slot.sum)
        depositMaturity[slot.index] = slot.term
        depositRates[slot.index] = slot.rate
    }
    val loans = base.bank.loans.toMutableList()
    val loanDue = base.bank.loanDue.toMutableList()
    val loanRates = base.bank.loanRates.toMutableList()
    loanSlots.forEach { slot ->
        loans[slot.index] = BigDecimal(slot.sum)
        loanDue[slot.index] = slot.term
        loanRates[slot.index] = slot.rate
    }
    return base.copy(
        bank = base.bank.copy(
            depositsTotal = totalOf(deposits),
            loansTotal = totalOf(loans),
            deposits = deposits,
            loans = loans,
            depositMaturity = depositMaturity,
            loanDue = loanDue,
            depositRates = depositRates,
            loanRates = loanRates,
        ),
    )
}

/** Денежная сумма списка слотов с единственной нормировкой scale 2. */
private fun totalOf(slots: List<BigDecimal>): BigDecimal =
    MoneyMath.normalize(slots.fold(BigDecimal.ZERO) { total, slot -> total.add(slot) })

/**
 * Скрипт закрытия мая без условных ветвей: три начисления, отопление, `R1`/`R2`
 * блока 5 и порог 6c (`0.75` — пересчёта цен нет). Ровно семь розыгрышей в
 * фиксированном порядке.
 */
private fun maySevenDrawScript(): List<Draw> = listOf(
    numbers(1, 100_001, 1), // начисление налога
    numbers(1, 100_001, 2), // счёт за дом
    numbers(1, 100_001, 3), // счёт за землю
    real(0.5), // отопление: закрылся май, K = 4
    real(0.0), // R1 блока 5
    real(0.0), // R2 блока 5
    real(0.75), // порог 6c: R >= 0.75 — пересчёта нет
)

/** Ожидаемый журнал семи розыгрышей мая без условных ветвей. */
private val MAY_SEVEN_DRAW_ORDER = listOf(
    "int(1,100001)",
    "int(1,100001)",
    "int(1,100001)",
    "double",
    "double",
    "double",
    "double",
)

/**
 * Инвариант порядка и числа розыгрышей месяца (change `add-month-recalc`, spec
 * «Порядок розыгрышей месяца»; design §«Порядок фаз и розыгрышей месяца»).
 *
 * Полный порядок потребления: три начисления → отопление → условные доли налогов →
 * `R1`/`R2` блока 5 → условный clamp 6a → порог блока 6c (всегда) → условные
 * розыгрыши `UpdatePrices`. Ролл 6b (`GenerateCarAndHouseAssets`) не потребляется:
 * это доказывается точным числом обращений скриптованного месяца.
 */
class MonthDrawOrderTest {

    @Test
    fun `may without conditional branches consumes exactly seven draws in the fixed order`() {
        // Май не кратен ни трём, ни четырём — розыгрышей долей нет; ставка блока 5
        // trunc(340 × 0.1) + 3 = 37 не превышает 40 — clamp не потребляется; порог 6c
        // равен 0.75 — пересчёта цен и его розыгрышей нет.
        val random = OrderScriptedRandomSource(
            listOf(
                numbers(1, 100_001, 1), // начисление налога
                numbers(1, 100_001, 2), // счёт за дом
                numbers(1, 100_001, 3), // счёт за землю
                real(0.5), // отопление: закрылся май, K = 4
                real(0.0), // R1 блока 5
                real(0.0), // R2 блока 5
                real(0.75), // порог 6c: R >= 0.75 — пересчёта нет
            ),
        )

        val result = close(maySession(), random, MAY_31, JUNE_1)

        assertEquals(
            listOf(
                "int(1,100001)",
                "int(1,100001)",
                "int(1,100001)",
                "double",
                "double",
                "double",
                "double",
            ),
            random.calls,
        )
        assertEquals(7, random.calls.size)
        assertEquals(0, random.remaining)
        // Ни одна условная ветвь не сработала: clamp не потреблён (37 <= 40), цены
        // нетронуты, payload пуст, блок 7 всё равно записал историю наступившего июня.
        assertEquals(37, result.session.world.creditInterest)
        assertEquals(37, result.session.world.debtInterest)
        assertEquals(BigDecimal("11.25"), result.session.world.heatingOilCost)
        assertEquals(BigDecimal("250.00"), result.session.world.landPrice)
        assertEquals(BigDecimal("30.00"), result.session.world.globalOilPrice)
        assertEquals(emptyList(), result.event.priceUpdates)
        assertEquals(BigDecimal("250.00"), result.session.monthly.landHistory[JUNE_1.monthValue - 1])
        assertEquals(BigDecimal("30.00"), result.session.monthly.oilHistory[JUNE_1.monthValue - 1])
    }

    @Test
    fun `december with all conditional branches consumes the full update prices order`() {
        // Декабрь кратен трём и четырём — обе доли; ставка блока 5
        // trunc(9000 × (0.1 + 0.5/3)) + 3 = 2403 > 40 — clamp потребляется; порог 6c
        // равен 0.0 — UpdatePrices выполняется, и оба условных сброса срабатывают:
        // земля 23 + 2 − 5 = 20 < 22, нефть 141 + 1 − 3 = 139 < 140.
        val random = OrderScriptedRandomSource(
            listOf(
                numbers(1, 100_001, 1), // начисление налога
                numbers(1, 100_001, 2), // счёт за дом
                numbers(1, 100_001, 3), // счёт за землю
                real(0.5), // отопление: закрылся декабрь, K = 2
                numbers(0, 15, 8), // доля дома: месяц кратен трём
                numbers(0, 7, 6), // доля земли: месяц кратен четырём
                real(0.5), // R1 блока 5
                real(0.0), // R2 блока 5
                numbers(0, 10, 0), // clamp 6a: 2403 > 40 → 30
                real(0.0), // порог 6c: R < 0.75 — пересчёт
                numbers(1, 201, 2), // земля: добавка
                numbers(1, 21, 5), // земля: вычитаемое, наступивший январь
                numbers(0, 200, 7), // земля: сброс из-за нижней границы
                numbers(1, 3, 1), // нефть: добавка, наступивший январь
                numbers(1, 21, 3), // нефть: вычитаемое
                numbers(0, 20, 19), // нефть: сброс из-за нижней границы
            ),
        )

        val result = close(decemberSession(), random, DECEMBER_31, JANUARY_1)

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
                "int(0,10)",
                "double",
                "int(1,201)",
                "int(1,21)",
                "int(0,200)",
                "int(1,3)",
                "int(1,21)",
                "int(0,20)",
            ),
            random.calls,
        )
        assertEquals(16, random.calls.size)
        assertEquals(0, random.remaining)
        // Значения формул подтверждают, что каждая ветвь действительно сработала.
        assertEquals(0.15, result.session.world.houseTaxMultiplier, 1e-12)
        assertEquals(0.07, result.session.world.landTaxMultiplier, 1e-12)
        assertEquals(2403, result.session.world.creditInterest)
        assertEquals(30, result.session.world.debtInterest)
        assertEquals(BigDecimal("105.75"), result.session.world.heatingOilCost)
        assertEquals(BigDecimal("207.00"), result.session.world.landPrice)
        assertEquals(BigDecimal("39.00"), result.session.world.globalOilPrice)
        assertEquals(
            listOf(
                PriceUpdate(PriceAsset.LAND, BigDecimal("23.00"), BigDecimal("207.00")),
                PriceUpdate(PriceAsset.OIL, BigDecimal("141.00"), BigDecimal("39.00")),
            ),
            result.event.priceUpdates,
        )
        assertEquals(BigDecimal("207.00"), result.session.monthly.landHistory[JANUARY_1.monthValue - 1])
        assertEquals(BigDecimal("39.00"), result.session.monthly.oilHistory[JANUARY_1.monthValue - 1])
    }

    @Test
    fun `price recalculation threshold follows the debt clamp and no six b draw is consumed`() {
        // Ставка блока 5 равна 1465 > 40 — clamp потребляется; порог 6c равен 0.75 —
        // пересчёта нет. Скрипт исчерпывается на пороге: между clamp-ом и порогом нет
        // ни одного обращения, ролл 6b (`GenerateCarAndHouseAssets`) не потреблён.
        val random = OrderScriptedRandomSource(
            listOf(
                numbers(1, 100_001, 1),
                numbers(1, 100_001, 2),
                numbers(1, 100_001, 3),
                real(0.5), // отопление
                real(0.5), // R1 блока 5
                real(0.0), // R2 блока 5
                numbers(0, 10, 0), // clamp 6a
                real(0.75), // порог 6c
            ),
        )

        val result = close(maySession(notability = 9_000.0), random, MAY_31, JUNE_1)

        assertEquals(8, random.calls.size)
        assertEquals(0, random.remaining)

        val clampIndex = random.calls.indexOf("int(0,10)")
        assertEquals("double", random.calls[clampIndex + 1], "порог 6c следует сразу за clamp-ом 6a")
        // После порога обращений нет: скрипт исчерпан, лишнего розыгрыша для 6b нет.
        assertEquals(random.calls.size - 1, clampIndex + 1)

        assertEquals(1465, result.session.world.creditInterest)
        assertEquals(30, result.session.world.debtInterest)
        assertEquals(emptyList(), result.event.priceUpdates)
    }

    @Test
    fun `may with active terms and maturity events consumes the same seven draws`() {
        // Контрольная партия без сроков: закрытие мая тратит ровно семь розыгрышей
        // в прежнем порядке. Партия со сроками в том же закрытии тикает два срока и
        // закрывает два слота (выплата вклада и погашение кредита) — ни тик, ни
        // закрытия не добавляют обращений к источнику случайности.
        val referenceRandom = OrderScriptedRandomSource(maySevenDrawScript())
        close(maySession(), referenceRandom, MAY_31, JUNE_1)

        val termsRandom = OrderScriptedRandomSource(maySevenDrawScript())
        val sessionWithTerms = maySessionWithTerms(
            depositSlots = listOf(
                TermSlot(index = 0, sum = "400.00", term = 1.0, rate = 10.0),
                TermSlot(index = 3, sum = "100.00", term = 3.0),
            ),
            loanSlots = listOf(
                TermSlot(index = 0, sum = "300.00", term = 1.0, rate = 10.0),
                TermSlot(index = 5, sum = "50.00", term = 4.0),
            ),
        )
        val result = close(sessionWithTerms, termsRandom, MAY_31, JUNE_1)

        // Журнал партии со сроками совпадает с контрольным: те же семь обращений,
        // тот же порядок и те же границы. Лишних розыгрышей нет.
        assertEquals(referenceRandom.calls, termsRandom.calls)
        assertEquals(MAY_SEVEN_DRAW_ORDER, termsRandom.calls)
        assertEquals(7, termsRandom.calls.size)
        assertEquals(0, referenceRandom.remaining)
        assertEquals(0, termsRandom.remaining)

        // Тик: сроки достигших нуля слотов обнулены, остальные уменьшены на единицу;
        // нулевые сроки не тронуты.
        assertEquals(0.0, result.session.bank.depositMaturity[0], 0.0)
        assertEquals(2.0, result.session.bank.depositMaturity[3], 0.0)
        assertEquals(0.0, result.session.bank.loanDue[0], 0.0)
        assertEquals(3.0, result.session.bank.loanDue[5], 0.0)
        assertEquals(0.0, result.session.bank.depositMaturity[1], 0.0)
        assertEquals(0.0, result.session.bank.loanDue[1], 0.0)

        // Закрытия этого же закрытия: выплата и погашение с начислением того же
        // закрытия (ставки слотов 10%), без обращений к случайности.
        assertEquals(BigDecimal("440.00"), result.event.bankUpdate.depositPayout)
        assertEquals(BigDecimal("330.00"), result.event.bankUpdate.loanRepayment)
        assertEquals(BigDecimal("0.00"), result.session.bank.deposits[0])
        assertEquals(BigDecimal("0.00"), result.session.bank.loans[0])
        assertEquals(BigDecimal("100.00"), result.session.bank.deposits[3])
        assertEquals(BigDecimal("50.00"), result.session.bank.loans[5])
        assertEquals(BigDecimal("100.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("50.00"), result.session.bank.loansTotal)
        // 100000.00 − 0.06 начислений + 440.00 выплаты − 330.00 погашения.
        assertEquals(BigDecimal("100109.94"), result.session.player.balance)
    }
}
