package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PriceAsset
import net.averkhoglyad.commersant.core.domain.event.PriceUpdate
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Подставной тикер: дельты в тестах движка подаются прямыми вызовами [GameEngine.advance]. */
private class TickerStub : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

/**
 * Источник случайности с заранее заданной последовательностью розыгрышей.
 *
 * Целые и дробные розыгрыши скрипторируются раздельными очередями. Фиксирует запрошенные
 * диапазоны и падает на непредусмотренном розыгрыше: тесты доказывают, что движок
 * использует переданный источник (не создаёт свой) и не делает лишних обращений.
 */
private class ScriptedRandomSource(vararg values: Int) : RandomSource {

    private val intQueue = ArrayDeque(values.toList())
    private val doubleQueue = ArrayDeque<Double>()

    /** Диапазоны всех запрошенных `nextInt` в порядке вызова. */
    val requestedBounds = mutableListOf<IntRange>()

    /** Добавляет скриптованные значения `nextDouble` (сезонное отопление фазы A). */
    fun withDoubles(vararg values: Double): ScriptedRandomSource = apply {
        doubleQueue.addAll(values.toList())
    }

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        requestedBounds += fromInclusive until untilExclusive
        val value = intQueue.removeFirstOrNull()
            ?: error("unexpected nextInt($fromInclusive, $untilExclusive): no scripted values left")
        check(value in fromInclusive until untilExclusive) {
            "scripted value $value is out of requested range [$fromInclusive, $untilExclusive)"
        }
        return value
    }

    override fun nextDouble(): Double = doubleQueue.removeFirstOrNull()
        ?: error("unexpected nextDouble(): no scripted values left")

    /** Число неиспользованных розыгрышей; ненулевое значение означает лишний вызов. */
    val remaining: Int get() = intQueue.size + doubleQueue.size
}

private val APRIL_30 = LocalDate.of(1999, 4, 30)
private val MAY_1 = LocalDate.of(1999, 5, 1)
private val MAY_2 = LocalDate.of(1999, 5, 2)

/** Индекс месячного слота банка фикстуры: месяц 1 (`m − 1`). */
private const val FIXTURE_BANK_SLOT = 0

private fun engine(
    scope: CoroutineScope,
    session: GameSession,
    random: RandomSource = SeededRandomSource(seed = 42),
    config: GameTimeConfig = GameTimeConfig(),
) = GameEngine(scope = scope, session = session, random = random, config = config, ticker = TickerStub())

/**
 * Сессия с наблюдаемыми денежными величинами для проверки эффектов месячного расчёта.
 *
 * Банк несёт один ненулевой месячный слот (месяц 1, индекс 0): вклад [depositSlot]
 * со ставкой [depositSlotRate] и кредит [loanSlot] со ставкой [loanSlotRate].
 * Значения по умолчанию после начисления блока 4 дают `1000.00 × 10 % → 1100.00`
 * и `500.00 × 20 % → 600.00`; итоговые суммы — пересумма начисленных слотов.
 */
private fun moneySession(
    date: LocalDate = APRIL_30,
    balance: String = "1000.00",
    depositsTotal: String = "1000.00",
    loansTotal: String = "500.00",
    depositSlot: String = "1000.00",
    depositSlotRate: Double = 10.0,
    loanSlot: String = "500.00",
    loanSlotRate: Double = 20.0,
    landPrice: String = "250.00",
    oilPrice: String = "30.00",
    creditInterest: Int = 10,
    debtInterest: Int = 20,
): GameSession {
    val base = TestGameSessions.assembled(date = date)
    return base.copy(
        world = base.world
            .withPriceRevision(landPrice = BigDecimal(landPrice), oilPrice = BigDecimal(oilPrice))
            .copy(
                creditInterest = creditInterest,
                debtInterest = debtInterest,
            ),
        player = base.player.copy(
            balance = BigDecimal(balance),
        ),
        bank = base.bank.copy(
            depositsTotal = BigDecimal(depositsTotal),
            loansTotal = BigDecimal(loansTotal),
            deposits = base.bank.deposits.toMutableList().also { it[FIXTURE_BANK_SLOT] = BigDecimal(depositSlot) },
            loans = base.bank.loans.toMutableList().also { it[FIXTURE_BANK_SLOT] = BigDecimal(loanSlot) },
            depositRates = base.bank.depositRates.toMutableList().also { it[FIXTURE_BANK_SLOT] = depositSlotRate },
            loanRates = base.bank.loanRates.toMutableList().also { it[FIXTURE_BANK_SLOT] = loanSlotRate },
        ),
    )
}

private fun TestScope.collectEvents(engine: GameEngine): MutableList<GameEvent> {
    val events = mutableListOf<GameEvent>()
    backgroundScope.launch { engine.events.collect { event -> events += event } }
    runCurrent()
    return events
}

class GameEngineTest {

    // 2.1 Накопление дельт активного времени без дрейфа

    @Test
    fun `fractional deltas accumulate without drift and change day exactly on accumulated day`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(1_000)
        engine.advance(1_000)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(1_000)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `arbitrary splitting of a full day changes the day exactly once`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(700)
        engine.advance(1_200)
        engine.advance(1_100)

        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    // 2.2 Одна смена дня за дельту, избыток отбрасывается

    @Test
    fun `long idle delta changes only one day and starts new day from zero`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(500) // накопление внутри суток
        engine.advance(10_000) // несколько суток за одну дельту

        assertEquals(session.date.plusDays(1), engine.state.value.date)

        engine.advance(2_900) // избыток отброшен: новый день снова копит от нуля
        assertEquals(session.date.plusDays(1), engine.state.value.date)

        engine.advance(100)
        assertEquals(session.date.plusDays(2), engine.state.value.date)
    }

    // 2.3 Честные переходы календаря

    @Test
    fun `short month transition goes to may 1`() = runTest {
        val session = TestGameSessions.assembled(date = APRIL_30)
        val engine = engine(backgroundScope, session)

        engine.advance(3_000)

        assertEquals(MAY_1, engine.state.value.date)
    }

    @Test
    fun `year transition goes to january 1 of next year`() = runTest {
        val session = TestGameSessions.assembled(date = LocalDate.of(1999, 12, 31))
        val engine = engine(backgroundScope, session)

        engine.advance(3_000)

        assertEquals(LocalDate.of(2000, 1, 1), engine.state.value.date)
    }

    // 2.4 Отсутствие обработки вне смены дня

    @Test
    fun `delta below day duration leaves session unchanged`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(2_999)

        assertEquals(session, engine.state.value)
    }

    // 2.5 Длительность дня в конфигурации и intent смены скорости

    @Test
    fun `default config changes day after three seconds`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(2_999)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(1)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `non-default config changes day after its duration`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session, config = GameTimeConfig(dayDurationMillis = 5_000))

        engine.advance(4_999)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(1)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `setDayDuration keeps accumulated time and day changes on next delta`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(1_500)
        engine.setDayDuration(1_000)

        engine.advance(100)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `setDayDuration does not reset accumulated time below new duration`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(1_500)
        engine.setDayDuration(2_000)

        engine.advance(400)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(100)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `rejects zero day duration in config and intent`() = runTest {
        val session = TestGameSessions.assembled()

        assertFailsWith<IllegalArgumentException> {
            GameEngine(
                scope = backgroundScope,
                session = session,
                random = SeededRandomSource(seed = 42),
                config = GameTimeConfig(dayDurationMillis = 0),
                ticker = TickerStub(),
            )
        }

        val engine = engine(backgroundScope, session)
        assertFailsWith<IllegalArgumentException> { engine.setDayDuration(0) }
    }

    // 2.6 Публикация полных снапшотов

    @Test
    fun `equal snapshots are not re-emitted and day change emits exactly once`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        val emissions = mutableListOf<GameSession>()
        backgroundScope.launch { engine.state.collect { emissions += it } }
        runCurrent()

        assertEquals(listOf(session), emissions)

        engine.advance(2_999)
        runCurrent()
        assertEquals(1, emissions.size)

        engine.advance(1)
        runCurrent()
        assertEquals(2, emissions.size)
        assertEquals(session.copy(date = session.date.plusDays(1)), emissions[1])
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `rejects negative delta`() = runTest {
        val engine = engine(backgroundScope, TestGameSessions.assembled())

        assertFailsWith<IllegalArgumentException> { engine.advance(-1) }
    }

    // R-M1, R-M2: событие месяца и порядок «снапшот → событие»

    @Test
    fun `april close publishes one month closed with full payload after snapshot update`() = runTest {
        val session = moneySession(oilPrice = "160.00")
        val random = ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0, 20, 10, 5, 2)
            .withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.0)
        val engine = engine(backgroundScope, session, random)

        // Коллектор подписан на UnconfinedTestDispatcher: его возобновление происходит синхронно
        // внутри tryEmit, в потоке вызывающего advance. Поэтому снапшот читается в момент
        // публикации события, а не после возврата из advance. Различаемость проверки порядка
        // держится именно на этом: на StandardTestDispatcher (диспетчере runTest) обработчик
        // выполнился бы на runCurrent() и увидел бы финальный state при любом порядке публикации.
        val events = mutableListOf<GameEvent>()
        var stateAtEvent: GameSession? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                events += event
                stateAtEvent = engine.state.value
            }
        }
        runCurrent()

        engine.advance(3_000)
        runCurrent()

        assertEquals(1, events.size)
        val event = events.single() as MonthClosed
        assertEquals(YearMonth.of(1999, 4), event.closedMonth)
        assertEquals(
            listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND),
            event.taxes.map { charge -> charge.kind },
        )
        assertEquals(
            listOf(BigDecimal("100.00"), BigDecimal("200.00"), BigDecimal("50.00")),
            event.taxes.map { charge -> charge.amount },
        )
        // Блок 4 по RE-формуле: слот вклада 1000.00 × 10 % / 100 = 100.00 → 1100.00,
        // слот кредита 500.00 × 20 % / 100 = 100.00 → 600.00; итоги — пересумма слотов.
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
                loans = MoneyDelta(BigDecimal("500.00"), BigDecimal("600.00")),
            ),
            event.bankUpdate,
        )
        assertEquals(
            listOf(
                PriceUpdate(PriceAsset.LAND, BigDecimal("250.00"), BigDecimal("240.00")),
                PriceUpdate(PriceAsset.OIL, BigDecimal("160.00"), BigDecimal("163.00")),
            ),
            event.priceUpdates,
        )

        // Отчёт о выплатах: непустой, три налоговых пункта без банковских событий,
        // суммы и итог согласованы с начислениями.
        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL, PayoutKind.LAND_BILL),
            event.payoutReport.items.map { item -> item.kind },
        )
        assertEquals(
            listOf(PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF),
            event.payoutReport.items.map { item -> item.direction },
        )
        assertEquals(
            event.taxes.map { charge -> charge.amount.negate() },
            event.payoutReport.items.map { item -> item.amount },
        )
        assertEquals(BigDecimal("-350.00"), event.payoutReport.total)

        // К моменту получения события снапшот уже содержит применённые эффекты.
        val observed = stateAtEvent ?: error("event was not received")
        assertEquals(MAY_1, observed.date)
        assertEquals(BigDecimal("650.00"), observed.player.balance)
        assertEquals(BigDecimal("1100.00"), observed.bank.depositsTotal)
        assertEquals(BigDecimal("600.00"), observed.bank.loansTotal)
        assertEquals(BigDecimal("240.00"), observed.world.landPrice)
        assertEquals(BigDecimal("163.00"), observed.world.globalOilPrice)
        assertEquals(BigDecimal("240.00"), observed.monthly.landHistory[MAY_1.monthValue - 1])
        assertEquals(BigDecimal("163.00"), observed.monthly.oilHistory[MAY_1.monthValue - 1])

        // Движок взял розыгрыши из переданного источника и не создал собственный:
        // три начисления, доля земли (апрель кратен четырём), clamp долговой ставки,
        // порог блока 6c и raw-розыгрыши формул цен: земля — вычитаемое, добавка;
        // нефть — добавка, вычитаемое.
        assertEquals(
            listOf(1..100_000, 1..100_000, 1..100_000, 0..6, 0..8, 0..99, 0..199, 0..9, 0..19),
            random.requestedBounds,
        )
        assertEquals(0, random.remaining)

        // Потребление события не меняет снапшот.
        assertEquals(observed, engine.state.value)
    }

    @Test
    fun `month close report stays on charges while bank update carries both term events`() = runTest {
        val base = moneySession(oilPrice = "160.00")
        val session = base.copy(
            bank = base.bank.copy(
                depositMaturity = base.bank.depositMaturity.toMutableList().also { it[FIXTURE_BANK_SLOT] = 1.0 },
                loanDue = base.bank.loanDue.toMutableList().also { it[FIXTURE_BANK_SLOT] = 1.0 },
            ),
        )
        val random = ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0, 20, 10, 5, 2)
            .withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.0)
        val engine = engine(backgroundScope, session, random)
        val events = collectEvents(engine)

        engine.advance(3_000)
        runCurrent()

        val event = events.single() as MonthClosed
        val report = event.payoutReport
        val update = event.bankUpdate
        val taxesTotal = event.taxes.fold(BigDecimal.ZERO) { sum, charge -> sum.add(charge.amount) }

        // Начисления 100/200/50; слот вклада 1000.00 × 10 % → 1100.00 выплаты,
        // слот кредита 500.00 × 20 % → 600.00 погашения. В отчёт попадают только
        // начисления; банковские суммы остаются полями BankUpdate.
        assertEquals(BigDecimal("1100.00"), update.depositPayout)
        assertEquals(BigDecimal("600.00"), update.loanRepayment)
        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL, PayoutKind.LAND_BILL),
            report.items.map { item -> item.kind },
        )
        assertEquals(
            event.taxes.map { charge -> charge.amount.negate() },
            report.items.map { item -> item.amount },
        )
        assertEquals(
            listOf(PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF),
            report.items.map { item -> item.direction },
        )
        assertEquals(taxesTotal.negate(), report.total)
        assertEquals(BigDecimal("-350.00"), report.total)
    }

    @Test
    fun `ordinary day publishes nothing and keeps money and prices unchanged`() = runTest {
        val session = moneySession(date = MAY_1)
        val engine = engine(backgroundScope, session, ScriptedRandomSource())
        val events = collectEvents(engine)

        engine.advance(3_000)
        runCurrent()

        assertEquals(MAY_2, engine.state.value.date)
        assertEquals(session.copy(date = MAY_2), engine.state.value)
        assertEquals(emptyList(), events)
    }

    @Test
    fun `december close publishes closed december and moves to january first`() = runTest {
        val session = moneySession(date = LocalDate.of(1999, 12, 31), oilPrice = "160.00")
        val random = ScriptedRandomSource(1, 1, 1, 0, 0, 0, 10, 1, 1, 2)
            .withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.0)
        val engine = engine(backgroundScope, session, random)
        val events = collectEvents(engine)

        engine.advance(3_000)
        runCurrent()

        assertEquals(LocalDate.of(2000, 1, 1), engine.state.value.date)

        // Пара событий в порядке «месяц, затем год»: порядок проверяется по индексам.
        assertEquals(2, events.size)
        assertEquals(listOf(MonthClosed::class, YearClosed::class), events.map { event -> event::class })
        val monthEvent = events[0] as MonthClosed
        assertEquals(YearMonth.of(1999, 12), monthEvent.closedMonth)
        assertEquals(3, monthEvent.taxes.size)
        assertEquals(2, monthEvent.priceUpdates.size)
        assertEquals(YearClosed(closedYear = 1999), events[1])
        // Земля: 250 − 10 + 1 = 241; нефть: 160 + 1 − 2 = 159.
        assertEquals(BigDecimal("241.00"), engine.state.value.monthly.landHistory[0])
        assertEquals(BigDecimal("159.00"), engine.state.value.monthly.oilHistory[0])

        // Годовой переход не добавляет розыгрышей сверх месячных: десять целых
        // (три начисления, две доли декабря, clamp долговой ставки, четыре raw-розыгрыша
        // UpdatePrices) и шесть дробных (отопление, четыре nextDouble ставок, порог блока 6c).
        assertEquals(
            listOf(
                1..100_000,
                1..100_000,
                1..100_000,
                0..14,
                0..6,
                0..8,
                0..19,
                0..199,
                0..1,
                0..19,
            ),
            random.requestedBounds,
        )
        assertEquals(0, random.remaining)
    }

    @Test
    fun `december transition publishes month then year with snapshot already closed`() = runTest {
        val session = moneySession(date = LocalDate.of(1999, 12, 31), oilPrice = "160.00")
        val engine = engine(
            backgroundScope,
            session,
            ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0, 0, 10, 1, 1, 2)
                .withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.0),
        )

        // Коллектор на UnconfinedTestDispatcher возобновляется синхронно внутри tryEmit:
        // снапшот читается в момент публикации каждого события, а не после возврата из advance.
        val events = mutableListOf<GameEvent>()
        val snapshotsAtEvents = mutableListOf<GameSession>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                events += event
                snapshotsAtEvents += engine.state.value
            }
        }
        runCurrent()

        engine.advance(3_000)
        runCurrent()

        assertEquals(listOf(MonthClosed::class, YearClosed::class), events.map { event -> event::class })

        // К моменту получения обоих событий снапшот уже содержит 1 января и эффекты декабря.
        val januaryFirst = LocalDate.of(2000, 1, 1)
        assertEquals(2, snapshotsAtEvents.size)
        for (snapshot in snapshotsAtEvents) {
            assertEquals(januaryFirst, snapshot.date)
            assertEquals(BigDecimal("650.00"), snapshot.player.balance)
            assertEquals(BigDecimal("1100.00"), snapshot.bank.depositsTotal)
            assertEquals(BigDecimal("600.00"), snapshot.bank.loansTotal)
            assertEquals(BigDecimal("241.00"), snapshot.world.landPrice)
            assertEquals(BigDecimal("159.00"), snapshot.world.globalOilPrice)
            assertEquals(BigDecimal("241.00"), snapshot.monthly.landHistory[0])
            assertEquals(BigDecimal("159.00"), snapshot.monthly.oilHistory[0])
        }
    }

    @Test
    fun `january close publishes month without year closed`() = runTest {
        val session = moneySession(date = LocalDate.of(1999, 1, 31))
        val engine = engine(backgroundScope, session, ScriptedRandomSource(1, 1, 1, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75))
        val events = collectEvents(engine)

        engine.advance(3_000)
        runCurrent()

        assertEquals(LocalDate.of(1999, 2, 1), engine.state.value.date)
        assertEquals(listOf(MonthClosed::class), events.map { event -> event::class })
        assertEquals(YearMonth.of(1999, 1), (events.single() as MonthClosed).closedMonth)
    }

    @Test
    fun `long delta on december transition publishes exactly one month and year pair`() = runTest {
        val session = moneySession(date = LocalDate.of(1999, 12, 31))
        val engine = engine(backgroundScope, session, ScriptedRandomSource(1, 1, 1, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75))
        val events = collectEvents(engine)

        engine.advance(600_000) // намного больше одних игровых суток
        runCurrent()

        assertEquals(LocalDate.of(2000, 1, 1), engine.state.value.date)
        assertEquals(listOf(MonthClosed::class, YearClosed::class), events.map { event -> event::class })
        assertEquals(YearMonth.of(1999, 12), (events[0] as MonthClosed).closedMonth)
        assertEquals(YearClosed(closedYear = 1999), events[1])
    }

    @Test
    fun `month boundary is the arrived first day for every month end`() = runTest {
        val monthEnds = listOf(
            LocalDate.of(1999, 1, 31),
            LocalDate.of(1999, 2, 28),
            LocalDate.of(1999, 3, 31),
            LocalDate.of(1999, 4, 30),
            LocalDate.of(1999, 9, 30),
            LocalDate.of(1999, 12, 31),
        )

        for (previousDate in monthEnds) {
            val closedMonthValue = previousDate.monthValue
            val draws = buildList {
                add(1)
                add(1)
                add(1)
                if (closedMonthValue % 3 == 0) add(0)
                if (closedMonthValue % 4 == 0) add(0)
                add(0) // clamp долговой ставки
            }
            val engine = engine(
                backgroundScope,
                moneySession(date = previousDate),
                ScriptedRandomSource(*draws.toIntArray()).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
            )
            val events = collectEvents(engine)

            engine.advance(3_000)
            runCurrent()

            val nextDate = previousDate.plusDays(1)
            assertEquals(1, nextDate.dayOfMonth)
            assertEquals(nextDate, engine.state.value.date)

            // Январская граница всегда совпадает с декабрьской: только она добавляет событие года.
            val closesYear = nextDate.monthValue == 1
            assertEquals(if (closesYear) 2 else 1, events.size)
            assertEquals(YearMonth.from(previousDate), (events[0] as MonthClosed).closedMonth)
            if (closesYear) {
                assertEquals(YearClosed(closedYear = previousDate.year), events[1])
            } else {
                assertEquals(listOf(MonthClosed::class), events.map { event -> event::class })
            }
        }

        // Непоследний день месяца границей не является: 27 февраля → 28 февраля.
        val beforeMonthEnd = engine(
            backgroundScope,
            moneySession(date = LocalDate.of(1999, 2, 27)),
            ScriptedRandomSource(),
        )
        val noEvents = collectEvents(beforeMonthEnd)

        beforeMonthEnd.advance(3_000)
        runCurrent()

        assertEquals(LocalDate.of(1999, 2, 28), beforeMonthEnd.state.value.date)
        assertEquals(emptyList(), noEvents)
    }

    @Test
    fun `long delta closes the month exactly once`() = runTest {
        val engine = engine(backgroundScope, moneySession(), ScriptedRandomSource(1, 1, 1, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75))
        val events = collectEvents(engine)

        engine.advance(600_000) // намного больше одних игровых суток
        runCurrent()

        assertEquals(MAY_1, engine.state.value.date)
        assertEquals(1, events.size)
        assertEquals(YearMonth.of(1999, 4), (events.single() as MonthClosed).closedMonth)
    }

    // R-M8: снапшот — источник истины, событие at-most-once

    @Test
    fun `no subscriber keeps snapshot updated and engine does not fail`() = runTest {
        val engine = engine(
            backgroundScope,
            moneySession(oilPrice = "160.00"),
            ScriptedRandomSource(1, 1, 1, 0, 0, 20, 10, 5, 2).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.0),
        )

        engine.advance(3_000)
        runCurrent()

        assertEquals(MAY_1, engine.state.value.date)
        assertEquals(BigDecimal("999.97"), engine.state.value.player.balance)
        assertEquals(BigDecimal("240.00"), engine.state.value.world.landPrice)
        assertEquals(BigDecimal("163.00"), engine.state.value.world.globalOilPrice)
    }

    @Test
    fun `late subscriber does not receive the old month closed`() = runTest {
        val engine = engine(backgroundScope, moneySession(), ScriptedRandomSource(1, 1, 1, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75))

        engine.advance(3_000) // апрель закрыт без подписчика
        runCurrent()

        val events = collectEvents(engine)
        assertEquals(emptyList(), events)

        engine.advance(3_000) // 1 мая → 2 мая: вне границы месяца
        runCurrent()
        assertEquals(emptyList(), events)
    }

    @Test
    fun `event consumption does not change the snapshot`() = runTest {
        val session = moneySession()
        val mayIndex = MAY_1.monthValue - 1

        // Эталон строится из входов кейса и известной арифметики месяца, без чтения состояния
        // движка: баланс 1000.00 − (100.00 + 200.00 + 50.00); слот вклада 1000.00 × 10 %
        // → 1100.00, слот кредита 500.00 × 20 % → 600.00, итоги — пересумма этих слотов;
        // отопление 30.00 × 1.5 / 4 = 11.25, порог блока 6c не пройден — цены нетронуты,
        // текущие цены записаны в слот наступившего месяца.
        val closed = moneySession(
            date = MAY_1,
            balance = "650.00",
            depositsTotal = "1100.00",
            loansTotal = "600.00",
            depositSlot = "1100.00",
            loanSlot = "600.00",
            landPrice = "250.00",
            oilPrice = "30.00",
        )
        val expected = closed.copy(
            world = closed.world
                .withNewMonthPrices(landPrice = BigDecimal("250.00"), oilPrice = BigDecimal("30.00"))
                .copy(
                    heatingOilCost = BigDecimal("11.25"),
                    // Блок 5: 8000 × (0.1 + 0 + 0.5/7) → 1374; clamp 6a заменяет долговую на 31.
                    creditInterest = 1374,
                    debtInterest = 31,
                ),
            monthly = session.monthly.copy(
                landHistory = session.monthly.landHistory.toMutableList().also { it[mayIndex] = BigDecimal("250.00") },
                oilHistory = session.monthly.oilHistory.toMutableList().also { it[mayIndex] = BigDecimal("30.00") },
            ),
        )

        val engine = engine(
            backgroundScope,
            session,
            ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )

        // Оба коллектора подписаны на UnconfinedTestDispatcher: снапшот читается в обработчике
        // синхронно, внутри tryEmit, а не после возврата из advance. Поэтому проверка ловит и
        // неприменённые месячные эффекты к моменту события, и перезапись состояния при публикации.
        val states = mutableListOf<GameSession>()
        val events = mutableListOf<GameEvent>()
        var snapshotAtEvent: GameSession? = null
        var emissionsAtEvent = -1
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.state.collect { snapshot -> states += snapshot }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                events += event
                snapshotAtEvent = engine.state.value
                emissionsAtEvent = states.size
            }
        }
        runCurrent()
        assertEquals(listOf(session), states)

        engine.advance(3_000)
        runCurrent()

        assertEquals(1, events.size)
        assertEquals(YearMonth.of(1999, 4), (events.single() as MonthClosed).closedMonth)

        // Снапшот в обработчике: каждое наблюдаемое поле и снапшот целиком сверяются с эталоном.
        val observed = snapshotAtEvent ?: error("event was not received")
        assertEquals(MAY_1, observed.date)
        assertEquals(BigDecimal("650.00"), observed.player.balance)
        assertEquals(BigDecimal("1100.00"), observed.bank.depositsTotal)
        assertEquals(BigDecimal("600.00"), observed.bank.loansTotal)
        assertEquals(BigDecimal("250.00"), observed.world.landPrice)
        assertEquals(BigDecimal("30.00"), observed.world.globalOilPrice)
        assertEquals(expected, observed)

        // К закрытию месяца ровно одна новая эмиссия: начальный снапшот + снапшот с эффектами.
        // Получение события эмиссий не добавляет ни в обработчике, ни после него.
        assertEquals(2, emissionsAtEvent)
        assertEquals(2, states.size)
        assertEquals(listOf(session, expected), states)

        // Потребление события не меняет снапшот: финальное состояние равно прочитанному в обработчике.
        assertEquals(expected, engine.state.value)
        assertEquals(observed, engine.state.value)
    }

    // R-M9: единый поток случайности и воспроизводимость

    @Test
    fun `two runs with the same seed produce equal sessions and month closed sequences`() = runTest {
        val first = closeTwoMonths(seed = 42)
        val second = closeTwoMonths(seed = 42)

        assertEquals(first, second)
        assertEquals(1, first.second.size)
        assertEquals(YearMonth.of(1999, 4), first.second.single().closedMonth)
    }

    @Test
    fun `slot state does not shift the fixed seed month closed sequence`() = runTest {
        val slotted = closeTwoMonths(seed = 42)
        val zeroSlots = closeTwoMonths(seed = 42) {
            moneySession(depositsTotal = "0.00", loansTotal = "0.00", depositSlot = "0.00", loanSlot = "0.00")
        }

        // Начисление блока 4 не расходует розыгрыши: при одном сиде месяц, налоги, цены
        // и мир совпадают дословно; различается только банковское обновление — по слотам.
        assertEquals(
            slotted.second.map { event -> event.closedMonth to event.taxes },
            zeroSlots.second.map { event -> event.closedMonth to event.taxes },
        )
        assertEquals(
            slotted.second.map { event -> event.priceUpdates },
            zeroSlots.second.map { event -> event.priceUpdates },
        )
        assertEquals(slotted.first.world, zeroSlots.first.world)
        assertEquals(slotted.first.player.balance, zeroSlots.first.player.balance)
        assertEquals(
            listOf(MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00"))),
            slotted.second.map { event -> event.bankUpdate.deposits },
        )
        assertEquals(
            listOf(MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00"))),
            zeroSlots.second.map { event -> event.bankUpdate.deposits },
        )
    }

    @Test
    fun `slot accrual requests no random draws for non-zero and zero slots`() = runTest {
        val slottedRandom = ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0, 20, 10, 5, 2)
            .withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.0)
        val zeroRandom = ScriptedRandomSource(10_000, 20_000, 5_000, 0, 0, 20, 10, 5, 2)
            .withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.0)

        engine(backgroundScope, moneySession(oilPrice = "160.00"), slottedRandom).advance(3_000)
        engine(
            backgroundScope,
            moneySession(
                oilPrice = "160.00",
                depositsTotal = "0.00",
                loansTotal = "0.00",
                depositSlot = "0.00",
                loanSlot = "0.00",
            ),
            zeroRandom,
        ).advance(3_000)
        runCurrent()

        // Ненулевые и нулевые слоты проходят одинаковые розыгрыши в одинаковом порядке.
        assertEquals(slottedRandom.requestedBounds, zeroRandom.requestedBounds)
        assertEquals(0, slottedRandom.remaining)
        assertEquals(0, zeroRandom.remaining)
    }

    @Test
    fun `month calculation continues the random stream consumed by start`() = runTest {
        val startDraws = 3

        val expectedStream = SeededRandomSource(seed = 42)
        repeat(startDraws) { expectedStream.nextInt(fromInclusive = 0, untilExclusive = 100) }
        val expectedCharges = listOf(
            MoneyMath.ofCents(expectedStream.nextInt(1, 100_001)),
            MoneyMath.ofCents(expectedStream.nextInt(1, 100_001)),
            MoneyMath.ofCents(expectedStream.nextInt(1, 100_001)),
        )

        val random = SeededRandomSource(seed = 42)
        repeat(startDraws) { random.nextInt(fromInclusive = 0, untilExclusive = 100) }
        val engine = engine(backgroundScope, moneySession(), random)
        val events = collectEvents(engine)

        engine.advance(3_000)
        runCurrent()

        assertEquals(
            expectedCharges,
            (events.single() as MonthClosed).taxes.map { charge -> charge.amount },
        )
    }

    // R-E1, R-E2: поток состояния имущества рядом со снапшотом

    @Test
    fun `engine exposes the estate flow next to the snapshot and starts from the session estate`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        assertEquals(session, engine.state.value)
        assertEquals(session.estate, engine.estate.value)
    }

    @Test
    fun `new estate subscriber receives the current value on connect without an advance`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val engine = engine(backgroundScope, session, ScriptedRandomSource())

        engine.advance(3_000) // 1 мая → 2 мая: обычная смена дня, розыгрышей нет
        val current = engine.estate.value

        val received = mutableListOf<Estate>()
        backgroundScope.launch { engine.estate.collect { estate -> received += estate } }
        runCurrent()

        assertEquals(listOf(current), received)
        assertEquals(session.estate, received.single())
        assertEquals(engine.state.value.estate, received.single())
    }

    @Test
    fun `ordinary day change keeps the estate flow equal to the snapshot estate`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val engine = engine(backgroundScope, session, ScriptedRandomSource())

        val emissions = mutableListOf<Estate>()
        backgroundScope.launch { engine.estate.collect { estate -> emissions += estate } }
        runCurrent()
        assertEquals(listOf(session.estate), emissions)

        engine.advance(3_000)
        runCurrent()

        assertEquals(MAY_2, engine.state.value.date)
        assertEquals(engine.state.value.estate, engine.estate.value)
        assertEquals(session.estate, engine.estate.value)
        // Имущество геймплеем не меняется: StateFlow схлопывает равное значение, повторной эмиссии нет.
        assertEquals(listOf(session.estate), emissions)
    }

    @Test
    fun `month close keeps the estate flow equal to the snapshot estate at event time`() = runTest {
        val session = moneySession()
        val engine = engine(
            backgroundScope,
            session,
            ScriptedRandomSource(1, 1, 1, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )

        // Коллектор на UnconfinedTestDispatcher: обработчик читает поток имущества внутри
        // tryEmit, то есть в момент публикации события, а не после возврата из advance.
        val events = mutableListOf<GameEvent>()
        val estatesAtEvent = mutableListOf<Estate>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                events += event
                estatesAtEvent += engine.estate.value
            }
        }
        runCurrent()

        engine.advance(3_000)
        runCurrent()

        assertEquals(1, events.size)
        assertEquals(listOf(session.estate), estatesAtEvent)
        assertEquals(MAY_1, engine.state.value.date)
        assertEquals(engine.state.value.estate, engine.estate.value)
        assertEquals(session.estate, engine.estate.value)
    }

    @Test
    fun `year close keeps the estate flow equal to the snapshot estate and publishes month then year`() = runTest {
        val session = moneySession(date = LocalDate.of(1999, 12, 31))
        val engine = engine(
            backgroundScope,
            session,
            ScriptedRandomSource(1, 1, 1, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )
        val events = collectEvents(engine)

        engine.advance(3_000)
        runCurrent()

        assertEquals(LocalDate.of(2000, 1, 1), engine.state.value.date)
        assertEquals(listOf(MonthClosed::class, YearClosed::class), events.map { event -> event::class })
        assertEquals(engine.state.value.estate, engine.estate.value)
        assertEquals(session.estate, engine.estate.value)
    }

    @Test
    fun `estate flow requests no random draws and keeps the snapshot as the source of truth`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val random = ScriptedRandomSource() // любой незаскриптованный розыгрыш — ошибка
        val engine = engine(backgroundScope, session, random)

        val received = mutableListOf<Estate>()
        backgroundScope.launch { engine.estate.collect { estate -> received += estate } }
        runCurrent()

        engine.advance(3_000)
        runCurrent()

        assertEquals(listOf(session.estate), received)
        assertEquals(session.copy(date = MAY_2), engine.state.value)
        assertEquals(engine.state.value.estate, received.single())
        assertEquals(0, random.remaining)
    }

    private fun TestScope.closeTwoMonths(
        seed: Long,
        session: () -> GameSession = { moneySession() },
    ): Pair<GameSession, List<MonthClosed>> {
        val random = SeededRandomSource(seed)
        repeat(3) { random.nextInt(fromInclusive = 0, untilExclusive = 100) }
        val engine = engine(this, session(), random)
        val events = mutableListOf<MonthClosed>()
        backgroundScope.launch { engine.events.collect { event -> events += event as MonthClosed } }
        runCurrent()

        engine.advance(3_000) // 30 апреля → 1 мая: месяц закрыт
        engine.advance(3_000) // 1 мая → 2 мая: обычный день
        runCurrent()

        return engine.state.value to events.toList()
    }
}
