package net.averkhoglyad.commersant.core.application.month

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
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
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
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Подставной тикер: закрытие месяца в тестах идёт прямым вызовом [GameEngine.advance]. */
private class MonthTradeTickerStub : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

/**
 * Источник случайности закрытия месяца с фиксированным сидом, журналирующий фактические
 * обращения: два прогона на одном сиде сравниваются по последовательности розыгрышей.
 */
private class MonthTradeRecordingRandomSource(seed: Long) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    /** Журнал обращений в порядке вызова: `int(from,until)` и `double`. */
    val calls = mutableListOf<String>()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        calls += "int($fromInclusive,$untilExclusive)"
        return delegate.nextInt(fromInclusive, untilExclusive)
    }

    override fun nextDouble(): Double {
        calls += "double"
        return delegate.nextDouble()
    }
}

private val APRIL_30 = LocalDate.of(1999, 4, 30)
private val MAY_1 = LocalDate.of(1999, 5, 1)

private fun monthTradeEngine(
    scope: CoroutineScope,
    session: GameSession,
    random: RandomSource = SeededRandomSource(seed = 42),
) = GameEngine(scope = scope, session = session, random = random, ticker = MonthTradeTickerStub())

private fun TestScope.collectMonthTradeEvents(engine: GameEngine): MutableList<GameEvent> {
    val events = mutableListOf<GameEvent>()
    backgroundScope.launch { engine.events.collect { event -> events += event } }
    runCurrent()
    return events
}

/**
 * Payload закрытия месяца при сделках внутри месяца по дельте
 * `openspec/changes/add-estate-market/specs/game/month/spec.md`:
 * «Раздел состояния имущества в payload», сценарии «Состояние имущества в payload» и
 * «Имущество после сделок месяца» (`add-estate-market`): `MonthClosed.estate` равен
 * имуществу опубликованного снапшота, включая уровень 0 после продажи целиком и
 * страховочные поля покупки; месяц не расходует дополнительных розыгрышей.
 */
class EstateTradeMonthCloseTest {

    @Test
    fun `month closed payload carries the estate at closing time after trades`() = runTest {
        val session = TestGameSessions.assembled(date = APRIL_30)
        val engine = monthTradeEngine(backgroundScope, session)

        // Покупка дома по ключу property.04 со страховкой: стоимость 4 × 2500 = 10000.00,
        // зачёт текущей стоимости дома 10000.00 и один розыгрыш страховки из общего источника.
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(
                EstateTradeIntent.BuyLevelAsset(
                    key = AssetKeyCatalog.houseKey(4),
                    insurance = true,
                ),
            ),
        )
        // Продажа авто целиком: ключ отсутствует, стоимость 0, страховка авто сохраняется.
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR)),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            engine.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 5.0)),
        )
        val estateAtClose = engine.estate.value

        val events = mutableListOf<GameEvent>()
        val snapshotsAtEvent = mutableListOf<GameSession>()
        val estatesAtEvent = mutableListOf<Estate>()
        // Коллектор на UnconfinedTestDispatcher возобновляется синхронно внутри tryEmit:
        // снапшот и поток имущества читаются в момент публикации события, а не после него.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                events += event
                snapshotsAtEvent += engine.state.value
                estatesAtEvent += engine.estate.value
            }
        }
        runCurrent()

        engine.advance(3_000)
        runCurrent()

        assertEquals(MAY_1, engine.state.value.date)
        assertEquals(1, events.size)
        val event = events.single() as MonthClosed
        assertEquals(event.estate, estateAtClose)
        assertEquals(event.estate, engine.state.value.estate)
        assertEquals(event.estate, engine.estate.value)
        assertEquals(event.estate, snapshotsAtEvent.single().estate)
        assertEquals(event.estate, estatesAtEvent.single())

        // Отсутствие ключа после продажи целиком и страховочные поля присутствуют в payload.
        assertEquals(205.0, event.estate.oil)
        assertEquals(75.0, event.estate.land)
        assertEquals(
            OwnedAsset(
                key = null,
                value = MoneyMath.of(0),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
            event.estate.car,
        )
        assertEquals(MoneyMath.MONEY_SCALE, event.estate.car.value.scale())
        assertEquals(AssetKeyCatalog.houseKey(4), event.estate.house.key)
        assertEquals(
            session.assetOffers.houses.single { offer -> offer.key == AssetKeyCatalog.houseKey(4) }.price,
            event.estate.house.value,
        )
        assertTrue(event.estate.house.insurance.insured)
        assertTrue(event.estate.house.insurance.coveragePercent in 80..104)
        assertTrue(
            event.estate.house.insurance.coveragePercent != session.estate.house.insurance.coveragePercent,
        )

        // Событие опубликовано после снапшота: в обработчике уже видны эффекты закрытия.
        assertEquals(engine.state.value, snapshotsAtEvent.single())
        assertEquals(engine.state.value.estate, estatesAtEvent.single())
        assertEquals(MAY_1, snapshotsAtEvent.single().date)
    }

    @Test
    fun `fixed seed month close is equal with and without trades and spends no extra draws`() = runTest {
        val firstRandom = MonthTradeRecordingRandomSource(seed = 42)
        val secondRandom = MonthTradeRecordingRandomSource(seed = 42)
        val originalSession = TestGameSessions.assembled(date = APRIL_30)
        val first = monthTradeEngine(backgroundScope, originalSession, firstRandom)
        val second = monthTradeEngine(backgroundScope, originalSession, secondRandom)
        val firstEvents = collectMonthTradeEvents(first)
        val secondEvents = collectMonthTradeEvents(second)

        val drawsBeforeTrades = firstRandom.calls.size
        assertEquals(
            EstateTradeResult.Accepted,
            first.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 10.0)),
        )
        assertEquals(
            EstateTradeResult.Accepted,
            first.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 10.0)),
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS),
            first.trade(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 10_000.0)),
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.STOCK_BOUNDS),
            first.trade(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1_000.0)),
        )
        assertEquals(
            drawsBeforeTrades,
            firstRandom.calls.size,
            "trades must not spend random draws of the party",
        )

        first.advance(3_000)
        second.advance(3_000)
        runCurrent()

        assertEquals(MAY_1, first.state.value.date)
        assertEquals(MAY_1, second.state.value.date)
        assertEquals(1, firstEvents.size)
        assertEquals(1, secondEvents.size)
        val firstClosed = firstEvents.single() as MonthClosed
        val secondClosed = secondEvents.single() as MonthClosed
        assertEquals(secondClosed.closedMonth, firstClosed.closedMonth)
        assertEquals(secondClosed.taxes, firstClosed.taxes)
        assertEquals(secondClosed.priceUpdates, firstClosed.priceUpdates)
        assertEquals(secondClosed.bankUpdate, firstClosed.bankUpdate)
        assertEquals(secondClosed.payoutReport, firstClosed.payoutReport)
        assertEquals(second.state.value.world, first.state.value.world)

        // Сделки месяца отражены в payload: запасы изменены, остальное имущество прежнее.
        assertEquals(first.state.value.estate, firstClosed.estate)
        assertEquals(210.0, firstClosed.estate.oil)
        assertEquals(65.0, firstClosed.estate.land)
        assertEquals(originalSession.estate.car.key, firstClosed.estate.car.key)
        assertEquals(originalSession.estate.house.key, firstClosed.estate.house.key)
        assertEquals(second.state.value.estate, secondClosed.estate)
        assertEquals(originalSession.estate, secondClosed.estate)

        // Торговые интенты не смещают последовательность розыгрышей единого потока:
        // журналы обращений двух прогонов совпадают, число розыгрышей закрытия прежнее.
        assertEquals(secondRandom.calls, firstRandom.calls)
        assertEquals(secondRandom.calls.size, firstRandom.calls.size)
    }
}
