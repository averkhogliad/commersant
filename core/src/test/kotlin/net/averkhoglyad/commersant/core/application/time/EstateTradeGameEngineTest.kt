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
import net.averkhoglyad.commersant.core.application.month.MonthClose
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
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

/** Источник с тем же seed, что [SeededRandomSource], плюс счётчики обращений к розыгрышам. */
private class TradeCountingRandomSource(seed: Long) : RandomSource {
    private val delegate = SeededRandomSource(seed)

    /** Число обращений к `nextInt` за время теста. */
    var intCalls: Int = 0
        private set

    /** Число обращений к `nextDouble` за время теста. */
    var doubleCalls: Int = 0
        private set

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        intCalls += 1
        return delegate.nextInt(fromInclusive, untilExclusive)
    }

    override fun nextDouble(): Double {
        doubleCalls += 1
        return delegate.nextDouble()
    }
}

private fun Estate.ownedOf(asset: LevelAsset): OwnedAsset = when (asset) {
    LevelAsset.CAR -> car
    LevelAsset.HOUSE -> house
}

private fun Estate.levelOf(asset: LevelAsset): Int = when (val key = ownedOf(asset).key) {
    null -> 0
    else -> when (asset) {
        LevelAsset.CAR -> AssetKeyCatalog.carLevel(key)
        LevelAsset.HOUSE -> AssetKeyCatalog.houseLevel(key)
    }
}

private fun Estate.valueOf(asset: LevelAsset): BigDecimal = ownedOf(asset).value

private fun Estate.insuranceOf(asset: LevelAsset): AssetInsurance = ownedOf(asset).insurance

private fun assetKey(asset: LevelAsset, level: Int): String = when (asset) {
    LevelAsset.CAR -> AssetKeyCatalog.carKey(level)
    LevelAsset.HOUSE -> AssetKeyCatalog.houseKey(level)
}

private fun GameSession.offerPrice(asset: LevelAsset, level: Int): BigDecimal {
    val key = assetKey(asset, level)
    val offers = when (asset) {
        LevelAsset.CAR -> assetOffers.cars
        LevelAsset.HOUSE -> assetOffers.houses
    }
    return offers.single { offer -> offer.key == key }.price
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
 * `openspec/changes/add-estate-market/specs/game/estate-trade/spec.md`
 * («Иммутабельное применение сделки и согласованность потоков», «Синхронизация торговых
 * интентов с продвижением времени», «Единый источник случайности и детерминизм») и
 * design §«Интеграция с движком и потоком имущества»; запасные сделки и отсутствие
 * событий сохраняют прежний контракт
 * (`openspec/changes/add-estate-trade/specs/game/estate-trade/spec.md`).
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

        val expected = EstateTrade.apply(intent, before, SeededRandomSource(seed = 42)).session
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
        val intent = EstateTradeIntent.BuyLevelAsset(
            key = AssetKeyCatalog.carKey(4),
            insurance = false,
        )

        val result = engine.trade(intent)

        val expected = EstateTrade.apply(intent, before, SeededRandomSource(seed = 42)).session
        assertEquals(EstateTradeResult.Accepted, result)
        assertEquals(expected, engine.state.value)
        assertEquals(expected.estate, engine.estate.value)
        assertEquals(AssetKeyCatalog.carKey(4), expected.estate.car.key)
        assertEquals(session.offerPrice(LevelAsset.CAR, 4), expected.estate.car.value)
        assertEquals(MoneyMath.of(100_000), expected.player.balance)
        assertEquals(session, before)
    }

    // Покупка со страховкой: один публикуемый снимок, частичного состояния без страховки нет

    @Test
    fun `insured level purchase publishes one snapshot with insurance applied and no uninsured intermediate state`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val engine = tradeEngine(backgroundScope, session, SeededRandomSource(seed = 42))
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
        val intent = EstateTradeIntent.BuyLevelAsset(
            key = AssetKeyCatalog.houseKey(4),
            insurance = true,
        )
        val result = engine.trade(intent)
        runCurrent()

        val expected = EstateTrade.apply(intent, before, SeededRandomSource(seed = 42)).session
        assertEquals(EstateTradeResult.Accepted, result)
        assertEquals(expected, engine.state.value)
        assertEquals(expected.estate, engine.estate.value)
        assertEquals(listOf(before, expected), states)
        assertEquals(listOf(before.estate, expected.estate), estates)
        assertEquals(AssetKeyCatalog.houseKey(4), expected.estate.house.key)
        assertEquals(before.offerPrice(LevelAsset.HOUSE, 4), expected.estate.house.value)
        assertTrue(expected.estate.house.insurance.insured)
        assertTrue(expected.estate.house.insurance.coveragePercent in 80..104)
        assertTrue(expected.player.balance < before.player.balance)
        assertEquals(1, estates.count { estate -> estate.house.insurance.insured })
        assertEquals(session, before)
    }

    @Test
    fun `equal snapshots and equal engine random seeds give equal insured purchase results`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val first = tradeEngine(backgroundScope, session, SeededRandomSource(seed = 42))
        val second = tradeEngine(backgroundScope, session.copy(), SeededRandomSource(seed = 42))
        assertEquals(session, second.state.value)
        val intent = EstateTradeIntent.BuyLevelAsset(
            key = AssetKeyCatalog.houseKey(4),
            insurance = true,
        )

        assertEquals(EstateTradeResult.Accepted, first.trade(intent))
        assertEquals(EstateTradeResult.Accepted, second.trade(intent))

        val expected = EstateTrade.apply(intent, session, SeededRandomSource(seed = 42)).session
        assertEquals(expected, first.state.value)
        assertEquals(expected, second.state.value)
        assertEquals(first.state.value, second.state.value)
        assertEquals(first.estate.value, second.estate.value)
        assertEquals(first.state.value.estate, first.estate.value)
        assertEquals(second.state.value.estate, second.estate.value)
        assertTrue(first.state.value.estate.house.insurance.insured)
        assertTrue(first.state.value.estate.house.insurance.coveragePercent in 80..104)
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

    @Test
    fun `level purchase and sale keep estate flow equal to snapshot and rejected sale changes nothing`() = runTest {
        LevelAsset.entries.forEach { asset ->
            val session = TestGameSessions.assembled(date = MAY_1)
            val engine = tradeEngine(backgroundScope, session, SeededRandomSource(seed = 42))
            val states = mutableListOf<GameSession>()
            val estates = mutableListOf<Estate>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                engine.state.collect { snapshot -> states += snapshot }
            }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                engine.estate.collect { estate -> estates += estate }
            }
            runCurrent()

            val beforeBuy = engine.state.value
            val buyResult = engine.trade(
                EstateTradeIntent.BuyLevelAsset(key = assetKey(asset, 4), insurance = true),
            )
            val afterBuy = engine.state.value
            assertEquals(EstateTradeResult.Accepted, buyResult, "asset $asset")
            assertEquals(afterBuy.estate, engine.estate.value, "asset $asset")
            assertEquals(4, afterBuy.estate.levelOf(asset), "asset $asset")
            assertTrue(afterBuy.estate.insuranceOf(asset).insured, "asset $asset")
            assertTrue(afterBuy.estate.insuranceOf(asset).coveragePercent in 80..104, "asset $asset")

            val beforeSell = engine.state.value
            val sellValue = beforeSell.estate.valueOf(asset)
            val sellResult = engine.trade(EstateTradeIntent.SellLevelAsset(asset))
            val afterSell = engine.state.value
            assertEquals(EstateTradeResult.Accepted, sellResult, "asset $asset")
            assertEquals(afterSell.estate, engine.estate.value, "asset $asset")
            assertEquals(0, afterSell.estate.levelOf(asset), "asset $asset")
            assertEquals(MoneyMath.of(0), afterSell.estate.valueOf(asset), "asset $asset")
            assertEquals(
                MoneyMath.normalize(beforeSell.player.balance.add(sellValue)),
                afterSell.player.balance,
                "asset $asset",
            )
            assertEquals(beforeSell.estate.car.insurance, afterSell.estate.car.insurance, "asset $asset")
            assertEquals(beforeSell.estate.house.insurance, afterSell.estate.house.insurance, "asset $asset")

            val rejectionResult = engine.trade(EstateTradeIntent.SellLevelAsset(asset))
            runCurrent()

            assertEquals(
                EstateTradeResult.Rejected(EstateTradeRejectionReason.ASSET_ABSENT),
                rejectionResult,
                "asset $asset",
            )
            assertEquals(afterSell, engine.state.value, "asset $asset")
            assertEquals(afterSell.estate, engine.estate.value, "asset $asset")
            assertEquals(listOf(beforeBuy, afterBuy, afterSell), states, "asset $asset")
            assertEquals(
                listOf(beforeBuy.estate, afterBuy.estate, afterSell.estate),
                estates,
                "asset $asset",
            )
        }
    }

    @Test
    fun `accepted stock trades and level sale consume no engine random`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val random = TradeCountingRandomSource(seed = 42)
        val engine = tradeEngine(backgroundScope, session, random)

        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.0)),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 10.0)),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE)),
        )

        assertEquals(0, random.intCalls)
        assertEquals(0, random.doubleCalls)
        assertEquals(engine.state.value.estate, engine.estate.value)
    }

    @Test
    fun `rejected trades do not consume engine random and successful purchase uses one roll`() = runTest {
        val base = TestGameSessions.assembled(date = MAY_1)
        val session = base.copy(
            player = base.player.copy(balance = MoneyMath.of(1_000)),
            estate = base.estate.copy(car = base.estate.car.copy(key = null, value = MoneyMath.of(0))),
            assetOffers = base.assetOffers.copy(
                houses = base.assetOffers.houses.filterNot { offer ->
                    offer.key == AssetKeyCatalog.houseKey(2)
                },
            ),
        )
        val random = TradeCountingRandomSource(seed = 42)
        val engine = tradeEngine(backgroundScope, session, random)

        val rejectedIntents = listOf(
            EstateTradeIntent.BuyLevelAsset(key = "car.unknown", insurance = true) to
                EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(2), insurance = false) to
                EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true) to
                EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
            EstateTradeIntent.SellLevelAsset(LevelAsset.CAR) to
                EstateTradeRejectionReason.ASSET_ABSENT,
            EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1_000.0) to
                EstateTradeRejectionReason.STOCK_BOUNDS,
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 0.0) to
                EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
        )
        rejectedIntents.forEach { (intent, reason) ->
            assertEquals(EstateTradeResult.Rejected(reason), engine.trade(intent), "intent $intent")
            assertEquals(session, engine.state.value, "intent $intent")
            assertEquals(session.estate, engine.estate.value, "intent $intent")
        }
        assertEquals(0, random.intCalls)
        assertEquals(0, random.doubleCalls)

        val brokenBase = TestGameSessions.assembled(date = MAY_1)
        val brokenSession = brokenBase.copy(
            world = brokenBase.world.copy(
                brokenCarModels = brokenBase.world.brokenCarModels.toMutableList().also { it[4] = true },
            ),
            assetOffers = brokenBase.assetOffers.copy(
                cars = brokenBase.assetOffers.cars.map { offer ->
                    if (offer.key == AssetKeyCatalog.carKey(4)) offer.copy(brokenModel = true) else offer
                },
            ),
        )
        val brokenRandom = TradeCountingRandomSource(seed = 7)
        val brokenEngine = tradeEngine(backgroundScope, brokenSession, brokenRandom)
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL),
            brokenEngine.trade(
                EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
            ),
        )
        assertEquals(0, brokenRandom.doubleCalls)
        assertEquals(brokenSession, brokenEngine.state.value)
        assertEquals(brokenSession.estate, brokenEngine.estate.value)

        val successfulBuy = EstateTradeIntent.BuyLevelAsset(
            key = AssetKeyCatalog.houseKey(1),
            insurance = true,
        )
        assertEquals(EstateTradeResult.Accepted, engine.trade(successfulBuy))
        assertEquals(1, random.doubleCalls)
        assertEquals(0, random.intCalls)
        val reference = EstateTrade.apply(successfulBuy, session, SeededRandomSource(seed = 42)).session
        assertEquals(reference, engine.state.value)
        assertEquals(reference.estate, engine.estate.value)
    }

    // R8/R9: сделки не публикуют событий — ни принятые, ни отказные

    @Test
    fun `trade publishes no engine events for accepted and rejected intents`() = runTest {
        val session = TestGameSessions.assembled(date = MAY_1)
        val topLevel = session.copy(
            estate = session.estate.copy(
                car = session.estate.car.copy(
                    key = AssetKeyCatalog.carKey(7),
                    value = session.offerPrice(LevelAsset.CAR, 7),
                ),
            ),
        )
        val engine = tradeEngine(backgroundScope, topLevel)
        val events = collectTradeEvents(engine)

        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.0)),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(
                EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(4), insurance = true),
            ),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE)),
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.LEVEL_UNAVAILABLE),
            engine.trade(
                EstateTradeIntent.BuyLevelAsset(key = "car.unknown", insurance = false),
            ),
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
            first.trade(
                EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(4), insurance = false),
            ),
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

    @Test
    fun `month closed payload carries estate at closing moment after trades in the month`() = runTest {
        val session = TestGameSessions.assembled(date = APRIL_30)
        val engine = tradeEngine(backgroundScope, session, SeededRandomSource(seed = 42))
        val events = mutableListOf<GameEvent>()
        val statesAtEvents = mutableListOf<GameSession>()
        val estatesAtEvents = mutableListOf<Estate>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                events += event
                statesAtEvents += engine.state.value
                estatesAtEvents += engine.estate.value
            }
        }
        runCurrent()

        val buyIntent = EstateTradeIntent.BuyLevelAsset(
            key = AssetKeyCatalog.houseKey(4),
            insurance = true,
        )
        val sellIntent = EstateTradeIntent.SellLevelAsset(LevelAsset.CAR)
        assertEquals(EstateTradeResult.Accepted, engine.trade(buyIntent))
        assertEquals(EstateTradeResult.Accepted, engine.trade(sellIntent))
        engine.advance(3_000)
        runCurrent()

        // Эталон: тот же seed, единый поток случайности продолжается от покупки в месячный расчёт.
        val referenceRandom = SeededRandomSource(seed = 42)
        val afterBuy = EstateTrade.apply(buyIntent, session, referenceRandom).session
        val afterSell = EstateTrade.apply(sellIntent, afterBuy, referenceRandom).session
        val expectedClose = MonthClose.close(afterSell, APRIL_30, MAY_1, referenceRandom)

        assertEquals(listOf<GameEvent>(expectedClose.event), events)
        val event = events.single() as MonthClosed
        assertEquals(expectedClose.session.copy(date = MAY_1), engine.state.value)
        assertEquals(event.estate, engine.state.value.estate)
        assertEquals(event.estate, engine.estate.value)
        assertEquals(event.estate, statesAtEvents.single().estate)
        assertEquals(event.estate, estatesAtEvents.single())
        assertEquals(AssetKeyCatalog.houseKey(4), event.estate.house.key)
        assertEquals(afterSell.estate.house.value, event.estate.house.value)
        assertTrue(event.estate.house.insurance.insured)
        assertEquals(null, event.estate.car.key)
        assertEquals(MoneyMath.of(0), event.estate.car.value)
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
            engine.trade(
                EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(4), insurance = false),
            ),
        )
        assertEquals(engine.state.value.estate, engine.estate.value)

        val received = mutableListOf<Estate>()
        backgroundScope.launch { engine.estate.collect { estate -> received += estate } }
        runCurrent()

        assertEquals(listOf(engine.state.value.estate), received)
        assertEquals(AssetKeyCatalog.houseKey(4), received.single().house.key)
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

    // add-estate-market: конкурентные advance и покупка со страховкой / продажа уровня

    @Test
    fun `concurrent advance and insured level trades never expose partially applied state`() {
        val base = TestGameSessions.assembled(date = MAY_1)
        val initialEstate = base.estate.copy(
            car = base.estate.car.copy(
                key = AssetKeyCatalog.carKey(3),
                value = base.offerPrice(LevelAsset.CAR, 3),
            ),
            house = base.estate.house.copy(
                key = AssetKeyCatalog.houseKey(3),
                value = base.offerPrice(LevelAsset.HOUSE, 3),
            ),
        )
        val session = base.copy(estate = initialEstate)
        val housePrice = base.offerPrice(LevelAsset.HOUSE, 1)
        val initialCapital = MoneyMath.normalize(session.player.balance + initialEstate.house.value)
        val buyAttempts = 50
        val sellAttempts = 50
        val buyThreads = 2
        val buysPerThread = buyAttempts / buyThreads
        val advanceThreads = 2
        val advancesPerThread = 5

        // Каждая успешная покупка со страховкой уменьшает капитал (баланс + стоимость дома)
        // ровно на премию, продажа и отказ капитал не меняют. Поэтому капитал любого
        // опубликованного снимка обязан совпадать с одной из префиксных сумм премий;
        // частично применённая покупка (уровень без страховки или без списания) выпадет.
        val referenceRandom = SeededRandomSource(seed = 42)
        val capitalByBuyCount = buildList {
            var capital = initialCapital
            add(capital)
            repeat(buyAttempts) {
                val roll = referenceRandom.nextDouble()
                val exactPremium = housePrice
                    .divide(BigDecimal.valueOf(4L))
                    .multiply(BigDecimal.valueOf(roll))
                    .add(housePrice.divide(BigDecimal.TEN))
                capital = MoneyMath.normalize(capital.subtract(MoneyMath.normalize(exactPremium)))
                add(capital)
            }
        }

        fun assertLevelTradeInvariant(snapshot: GameSession) {
            val estate = snapshot.estate
            val carKey = estate.car.key
            if (carKey == null) {
                assertEquals(0, estate.car.value.compareTo(BigDecimal.ZERO), "absent car must have zero value")
            } else {
                assertEquals(
                    0,
                    estate.car.value.compareTo(
                        session.offerPrice(LevelAsset.CAR, AssetKeyCatalog.carLevel(carKey)),
                    ),
                    "car value must match its key price",
                )
            }
            val houseKey = estate.house.key
            if (houseKey == null) {
                assertEquals(0, estate.house.value.compareTo(BigDecimal.ZERO), "absent house must have zero value")
            } else {
                assertEquals(
                    0,
                    estate.house.value.compareTo(
                        session.offerPrice(LevelAsset.HOUSE, AssetKeyCatalog.houseLevel(houseKey)),
                    ),
                    "house value must match its key price",
                )
            }
            if (houseKey == AssetKeyCatalog.houseKey(1)) {
                assertTrue(
                    estate.house.insurance.insured,
                    "insured purchase must publish the insurance flag in the same snapshot",
                )
                assertTrue(
                    estate.house.insurance.coveragePercent in 80..104,
                    "insured coverage percent must be in 80..104",
                )
            } else if (estate.house.insurance.insured) {
                assertTrue(
                    estate.house.insurance.coveragePercent in 80..104,
                    "insured coverage percent must be in 80..104",
                )
            } else {
                assertEquals(75, estate.house.insurance.coveragePercent, "uninsured coverage stays initial")
            }
            val capital = MoneyMath.normalize(snapshot.player.balance + estate.house.value)
            assertTrue(
                capitalByBuyCount.any { expected -> capital.compareTo(expected) == 0 },
                "capital $capital matches no whole number of applied insured purchases",
            )
        }

        val engineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val collectorScope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        try {
            val engine = tradeEngine(engineScope, session, SeededRandomSource(seed = 42))
            val failures = ConcurrentLinkedQueue<Throwable>()
            val observations = AtomicInteger()
            val firstObservation = CountDownLatch(1)
            val collected = Collections.synchronizedList(mutableListOf<GameSession>())

            collectorScope.launch {
                engine.state.collect { snapshot ->
                    try {
                        assertLevelTradeInvariant(snapshot)
                        collected += snapshot
                    } catch (t: Throwable) {
                        failures += t
                    }
                }
            }

            val stop = AtomicBoolean(false)
            val sampler = thread(isDaemon = true, name = "estate-level-trade-sampler") {
                while (!stop.get()) {
                    try {
                        synchronized(engine) {
                            val snapshot = engine.state.value
                            val estate = engine.estate.value
                            assertEquals(snapshot.estate, estate, "estate flow diverged from the snapshot estate")
                            assertLevelTradeInvariant(snapshot)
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
            val rejectedSells = AtomicInteger()
            try {
                assertTrue(firstObservation.await(2, TimeUnit.SECONDS), "sampler did not observe a state")
                val producers = buildList<Thread> {
                    repeat(buyThreads) { index ->
                        add(
                            tradeProducer("estate-level-buy-$index", failures) {
                                repeat(buysPerThread) {
                                    val result = engine.trade(
                                        EstateTradeIntent.BuyLevelAsset(
                                            key = AssetKeyCatalog.houseKey(1),
                                            insurance = true,
                                        ),
                                    )
                                    if (result == EstateTradeResult.Accepted) {
                                        acceptedBuys.incrementAndGet()
                                    } else {
                                        failures += AssertionError("insured house buy must be accepted, was $result")
                                    }
                                }
                            },
                        )
                    }
                    add(
                        tradeProducer("estate-level-sell", failures) {
                            repeat(sellAttempts) {
                                when (val result = engine.trade(EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE))) {
                                    EstateTradeResult.Accepted -> acceptedSells.incrementAndGet()
                                    is EstateTradeResult.Rejected ->
                                        if (result.reason == EstateTradeRejectionReason.ASSET_ABSENT) {
                                            rejectedSells.incrementAndGet()
                                        } else {
                                            failures += AssertionError("house sale rejected unexpectedly: $result")
                                        }
                                }
                            }
                        },
                    )
                    repeat(advanceThreads) { index ->
                        add(
                            tradeProducer("estate-level-advance-$index", failures) {
                                repeat(advancesPerThread) { engine.advance(3_000) }
                            },
                        )
                    }
                }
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
                Thread.getAllStackTraces().keys.none { candidate -> candidate.name == "estate-level-trade-sampler" },
                "sampler thread is still alive after the test",
            )
            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
            assertTrue(observations.get() > 0, "sampler did not observe a single state")
            assertTrue(collected.isNotEmpty(), "no snapshots were published")

            val final = engine.state.value
            assertEquals(MAY_1.plusDays(10), final.date)
            assertEquals(buyAttempts, acceptedBuys.get())
            assertEquals(sellAttempts, acceptedSells.get() + rejectedSells.get())
            assertTrue(acceptedSells.get() > 0, "no house sale was accepted")
            assertEquals(final.estate, engine.estate.value)
            assertLevelTradeInvariant(final)
            val finalCapital = MoneyMath.normalize(final.player.balance + final.estate.house.value)
            assertEquals(
                0,
                finalCapital.compareTo(capitalByBuyCount[acceptedBuys.get()]),
                "final capital $finalCapital must equal initial capital minus premiums of accepted buys",
            )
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
