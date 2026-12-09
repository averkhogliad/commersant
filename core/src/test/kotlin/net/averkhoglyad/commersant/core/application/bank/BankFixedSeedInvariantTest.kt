package net.averkhoglyad.commersant.core.application.bank

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.averkhoglyad.commersant.core.application.month.MonthClose
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PriceAsset
import net.averkhoglyad.commersant.core.domain.event.PriceUpdate
import net.averkhoglyad.commersant.core.domain.event.TaxCharge
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Фиксированный сид обеих партий инвариантного теста. */
private const val FIXED_SEED: Long = 42

/** Дельта одного игрового дня при дефолтной длительности (`GameTimeConfig`). */
private const val DAY_MILLIS: Long = 3_000

/** Сумма вклада, применяемого перед каждым закрытием месяца. */
private val DEPOSIT_AMOUNT: BigDecimal = BigDecimal("1000.00")

/**
 * Сумма заёма, применяемого перед каждым закрытием месяца.
 *
 * Сумма мала осознанно: ставка слота кредита — мировая кредитная ставка ядра на момент
 * операции (`BankOperations`), а заметность фикстуры (`8000`) уводит её в тысячи процентов,
 * поэтому слот заёма за срок в два закрытия растёт на порядки. При сумме `500.00` погашение
 * третьего закрытия (≈`225000`) уводит баланс в минус, и следующий `OpenDeposit(1000.00)`
 * получает `INSUFFICIENT_FUNDS`; при `20.00` все скриптованные операции остаются `Accepted`
 * на всём окне пяти закрытий, а события срока (выплата вклада и погашение кредита) реально
 * наступают и проверяются ниже.
 */
private val LOAN_AMOUNT: BigDecimal = BigDecimal("20.00")

/** Нулевая денежная сумма scale 2 для сверок без событий срока. */
private val ZERO_MONEY: BigDecimal = MoneyMath.of(0)

// Границы и пороги месячного расчёта (MonthClose держит их приватными; здесь они
// повторяют текущий инвариант, закреплённый `MonthDrawOrderTest`).
private const val HOUSE_TAX_SHARE_UNTIL: Int = 15
private const val LAND_TAX_SHARE_UNTIL: Int = 7
private const val DEBT_RATE_CLAMP_UNTIL: Int = 9
private const val DEBT_RATE_CLAMP_THRESHOLD: Int = 40
private const val PRICE_RECALC_THRESHOLD: Double = 0.75
private const val LAND_PRICE_GAIN_UNTIL: Int = 200
private const val LAND_PRICE_LOSS_MONTH_FACTOR: Int = 20
private const val LAND_PRICE_RESET_UNTIL: Int = 200
private const val LAND_PRICE_RESET_MIN: Int = 200
private const val OIL_PRICE_GAIN_MONTH_FACTOR: Int = 2
private const val OIL_PRICE_LOSS_UNTIL: Int = 20
private const val OIL_PRICE_RESET_UNTIL: Int = 20
private const val OIL_PRICE_RESET_MIN: Int = 20
private val LAND_PRICE_MIN: BigDecimal = BigDecimal.valueOf(22L)
private val LAND_PRICE_MAX: BigDecimal = BigDecimal.valueOf(500L)
private val OIL_PRICE_MIN: BigDecimal = BigDecimal.valueOf(140L)
private val OIL_PRICE_MAX: BigDecimal = BigDecimal.valueOf(180L)

/** Подставной тикер: время в тесте подаётся прямыми вызовами [GameEngine.advance]. */
private class FixedSeedTickerStub : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

/** Одно фактическое обращение к источнику случайности с границами запроса и значением. */
private sealed interface DrawnCall {

    /** `nextInt(fromInclusive, untilExclusive)`, вернувший `value`. */
    data class Numbers(val fromInclusive: Int, val untilExclusive: Int, val value: Int) : DrawnCall

    /** `nextDouble()`, вернувший `value`. */
    data class Real(val value: Double) : DrawnCall
}

/**
 * Обёртка над реальным источником случайности, журналирующая каждое обращение.
 *
 * Значения не подменяются: партия идёт по настоящему потоку `SeededRandomSource`,
 * а журнал позволяет доказать, что он не смещён и не израсходован лишним вызовом.
 */
private class RecordingRandomSource(private val delegate: RandomSource) : RandomSource {

    val calls: MutableList<DrawnCall> = mutableListOf()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        val value = delegate.nextInt(fromInclusive, untilExclusive)
        calls += DrawnCall.Numbers(fromInclusive = fromInclusive, untilExclusive = untilExclusive, value = value)
        return value
    }

    override fun nextDouble(): Double {
        val value = delegate.nextDouble()
        calls += DrawnCall.Real(value)
        return value
    }
}

/**
 * Позиционное чтение журнала закрытия месяца.
 *
 * Каждое ожидание проверяет тип, границы и позицию обращения; неопрошенный хвост
 * журнала означает лишний розыгрыш, нехватка — пропущенный. Так проверяются порядок
 * фаз и точное число обращений закрытия месяца.
 */
private class DrawCursor(private val calls: List<DrawnCall>, private val closedMonth: YearMonth) {

    private var cursor = 0

    fun numbers(fromInclusive: Int, untilExclusive: Int): Int {
        val call = calls.getOrNull(cursor)
            ?: error(
                "$closedMonth: expected nextInt($fromInclusive, $untilExclusive) at draw #${cursor + 1}, " +
                    "the month consumed ${calls.size} draws",
            )
        val actual = when (call) {
            is DrawnCall.Numbers -> call
            is DrawnCall.Real -> error(
                "$closedMonth: draw #${cursor + 1}: expected nextInt($fromInclusive, $untilExclusive), " +
                    "actual nextDouble() = ${call.value}",
            )
        }
        if (actual.fromInclusive != fromInclusive || actual.untilExclusive != untilExclusive) {
            error(
                "$closedMonth: draw #${cursor + 1}: expected nextInt($fromInclusive, $untilExclusive), " +
                    "actual nextInt(${actual.fromInclusive}, ${actual.untilExclusive}) = ${actual.value}",
            )
        }
        cursor++
        return actual.value
    }

    fun real(): Double {
        val call = calls.getOrNull(cursor)
            ?: error("$closedMonth: expected nextDouble() at draw #${cursor + 1}, the month consumed ${calls.size} draws")
        val actual = when (call) {
            is DrawnCall.Real -> call
            is DrawnCall.Numbers -> error(
                "$closedMonth: draw #${cursor + 1}: expected nextDouble(), " +
                    "actual nextInt(${call.fromInclusive}, ${call.untilExclusive}) = ${call.value}",
            )
        }
        cursor++
        return actual.value
    }

    fun assertExhausted() {
        check(cursor == calls.size) {
            "$closedMonth: the month consumed ${calls.size} draws, the invariant script has only $cursor"
        }
    }
}

/** Итог одной партии: события месяцев, снимки до/после закрытий и журнал розыгрышей. */
private class GameRun(
    val events: List<MonthClosed>,
    val snapshotsBeforeClose: List<GameSession>,
    val snapshotsAfterClose: List<GameSession>,
    val drawsPerClose: List<List<DrawnCall>>,
)

/** RNG-производная часть снимка: всё, что месячный расчёт получает из розыгрышей. */
private data class RngDerivedSnapshot(
    val date: LocalDate,
    val landPrice: BigDecimal,
    val oilPrice: BigDecimal,
    val heatingOilCost: BigDecimal,
    val houseTaxMultiplier: Double,
    val landTaxMultiplier: Double,
    val creditInterest: Int,
    val debtInterest: Int,
    val landHistory: List<BigDecimal>,
    val oilHistory: List<BigDecimal>,
)

private fun GameSession.rngDerived(): RngDerivedSnapshot = RngDerivedSnapshot(
    date = date,
    landPrice = world.landPrice,
    oilPrice = world.globalOilPrice,
    heatingOilCost = world.heatingOilCost,
    houseTaxMultiplier = world.houseTaxMultiplier,
    landTaxMultiplier = world.landTaxMultiplier,
    creditInterest = world.creditInterest,
    debtInterest = world.debtInterest,
    landHistory = monthly.landHistory,
    oilHistory = monthly.oilHistory,
)

/** RNG-производная часть payload закрытия: начисления, цены и закрытый месяц. */
private data class RngDerivedPayload(
    val closedMonth: YearMonth,
    val taxes: List<TaxCharge>,
    val priceUpdates: List<PriceUpdate>,
)

private fun MonthClosed.rngDerived(): RngDerivedPayload = RngDerivedPayload(
    closedMonth = closedMonth,
    taxes = taxes,
    priceUpdates = priceUpdates,
)

/**
 * Прогон партии от [startDate] на [months] закрытий месяца на фиксированном сиде.
 *
 * При [withBankOperations] перед каждым закрытием применяются вклад и заём через
 * `GameEngine.bank`; партия идёт по настоящему `SeededRandomSource(FIXED_SEED)`,
 * поэтому сравнение с партией без операций доказывает, что интенты не расходуют
 * розыгрыши и не сдвигают поток.
 *
 * Финансирование последовательности: суммы операций выбраны так, чтобы каждая
 * операция была `Accepted` на всём окне, — баланс фикстуры (`100000.00`) покрывает
 * вклады, а малый заём не даёт погашению с процентами превысить баланс (см.
 * [LOAN_AMOUNT]). Сроки при этом наступают: вклад закрывается на третьем закрытии
 * после операции, кредит — на втором, поэтому события срока попадают в окно
 * прогона и проверяются вызывающим тестом.
 */
private fun TestScope.playFixedSeedGame(
    startDate: LocalDate,
    months: Int,
    withBankOperations: Boolean,
): GameRun {
    val random = RecordingRandomSource(SeededRandomSource(seed = FIXED_SEED))
    val engine = GameEngine(
        scope = backgroundScope,
        session = TestGameSessions.assembled(date = startDate),
        random = random,
        ticker = FixedSeedTickerStub(),
    )
    val events = mutableListOf<MonthClosed>()
    val snapshotsAfterClose = mutableListOf<GameSession>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        engine.events.collect { event ->
            if (event is MonthClosed) {
                events += event
                snapshotsAfterClose += engine.state.value
            }
        }
    }
    runCurrent()

    val snapshotsBeforeClose = mutableListOf<GameSession>()
    val drawsPerClose = mutableListOf<List<DrawnCall>>()
    repeat(months) {
        if (withBankOperations) {
            assertEquals(BankOperationResult.Accepted, engine.bank(BankOperation.OpenDeposit(DEPOSIT_AMOUNT)))
            assertEquals(BankOperationResult.Accepted, engine.bank(BankOperation.TakeLoan(LOAN_AMOUNT)))
        }

        snapshotsBeforeClose += engine.state.value
        val drawsBefore = random.calls.size
        engine.advance(DAY_MILLIS)
        runCurrent()
        drawsPerClose += random.calls.subList(drawsBefore, random.calls.size).toList()

        // Дойти до последнего дня наступившего месяца: обычные дни розыгрышей не расходуют.
        var date = engine.state.value.date
        while (date.plusDays(1).dayOfMonth != 1) {
            engine.advance(DAY_MILLIS)
            date = engine.state.value.date
        }
    }

    assertEquals(months, events.size, "each closed month must publish exactly one MonthClosed")
    return GameRun(
        events = events.toList(),
        snapshotsBeforeClose = snapshotsBeforeClose.toList(),
        snapshotsAfterClose = snapshotsAfterClose.toList(),
        drawsPerClose = drawsPerClose.toList(),
    )
}

/**
 * Проверяет, что закрытие месяца потребило ровно текущий сценарий розыгрышей
 * (`MonthDrawOrderTest`, «Порядок розыгрышей месяца»): три начисления → отопление →
 * условные доли налогов → четыре `nextDouble` блока 5 (пара долговой, пара кредитной) →
 * clamp 6a → порог блока 6c → условные розыгрыши `UpdatePrices`. Clamp 6a при заметности фикстуры (8000)
 * потребляется всегда: ставка блока 5 заведомо больше порога 40. Ролл 6b не
 * потребляется, число обращений выводится из фактических ветвей, а не из
 * устаревшей фиксированной цифры.
 */
private fun assertMonthCloseDrawInvariant(
    event: MonthClosed,
    before: GameSession,
    after: GameSession,
    calls: List<DrawnCall>,
) {
    val closedMonth = event.closedMonth
    val nextMonth = closedMonth.plusMonths(1).monthValue
    val draw = DrawCursor(calls, closedMonth)

    val income = draw.numbers(MonthClose.CHARGE_MIN_CENTS, MonthClose.CHARGE_UNTIL_CENTS)
    val house = draw.numbers(MonthClose.CHARGE_MIN_CENTS, MonthClose.CHARGE_UNTIL_CENTS)
    val land = draw.numbers(MonthClose.CHARGE_MIN_CENTS, MonthClose.CHARGE_UNTIL_CENTS)
    draw.real() // сезонная стоимость отопления
    if (closedMonth.monthValue % 3 == 0) {
        draw.numbers(fromInclusive = 0, untilExclusive = HOUSE_TAX_SHARE_UNTIL)
    }
    if (closedMonth.monthValue % 4 == 0) {
        draw.numbers(fromInclusive = 0, untilExclusive = LAND_TAX_SHARE_UNTIL)
    }
    draw.real() // R1 долговой пары блока 5
    draw.real() // R2 долговой пары блока 5
    draw.real() // R1 кредитной пары блока 5
    draw.real() // R2 кредитной пары блока 5
    // Заметность фикстуры (8000) даёт ставку блока 5 заведомо больше порога 40,
    // поэтому clamp 6a потребляется в каждом закрытии.
    draw.numbers(fromInclusive = 0, untilExclusive = DEBT_RATE_CLAMP_UNTIL)
    val threshold = draw.real() // порог блока 6c

    assertEquals(
        listOf(
            TaxCharge(kind = TaxKind.INCOME, amount = MoneyMath.ofCents(income)),
            TaxCharge(kind = TaxKind.HOUSE, amount = MoneyMath.ofCents(house)),
            TaxCharge(kind = TaxKind.LAND, amount = MoneyMath.ofCents(land)),
        ),
        event.taxes,
        "$closedMonth: charges are the first three draws of the close",
    )
    assertTrue(
        after.world.creditInterest > DEBT_RATE_CLAMP_THRESHOLD,
        "$closedMonth: fixture notability must keep the clamp branch deterministic",
    )

    if (threshold < PRICE_RECALC_THRESHOLD) {
        // UpdatePrices raw-розыгрыши: земля — вычитаемое, затем добавка;
        // нефть — добавка, затем вычитаемое.
        val landLoss = draw.numbers(
            fromInclusive = 0,
            untilExclusive = nextMonth * LAND_PRICE_LOSS_MONTH_FACTOR,
        )
        val landGain = draw.numbers(fromInclusive = 0, untilExclusive = LAND_PRICE_GAIN_UNTIL)
        val recalculatedLand = MoneyMath.normalize(
            before.world.landPrice.add(BigDecimal.valueOf((landGain - landLoss).toLong())),
        )
        val expectedLand = if (recalculatedLand < LAND_PRICE_MIN || recalculatedLand > LAND_PRICE_MAX) {
            MoneyMath.of(draw.numbers(fromInclusive = 0, untilExclusive = LAND_PRICE_RESET_UNTIL) + LAND_PRICE_RESET_MIN)
        } else {
            recalculatedLand
        }

        val oilGain = draw.numbers(fromInclusive = 0, untilExclusive = nextMonth * OIL_PRICE_GAIN_MONTH_FACTOR)
        val oilLoss = draw.numbers(fromInclusive = 0, untilExclusive = OIL_PRICE_LOSS_UNTIL)
        val recalculatedOil = MoneyMath.normalize(
            before.world.globalOilPrice.add(BigDecimal.valueOf((oilGain - oilLoss).toLong())),
        )
        val expectedOil = if (recalculatedOil < OIL_PRICE_MIN || recalculatedOil > OIL_PRICE_MAX) {
            MoneyMath.of(draw.numbers(fromInclusive = 0, untilExclusive = OIL_PRICE_RESET_UNTIL) + OIL_PRICE_RESET_MIN)
        } else {
            recalculatedOil
        }

        assertEquals(expectedLand, after.world.landPrice, "$closedMonth: land price follows the UpdatePrices draws")
        assertEquals(expectedOil, after.world.globalOilPrice, "$closedMonth: oil price follows the UpdatePrices draws")
        assertEquals(
            listOf(
                PriceUpdate(asset = PriceAsset.LAND, previous = before.world.landPrice, current = after.world.landPrice),
                PriceUpdate(asset = PriceAsset.OIL, previous = before.world.globalOilPrice, current = after.world.globalOilPrice),
            ),
            event.priceUpdates,
            "$closedMonth: price payload mirrors the drawn prices",
        )
    } else {
        assertEquals(emptyList(), event.priceUpdates, "$closedMonth: above the threshold prices are not recalculated")
        assertEquals(before.world.landPrice, after.world.landPrice, "$closedMonth: land price untouched")
        assertEquals(before.world.globalOilPrice, after.world.globalOilPrice, "$closedMonth: oil price untouched")
    }

    draw.assertExhausted()

    // Блок 7: история наступившего месяца пишется текущими ценами при любой ветви 6c.
    assertEquals(
        after.world.landPrice,
        after.monthly.landHistory[nextMonth - 1],
        "$closedMonth: land history of the arrived month",
    )
    assertEquals(
        after.world.globalOilPrice,
        after.monthly.oilHistory[nextMonth - 1],
        "$closedMonth: oil history of the arrived month",
    )
}

private fun GameRun.assertDrawInvariant() {
    assertEquals(events.size, drawsPerClose.size, "one draw journal entry per closed month")
    events.indices.forEach { index ->
        assertMonthCloseDrawInvariant(
            event = events[index],
            before = snapshotsBeforeClose[index],
            after = snapshotsAfterClose[index],
            calls = drawsPerClose[index],
        )
    }
}

/**
 * Номера закрытий, на которых наступает срок слота, открытого перед закрытием своего
 * месяца: срок [termMonths] тикает на каждом закрытии, поэтому слот месяца `m` закрывается
 * на закрытии `m + termMonths − 1`. Закрытия за пределами окна не учитываются.
 */
private fun termEventCloses(months: Int, termMonths: Double): Set<Int> =
    (1..months)
        .map { month -> month + termMonths.toInt() - 1 }
        .filter { closeNumber -> closeNumber <= months }
        .toSet()

/**
 * Индекс месячного слота, срок которого наступает на закрытии [closeNumber]; `null` —
 * на этом закрытии срок этого вида не наступает. Месяц слота — месяц операции, то есть
 * месяц последнего дня перед закрытием, отстоящий от текущего на `termMonths − 1` закрытий.
 */
private fun termClosingSlot(
    run: GameRun,
    closeNumber: Int,
    termMonths: Double,
    eventCloses: Set<Int>,
): Int? {
    if (closeNumber !in eventCloses) {
        return null
    }
    val openedBeforeClose = closeNumber - (termMonths.toInt() - 1)
    return run.snapshotsBeforeClose[openedBeforeClose - 1].date.monthValue - 1
}

/**
 * Сумма слотов вида, закрытых сроком на этом закрытии: итог после начисления процентов
 * (`MoneyDelta.current`) минус итог снапшота после закрытия (слот обнулён). Ноль — событий
 * срока не было.
 */
private fun closedTermAmount(accruedTotal: BigDecimal, totalAfterClose: BigDecimal): BigDecimal =
    MoneyMath.normalize(accruedTotal.subtract(totalAfterClose))

/**
 * Событие срока одного вида на закрытии: при наступившем сроке слот обнулён, срок сброшен,
 * а сумма закрытия списана/начислена; при ненаступившем — движений нет и поле payload
 * остаётся без значения.
 *
 * Значение поля `depositPayout`/`loanRepayment` заполняет отдельная задача цикла
 * (`add-bank-payouts`, tasks 3.1 — заполнение декларированных payload-полей); до её
 * внедрения поле объявлено, но без значения. Фикстура не фиксирует момент заполнения:
 * при наличии значения оно обязано быть ровно суммой закрытых слотов.
 */
private fun assertTermEvent(
    event: MonthClosed,
    kind: String,
    closed: BigDecimal,
    payload: BigDecimal?,
    slotAfter: BigDecimal?,
    termAfter: Double?,
) {
    val month = event.closedMonth
    if (slotAfter == null || termAfter == null) {
        assertEquals(ZERO_MONEY, closed, "$month: no $kind slot reaches its term on this close")
        assertNull(payload, "$month: without a $kind term event the declared payload field stays unset")
        return
    }
    assertTrue(closed.signum() > 0, "$month: the $kind slot must close by maturity")
    assertEquals(ZERO_MONEY, slotAfter, "$month: the closed $kind slot is reset to zero")
    assertEquals(0.0, termAfter, "$month: the closed $kind term is reset")
    if (payload != null) {
        assertEquals(closed, payload, "$month: the $kind payload carries the closed slot sum")
    }
}

/**
 * Инвариант единого потока случайности на фиксированном сиде
 * (`openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`,
 * «Последовательность розыгрышей не смещается»; delta `game/month`, «Декларация
 * payload-полей выплаты и погашения»; design §«Стратегия проверки»).
 *
 * Обе партии идут по настоящему `SeededRandomSource(42)`: банковские интенты
 * детерминированы и не расходуют розыгрыши, поэтому месяц закрывается по тому же
 * журналу обращений с теми же значениями. Сравниваются RNG-производные части:
 * начисления и цены payload, цены/ставки/отопление/истории снимка. Баланс и суммы
 * вкладов/кредитов намеренно различаются — операции меняют банковское состояние,
 * и это их назначение; инвариант к ним не относится. В партии с операциями в окне
 * прогона наступают сроки вкладов и кредитов: события срока проверяются по
 * банковскому состоянию снапшотов (обнуление слота и срока, движение баланса),
 * в партии без операций слотов нет и payload-поля срока остаются без значений.
 */
class BankFixedSeedInvariantTest {

    @Test
    fun `bank operations between ticks keep month closes on the fixed seed stream`() = runTest {
        val startDate = LocalDate.of(1999, 2, 28)
        val months = 5

        val reference = playFixedSeedGame(startDate = startDate, months = months, withBankOperations = false)
        val withBank = playFixedSeedGame(startDate = startDate, months = months, withBankOperations = true)

        assertEquals(
            reference.events.map { event -> event.rngDerived() },
            withBank.events.map { event -> event.rngDerived() },
            "MonthClosed RNG-derived payloads must be identical",
        )
        assertEquals(
            reference.snapshotsAfterClose.map { snapshot -> snapshot.rngDerived() },
            withBank.snapshotsAfterClose.map { snapshot -> snapshot.rngDerived() },
            "RNG-derived snapshot parts after each close must be identical",
        )
        assertEquals(
            reference.drawsPerClose,
            withBank.drawsPerClose,
            "bank intents must not consume or shift draws of the month close",
        )

        assertEquals(months, reference.drawsPerClose.size)
        withBank.drawsPerClose.forEachIndexed { index, calls ->
            assertEquals(
                reference.drawsPerClose[index].size,
                calls.size,
                "close #${index + 1}: the same number of draws as the reference game",
            )
        }

        // Декларированные поля срока в партии без операций не заполняются: слотов нет.
        for (event in reference.events) {
            assertNull(event.bankUpdate.depositPayout, "${event.closedMonth}: the reference run has no deposit slots")
            assertNull(event.bankUpdate.loanRepayment, "${event.closedMonth}: the reference run has no loan slots")
        }

        // События срока партии с операциями: слот месяца `m` закрывается на закрытии
        // `m + term − 1` (BankOperations: вклад — срок 3, кредит — срок 2), поэтому выплата
        // приходится на третье, четвёртое и пятое закрытия, погашение — на второе..пятое.
        val depositEventCloses = termEventCloses(months, BankOperations.DEPOSIT_TERM_MONTHS)
        val loanEventCloses = termEventCloses(months, BankOperations.LOAN_TERM_MONTHS)
        withBank.events.forEachIndexed { index, event ->
            val closeNumber = index + 1
            val before = withBank.snapshotsBeforeClose[index]
            val after = withBank.snapshotsAfterClose[index]
            val depositClosed = closedTermAmount(event.bankUpdate.deposits.current, after.bank.depositsTotal)
            val loanClosed = closedTermAmount(event.bankUpdate.loans.current, after.bank.loansTotal)
            val depositSlot = termClosingSlot(withBank, closeNumber, BankOperations.DEPOSIT_TERM_MONTHS, depositEventCloses)
            val loanSlot = termClosingSlot(withBank, closeNumber, BankOperations.LOAN_TERM_MONTHS, loanEventCloses)

            assertTermEvent(
                event = event,
                kind = "deposit",
                closed = depositClosed,
                payload = event.bankUpdate.depositPayout,
                slotAfter = depositSlot?.let { slot -> after.bank.deposits[slot] },
                termAfter = depositSlot?.let { slot -> after.bank.depositMaturity[slot] },
            )
            assertTermEvent(
                event = event,
                kind = "loan",
                closed = loanClosed,
                payload = event.bankUpdate.loanRepayment,
                slotAfter = loanSlot?.let { slot -> after.bank.loans[slot] },
                termAfter = loanSlot?.let { slot -> after.bank.loanDue[slot] },
            )

            // Движение баланса закрытия: начисления списаны, выплата начислена, погашение списано.
            val taxes = event.taxes.fold(ZERO_MONEY) { total, charge -> total.add(charge.amount) }
            assertEquals(
                MoneyMath.normalize(
                    before.player.balance
                        .subtract(taxes)
                        .add(depositClosed)
                        .subtract(loanClosed),
                ),
                after.player.balance,
                "${event.closedMonth}: the close moves the balance by taxes, payout and repayment only",
            )
        }

        // Обе партии закрывают месяцы ровно по текущему сценарию розыгрышей.
        reference.assertDrawInvariant()
        withBank.assertDrawInvariant()

        // Операции действительно применены: банковские суммы партии с операциями больше.
        assertTrue(
            withBank.snapshotsAfterClose.last().bank.depositsTotal >
                reference.snapshotsAfterClose.last().bank.depositsTotal,
            "applied deposits must be visible in the bank snapshot",
        )
        assertTrue(
            withBank.snapshotsAfterClose.last().bank.loansTotal >
                reference.snapshotsAfterClose.last().bank.loansTotal,
            "applied loans must be visible in the bank snapshot",
        )
    }

    @Test
    fun `every month of the fixed seed game consumes the current draw script`() = runTest {
        val startDate = LocalDate.of(1999, 1, 31)
        val run = playFixedSeedGame(startDate = startDate, months = 12, withBankOperations = false)

        assertEquals(12, run.events.size)
        assertEquals(
            (1..12).map { month -> YearMonth.of(1999, month) },
            run.events.map { event -> event.closedMonth },
            "one close per month, January through December",
        )

        // Позиционная проверка каждого закрытия исчерпывает журнал полностью:
        // число обращений выводится из фактических ветвей сценария, а не из
        // устаревшей фиксированной цифры.
        run.assertDrawInvariant()

        // Годовой прогон покрывает обе ветви блока 6c: пересчёт цен и его отсутствие.
        assertTrue(
            run.events.any { event -> event.priceUpdates.isNotEmpty() },
            "at least one close must recalculate prices",
        )
        assertTrue(
            run.events.any { event -> event.priceUpdates.isEmpty() },
            "at least one close must keep prices untouched",
        )
    }
}
