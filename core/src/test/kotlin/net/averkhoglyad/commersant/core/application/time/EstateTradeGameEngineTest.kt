package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.averkhoglyad.commersant.core.application.estate.EstateTrade
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Подставной тикер: дельты в тестах движка подаются прямыми вызовами [GameEngine.advance]. */
private class TradeTickerStub : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

private val APRIL_30 = LocalDate.of(1999, 4, 30)
private val MAY_1 = LocalDate.of(1999, 5, 1)
private val MAY_2 = LocalDate.of(1999, 5, 2)
private val DECEMBER_31 = LocalDate.of(1999, 12, 31)

private fun tradeEngine(
    scope: CoroutineScope,
    session: GameSession,
    random: RandomSource = SeededRandomSource(seed = 42),
) = GameEngine(scope = scope, session = session, random = random, ticker = TradeTickerStub())

private fun TestScope.collectTradeEvents(engine: GameEngine): MutableList<GameEvent> {
    val events = mutableListOf<GameEvent>()
    backgroundScope.launch { engine.events.collect { event -> events += event } }
    runCurrent()
    return events
}

/**
 * Движковый интент `trade(intent)` по дельте
 * `openspec/changes/add-estate-trade/specs/game/estate-trade/spec.md`
 * («Иммутабельное применение сделки и согласованность потоков», «Синхронизация торговых
 * интентов с продвижением времени», «Детерминированные цены без источника случайности»,
 * сценарий «Последовательность розыгрышей не смещается») и design
 * §«Размещение торговых интентов в движке».
 *
 * Отказ и отсутствие событий проверяются значениями потоков, а не верификацией моков.
 */
class EstateTradeGameEngineTest {

    // R8: применённый интент обновляет снапшот и поток имущества, прежний снимок неизменен

    @Test
    fun `accepted stock trade updates snapshot and estate flow from the pure apply result`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val engine = tradeEngine(backgroundScope, session)
        val states = mutableListOf<GameSession>()
        val estates = mutableListOf<Estate>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.state.collect { snapshot -> states += snapshot }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.estate.collect { estate -> estates += estate }
        }
        runCurrent()

        val before = engine.state.value
        val intent = EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5)
        val result = engine.trade(intent)
        runCurrent()

        val expected = EstateTrade.apply(intent, before).session
        assertEquals(EstateTradeResult.Accepted, result)
        assertEquals(expected, engine.state.value)
        assertEquals(expected.estate, engine.estate.value)
        assertEquals(202.5, expected.estate.oil)
        assertEquals(BigDecimal("99937.50"), expected.player.balance)
        assertEquals(listOf(before, expected), states)
        assertEquals(listOf(before.estate, expected.estate), estates)

        // Иммутабельность: снимок, полученный до вызова, не изменился.
        assertEquals(session, before)
        assertEquals(200.0, before.estate.oil)
        assertEquals(MoneyMath.of(100_000), before.player.balance)
    }

    @Test
    fun `accepted level trade updates snapshot and estate flow from the pure apply result`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val engine = tradeEngine(backgroundScope, session)
        val before = engine.state.value
        val intent = EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR)

        val result = engine.trade(intent)

        val expected = EstateTrade.apply(intent, before).session
        assertEquals(EstateTradeResult.Accepted, result)
        assertEquals(expected, engine.state.value)
        assertEquals(expected.estate, engine.estate.value)
        assertEquals(4, expected.estate.carLevel)
        assertEquals(session.prices.carValue(4), expected.estate.carValue)
        assertEquals(MoneyMath.of(80_000), expected.player.balance)
        assertEquals(session, before)
    }

    // R8: отказ не меняет наблюдаемое состояние и не даёт новых публикаций

    @Test
    fun `rejected trade keeps snapshot and estate flow unchanged without new publications`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val engine = tradeEngine(backgroundScope, session)
        val states = mutableListOf<GameSession>()
        val estates = mutableListOf<Estate>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.state.collect { snapshot -> states += snapshot }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.estate.collect { estate -> estates += estate }
        }
        runCurrent()

        val result = engine.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1_000.0))
        runCurrent()

        assertEquals(EstateTradeResult.Rejected(EstateTradeRejectionReason.STOCK_BOUNDS), result)
        assertEquals(session, engine.state.value)
        assertEquals(session.estate, engine.estate.value)
        assertEquals(listOf(session), states)
        assertEquals(listOf(session.estate), estates)
    }

    // R8/R9: сделки не публикуют событий — ни принятые, ни отказные

    @Test
    fun `trade publishes no engine events for accepted and rejected intents`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val topLevel = session.copy(
            estate = session.estate.copy(carLevel = 7, carValue = session.prices.carValue(7)),
        )
        val engine = tradeEngine(backgroundScope, topLevel)
        val events = collectTradeEvents(engine)

        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.0)),
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.LEVEL_BOUNDS),
            engine.trade(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR)),
        )
        runCurrent()

        assertEquals(emptyList(), events)
    }

    // R9: месячные и годовые события появляются в те же моменты, что и без сделок

    @Test
    fun `trades between ticks do not shift month closed moments`() = runTest {
        val first = tradeEngine(backgroundScope, TestGameSessions.assembled(date = APRIL_30))
        val second = tradeEngine(backgroundScope, TestGameSessions.assembled(date = APRIL_30))
        val firstEvents = collectTradeEvents(first)
        val secondEvents = collectTradeEvents(second)

        assertEquals(
            EstateTradeResult.Accepted,
            first.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 10.0)),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            first.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 10.0)),
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.STOCK_BOUNDS),
            first.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1_000.0)),
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.NON_POSITIVE_AMOUNT),
            first.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 0.0)),
        )

        first.advance(3_000)
        second.advance(3_000)
        runCurrent()

        assertEquals(MAY_1, first.state.value.date)
        assertEquals(MAY_1, second.state.value.date)
        assertEquals(secondEvents.map { event -> event::class }, firstEvents.map { event -> event::class })
        assertEquals(listOf(MonthClosed::class), firstEvents.map { event -> event::class })
        assertEquals(
            (secondEvents.single() as MonthClosed).closedMonth,
            (firstEvents.single() as MonthClosed).closedMonth,
        )

        first.advance(3_000)
        second.advance(3_000)
        runCurrent()

        assertEquals(MAY_2, first.state.value.date)
        assertEquals(1, firstEvents.size)
        assertEquals(1, secondEvents.size)
    }

    @Test
    fun `trades between ticks do not shift year closed moment`() = runTest {
        val first = tradeEngine(backgroundScope, TestGameSessions.assembled(date = DECEMBER_31))
        val second = tradeEngine(backgroundScope, TestGameSessions.assembled(date = DECEMBER_31))
        val firstEvents = collectTradeEvents(first)
        val secondEvents = collectTradeEvents(second)

        assertEquals(
            EstateTradeResult.Accepted,
            first.trade(EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE)),
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS),
            first.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 10_000.0)),
        )

        first.advance(3_000)
        second.advance(3_000)
        runCurrent()

        assertEquals(
            listOf(MonthClosed::class, YearClosed::class),
            firstEvents.map { event -> event::class },
        )
        assertEquals(secondEvents.map { event -> event::class }, firstEvents.map { event -> event::class })
        assertEquals(
            YearClosed(closedYear = 1999),
            firstEvents.filterIsInstance<YearClosed>().single(),
        )
        assertEquals(
            secondEvents.filterIsInstance<YearClosed>().single(),
            firstEvents.filterIsInstance<YearClosed>().single(),
        )
        assertEquals(
            (secondEvents.first() as MonthClosed).closedMonth,
            (firstEvents.first() as MonthClosed).closedMonth,
        )
    }

    // R9: единый монитор bank + trade + advance оставляет баланс и имущество согласованными

    @Test
    fun `bank trade and advance leave balance and estate consistent with the snapshot`() = runTest {
        val engine = tradeEngine(backgroundScope, TestGameSessions.assembled(date = MAY_1))

        assertEquals(
            BankOperationResult.Accepted,
            engine.bank(BankOperation.OpenDeposit(MoneyMath.of(400))),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.0)),
        )
        engine.advance(3_000)

        val snapshot = engine.state.value
        assertEquals(MAY_2, snapshot.date)
        assertEquals(MoneyMath.of(99_550), snapshot.player.balance)
        assertEquals(MoneyMath.of(400), snapshot.bank.depositsTotal)
        assertEquals(202.0, snapshot.estate.oil)
        assertEquals(snapshot.estate, engine.estate.value)
    }

    @Test
    fun `trade waits for the same engine monitor as advance and bank`() {
        val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        try {
            val engine = tradeEngine(scope, TestGameSessions.assembled(date = MAY_1))
            val result = AtomicReference<EstateTradeResult?>()
            val started = CountDownLatch(1)
            val done = CountDownLatch(1)
            val worker = thread(start = false, name = "estate-trade-worker") {
                started.countDown()
                result.set(engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 1.0)))
                done.countDown()
            }

            // Монитор захвачен тестом до старта потока: @Synchronized trade обязан ждать
            // освобождения того же монитора экземпляра, что и advance/bank/setDayDuration.
            synchronized(engine) {
                worker.start()
                assertTrue(started.await(2, TimeUnit.SECONDS), "trade worker did not start")
                assertFalse(
                    done.await(150, TimeUnit.MILLISECONDS),
                    "trade must wait for the engine monitor",
                )
            }

            assertTrue(done.await(2, TimeUnit.SECONDS), "trade did not finish after monitor release")
            worker.join(2_000)
            assertEquals(EstateTradeResult.Accepted, result.get())
            assertEquals(201.0, engine.estate.value.oil)
            assertEquals(engine.state.value.estate, engine.estate.value)
        } finally {
            scope.cancel()
        }
    }

    // R8, деградация: без подписчиков сделка не теряется, поздний подписчик видит поток

    @Test
    fun `trade without subscribers is not lost and late subscriber gets current estate`() = runTest {
        val engine = tradeEngine(backgroundScope, TestGameSessions.assembled(date = MAY_1))

        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE)),
        )
        assertEquals(engine.state.value.estate, engine.estate.value)

        val received = mutableListOf<Estate>()
        backgroundScope.launch { engine.estate.collect { estate -> received += estate } }
        runCurrent()

        assertEquals(listOf(engine.state.value.estate), received)
        assertEquals(4, received.single().houseLevel)
    }

    // R9: конкурентные advance и trade не оставляют частично применённых состояний

    @Test
    fun `concurrent advance and trade never expose partially applied state`() {
        val session = TestGameSessions.assembled(date = MAY_1)
        val engineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val collectorScope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        try {
            val engine = tradeEngine(engineScope, session, SeededRandomSource(seed = 42))
            val oilPrice = session.world.globalOilPrice
            val landPrice = session.world.landPrice
            val invariant = tradeInvariant(session, oilPrice, landPrice)
            val failures = ConcurrentLinkedQueue<Throwable>()
            val observations = AtomicInteger()
            val firstObservation = CountDownLatch(1)
            val collected = Collections.synchronizedList(mutableListOf<GameSession>())

            // Каждая опубликованная эмиссия снапшота обязана быть согласованной: сделка
            // применена целиком либо не применена вовсе (инвариант баланс↔запасы).
            collectorScope.launch {
                engine.state.collect { snapshot ->
                    try {
                        assertTradeInvariant(snapshot, invariant, oilPrice, landPrice)
                        collected += snapshot
                    } catch (t: Throwable) {
                        failures += t
                    }
                }
            }

            val stop = AtomicBoolean(false)
            val sampler = thread(isDaemon = true, name = "estate-trade-sampler") {
                while (!stop.get()) {
                    try {
                        // Наблюдение под монитором движка: пара (снапшот, поток имущества)
                        // читается без окна частичного применения.
                        synchronized(engine) {
                            val snapshot = engine.state.value
                            val estate = engine.estate.value
                            assertEquals(
                                snapshot.estate,
                                estate,
                                "estate flow diverged from the snapshot estate",
                            )
                            assertTradeInvariant(snapshot, invariant, oilPrice, landPrice)
                        }
                        if (observations.incrementAndGet() == 1) {
                            firstObservation.countDown()
                        }
                    } catch (t: Throwable) {
                        failures += t
                        stop.set(true)
                    }
                }
            }
            val acceptedBuys = AtomicInteger()
            val acceptedSells = AtomicInteger()
            val rejected = AtomicInteger()
            try {
                assertTrue(firstObservation.await(2, TimeUnit.SECONDS), "sampler did not observe a state")

                val producers = listOf(
                    tradeProducer("estate-trade-oil-buy", failures) {
                        repeat(100) {
                            val result = engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.0))
                            if (result == EstateTradeResult.Accepted) {
                                acceptedBuys.incrementAndGet()
                            } else {
                                failures += AssertionError("oil buy must be accepted, was $result")
                            }
                        }
                    },
                    tradeProducer("estate-trade-land-sell", failures) {
                        repeat(50) {
                            val result = engine.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1.0))
                            if (result == EstateTradeResult.Accepted) {
                                acceptedSells.incrementAndGet()
                            } else {
                                failures += AssertionError("land sell must be accepted, was $result")
                            }
                        }
                    },
                    tradeProducer("estate-trade-negative", failures) {
                        repeat(100) {
                            val result = engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.LAND, -1.0))
                            if (result is EstateTradeResult.Rejected) {
                                rejected.incrementAndGet()
                            } else {
                                failures += AssertionError("negative amount must be rejected, was $result")
                            }
                        }
                    },
                    tradeProducer("estate-trade-stock-bounds", failures) {
                        repeat(100) {
                            val result = engine.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1_000.0))
                            if (result is EstateTradeResult.Rejected) {
                                rejected.incrementAndGet()
                            } else {
                                failures += AssertionError("stock bounds sale must be rejected, was $result")
                            }
                        }
                    },
                    tradeProducer("estate-advance-a", failures) { repeat(5) { engine.advance(3_000) } },
                    tradeProducer("estate-advance-b", failures) { repeat(5) { engine.advance(3_000) } },
                )
                producers.forEach { producer ->
                    producer.join(10_000)
                    assertFalse(producer.isAlive, "producer ${producer.name} did not finish")
                }
            } finally {
                stop.set(true)
                sampler.interrupt()
                sampler.join(2_000)
            }

            assertFalse(sampler.isAlive, "sampler did not finish")
            assertTrue(
                Thread.getAllStackTraces().keys.none { candidate -> candidate.name == "estate-trade-sampler" },
                "sampler thread is still alive after the test",
            )

            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
            assertTrue(observations.get() > 0, "sampler did not observe a single state")
            assertTrue(collected.isNotEmpty(), "no snapshots were published")

            val final = engine.state.value
            assertEquals(MAY_1.plusDays(10), final.date)
            assertEquals(400.0, final.estate.oil)
            assertEquals(25.0, final.estate.land)
            assertEquals(MoneyMath.of(107_500), final.player.balance)
            assertEquals(final.estate, engine.estate.value)
            assertEquals(100, acceptedBuys.get())
            assertEquals(50, acceptedSells.get())
            assertEquals(200, rejected.get())
        } finally {
            engineScope.cancel()
            collectorScope.cancel()
        }
    }

    /**
     * Инвариант согласованности снимка при торговых сделках: сделки меняют только баланс
     * и запасы по фиксированным ценам мира, поэтому `баланс + цена_нефти × нефть +
     * цена_земли × земля` неизменен. Нарушение означало бы частично применённую сделку.
     */
    private fun assertTradeInvariant(
        snapshot: GameSession,
        invariant: BigDecimal,
        oilPrice: BigDecimal,
        landPrice: BigDecimal,
    ) {
        val value = tradeInvariant(snapshot, oilPrice, landPrice)
        assertEquals(0, value.compareTo(invariant), "partially applied state: $snapshot")
    }

    /** Поток-производитель, складывающий любое исключение в общий журнал отказов. */
    private fun tradeProducer(
        name: String,
        failures: ConcurrentLinkedQueue<Throwable>,
        body: () -> Unit,
    ): Thread = thread(name = name) {
        try {
            body()
        } catch (t: Throwable) {
            failures += t
        }
    }

    private fun tradeInvariant(
        snapshot: GameSession,
        oilPrice: BigDecimal,
        landPrice: BigDecimal,
    ): BigDecimal = MoneyMath.normalize(
        snapshot.player.balance +
            MoneyMath.multiplyBy(oilPrice, BigDecimal.valueOf(snapshot.estate.oil)) +
            MoneyMath.multiplyBy(landPrice, BigDecimal.valueOf(snapshot.estate.land)),
    )
}
