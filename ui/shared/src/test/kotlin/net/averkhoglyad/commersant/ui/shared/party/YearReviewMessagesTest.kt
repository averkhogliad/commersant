package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Сцены годового обзора цен в единой очереди модальных сообщений партии
 * (`game/year-review`: «Две сцены годовых графиков при закрытии года», «Данные
 * графика из снимка партии», «Пауза во время графиков», «Устойчивость к потере
 * события», «Тексты сцен годовых графиков из канонического контент-слоя»;
 * `game/year-messages`: «Порядок с месячными сообщениями», «Пауза вокруг
 * поздравления»).
 *
 * Сцена графика — форма сообщения с заголовком актива и точками среза истории цен
 * из снимка: последние до 12 записей рядов, как у окна биржи; подпись месяца —
 * индекс записи (1..k); значения не вычисляются в UI.
 */
class YearReviewMessagesTest {

    @Test
    fun `year closed enqueues oil chart then land chart then greeting in that order`() {
        harnessWithHistories(oilYear(), landYear()).use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            harness.emitEvent(YearClosed(closedYear = 1999))

            val seen = mutableListOf<PartyMessage>()
            while (true) {
                val current = component.message.value ?: break
                seen += current
                component.confirmCurrentMessage()
            }

            assertEquals(3, seen.size, "exactly two chart scenes and the greeting")
            assertEquals(
                listOf(ExchangeMessages.ROW_OIL, ExchangeMessages.ROW_LAND),
                seen.mapNotNull { message -> message.yearChart?.label },
                "charts go oil then land",
            )
            assertEquals(2, seen.count { message -> message.yearChart != null }, "exactly two chart scenes")
            assertEquals(1, seen.count { message -> message.yearGreeting != null }, "exactly one greeting")
            assertNull(seen[0].yearGreeting, "the oil chart is not the greeting")
            assertNull(seen[1].yearGreeting, "the land chart is not the greeting")
            assertNotNull(seen[2].yearGreeting, "the greeting follows the charts")
            assertNull(seen[2].yearChart, "the greeting is not a chart")
            assertNull(component.message.value, "confirming the greeting empties the queue")
            assertSame(snapshot, component.state.value, "year closed does not change the snapshot")
        }
    }

    @Test
    fun `full year charts show twelve points and the last point equals the current price`() {
        val oil = oilYear()
        val land = landYear()
        harnessWithHistories(oil, land).use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            harness.emitEvent(YearClosed(closedYear = 1999))

            val oilChart = assertNotNull(component.message.value?.yearChart)
            component.confirmCurrentMessage()
            val landChart = assertNotNull(component.message.value?.yearChart)

            assertEquals(12, oilChart.points.size, "a full year gives twelve oil points")
            assertEquals(12, landChart.points.size, "a full year gives twelve land points")
            assertEquals(oil, oilChart.points, "oil points are the snapshot history values")
            assertEquals(land, landChart.points, "land points are the snapshot history values")
            assertEquals(12, snapshot.world.oilPriceHistory.size)
            assertEquals(12, snapshot.world.landPriceHistory.size)
            assertEquals(
                snapshot.world.globalOilPrice,
                oilChart.points.last(),
                "the last oil point equals the current price",
            )
            assertEquals(
                snapshot.world.landPrice,
                landChart.points.last(),
                "the last land point equals the current price",
            )
        }
    }

    @Test
    fun `chart slice takes at most the last twelve records and keeps short histories whole`() {
        val oil15 = (1..15).map { index -> BigDecimal("${20 + index}.00") }
        val land15 = (1..15).map { index -> BigDecimal("${200 + index}.00") }
        harnessWithHistories(oil15, land15).use { harness ->
            val component = harness.component
            harness.emitEvent(YearClosed(closedYear = 1999))

            val oilChart = assertNotNull(component.message.value?.yearChart)
            component.confirmCurrentMessage()
            val landChart = assertNotNull(component.message.value?.yearChart)

            assertEquals(12, oilChart.points.size, "the oil slice is capped at twelve records")
            assertEquals(12, landChart.points.size, "the land slice is capped at twelve records")
            assertEquals(oil15.takeLast(12), oilChart.points)
            assertEquals(land15.takeLast(12), landChart.points)
            assertEquals(BigDecimal("35.00"), oilChart.points.last(), "the last point is the current oil price")
            assertEquals(BigDecimal("215.00"), landChart.points.last(), "the last point is the current land price")
        }

        val oil3 = listOf(BigDecimal("25.00"), BigDecimal("27.00"), BigDecimal("29.00"))
        val land3 = listOf(BigDecimal("240.00"), BigDecimal("245.00"), BigDecimal("250.00"))
        harnessWithHistories(oil3, land3).use { harness ->
            val component = harness.component
            harness.emitEvent(YearClosed(closedYear = 1999))

            val oilChart = assertNotNull(component.message.value?.yearChart)
            component.confirmCurrentMessage()
            val landChart = assertNotNull(component.message.value?.yearChart)

            assertEquals(oil3, oilChart.points, "a short oil history keeps all available records")
            assertEquals(land3, landChart.points, "a short land history keeps all available records")
        }
    }

    @Test
    fun `chart slice equals the exchange window slice and month labels are record indices`() {
        val oil = oilYear()
        val land = landYear()
        harnessWithHistories(oil, land).use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            harness.emitEvent(YearClosed(closedYear = 1999))
            val oilChart = assertNotNull(component.message.value?.yearChart)
            component.confirmCurrentMessage()
            val landChart = assertNotNull(component.message.value?.yearChart)
            component.confirmCurrentMessage()
            assertNotNull(component.message.value?.yearGreeting)
            component.confirmCurrentMessage()
            assertNull(component.message.value)

            component.openExchangePanel()
            val exchange = assertNotNull(component.exchangePanel.value)

            assertEquals(
                exchange.oilHistory.records.map { record -> record.price },
                oilChart.points.map { point -> PartyMoneyFormat.formatGrobels(point) },
                "oil chart values equal the exchange window rows",
            )
            assertEquals(
                exchange.landHistory.records.map { record -> record.price },
                landChart.points.map { point -> PartyMoneyFormat.formatGrobels(point) },
                "land chart values equal the exchange window rows",
            )
            assertEquals(
                snapshot.world.oilPriceHistory.takeLast(12),
                oilChart.points,
                "oil chart slice equals the snapshot slice",
            )
            assertEquals(
                snapshot.world.landPriceHistory.takeLast(12),
                landChart.points,
                "land chart slice equals the snapshot slice",
            )
            assertEquals(
                exchange.oilHistory.records.map { record -> record.month },
                oilChart.points.indices.map { index -> ExchangeMessages.monthLabel(index + 1) },
                "oil month labels are the record indices 1..k",
            )
            assertEquals(
                exchange.landHistory.records.map { record -> record.month },
                landChart.points.indices.map { index -> ExchangeMessages.monthLabel(index + 1) },
                "land month labels are the record indices 1..k",
            )
            assertEquals(
                (1..12).map { index -> index.toString() },
                oilChart.points.indices.map { index -> ExchangeMessages.monthLabel(index + 1) },
            )
            assertEquals(
                (1..12).map { index -> index.toString() },
                landChart.points.indices.map { index -> ExchangeMessages.monthLabel(index + 1) },
            )
        }
    }

    @Test
    fun `chart labels are the verbatim canonical exchange row labels without a year number`() {
        harnessWithHistories(oilYear(), landYear()).use { harness ->
            val component = harness.component
            harness.emitEvent(YearClosed(closedYear = 1999))

            val oilChart = assertNotNull(component.message.value?.yearChart)
            component.confirmCurrentMessage()
            val landChart = assertNotNull(component.message.value?.yearChart)

            assertEquals("Нефть", oilChart.label, "the oil title is the canonical exchange row label")
            assertEquals("Земля", landChart.label, "the land title is the canonical exchange row label")
            assertEquals(ExchangeMessages.ROW_OIL, oilChart.label)
            assertEquals(ExchangeMessages.ROW_LAND, landChart.label)
            listOf(oilChart, landChart).forEach { chart ->
                assertFalse(
                    chart.label.any { char -> char.isDigit() },
                    "chart label must not contain a year or another number: ${chart.label}",
                )
                assertFalse(
                    chart.label.contains("1999"),
                    "chart label must not contain the closing year: ${chart.label}",
                )
            }
        }
    }

    @Test
    fun `pause opens before the first scene and stays continuous through charts and greeting`() {
        val ticker = PartyTestTicker()
        harnessWithHistories(oilYear(), landYear(), ticker).use { harness ->
            val component = harness.component
            val messagesAtPause = mutableListOf<PartyMessage?>()
            val messagesAtResume = mutableListOf<PartyMessage?>()
            ticker.onPause = { messagesAtPause += component.message.value }
            ticker.onResume = { messagesAtResume += component.message.value }

            harness.emitEvent(monthClosed(component.state.value))
            harness.emitEvent(YearClosed(closedYear = 1999))

            assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the whole transition pauses the ticker once")
            assertNull(messagesAtPause.single(), "pause() precedes the monthly report")

            assertNotNull(component.message.value?.payoutReport, "the monthly report opens first")
            component.confirmCurrentMessage()

            assertNotNull(component.message.value?.yearChart, "the oil chart follows the report")
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the oil chart keeps the interval")
            assertTrue(component.paused.value, "time is paused while the oil chart is open")
            component.confirmCurrentMessage()

            assertNotNull(component.message.value?.yearChart, "the land chart follows the oil chart")
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the land chart keeps the interval")
            assertTrue(component.paused.value, "time is paused while the land chart is open")
            component.confirmCurrentMessage()

            assertNotNull(component.message.value?.yearGreeting, "the greeting follows the land chart")
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the greeting keeps the interval")
            assertTrue(component.paused.value, "time is paused while the greeting is open")
            component.confirmCurrentMessage()

            assertNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
            assertNull(messagesAtResume.single(), "resume() follows the greeting")
            assertFalse(component.paused.value, "time resumes after the greeting")
        }
    }

    @Test
    fun `manual pause before the year scenes is restored after the greeting`() {
        val ticker = PartyTestTicker()
        harnessWithHistories(oilYear(), landYear(), ticker).use { harness ->
            val component = harness.component
            ticker.pause()
            harness.emitEvent(YearClosed(closedYear = 1999))

            assertNotNull(component.message.value?.yearChart, "the oil chart opens first")
            assertTrue(component.paused.value)
            component.confirmCurrentMessage()

            assertNotNull(component.message.value?.yearChart, "the land chart opens second")
            assertTrue(component.paused.value)
            component.confirmCurrentMessage()

            assertNotNull(component.message.value?.yearGreeting, "the greeting opens last")
            assertTrue(component.paused.value)
            component.confirmCurrentMessage()

            assertNull(component.message.value)
            assertTrue(
                ticker.calls.none { call -> call == TickerCall.RESUME },
                "no confirmation may cancel the manual pause",
            )
            assertTrue(component.paused.value, "the manual pause survives closing the greeting")
        }
    }

    @Test
    fun `lost year closed opens no charts and no pause and the next year works`() {
        val ticker = PartyTestTicker()
        harnessWithHistories(oilYear(), landYear(), ticker).use { harness ->
            val component = harness.component

            // YearClosed за пропущенный год не доставлен: сцен графиков и паузы нет.
            assertNull(component.message.value)
            assertEquals(emptyList(), ticker.calls)
            assertFalse(component.paused.value, "time continues without a lost year event")

            harness.emitEvent(monthClosed(component.state.value))
            assertNotNull(component.message.value?.payoutReport, "the month report still works")
            component.confirmCurrentMessage()

            assertNull(component.message.value, "no chart scenes appear without YearClosed")
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
            assertFalse(component.paused.value)

            harness.emitEvent(YearClosed(closedYear = 2000))

            assertNotNull(component.message.value?.yearChart, "the next year charts work normally")
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE), ticker.calls)
            assertTrue(component.paused.value)
            component.confirmCurrentMessage()
            assertNotNull(component.message.value?.yearChart, "land chart follows the oil chart")
            component.confirmCurrentMessage()
            assertNotNull(component.message.value?.yearGreeting, "greeting follows the land chart")
            component.confirmCurrentMessage()

            assertNull(component.message.value)
            assertEquals(TickerCall.RESUME, ticker.calls.last())
            assertFalse(component.paused.value)
        }
    }

    private fun oilYear(): List<BigDecimal> = (1..12).map { month -> BigDecimal("${30 + month}.00") }

    private fun landYear(): List<BigDecimal> = (1..12).map { month -> BigDecimal("${250 + month}.00") }

    private fun harnessWithHistories(
        oilHistory: List<BigDecimal>,
        landHistory: List<BigDecimal>,
        ticker: PartyTestTicker = PartyTestTicker(),
    ): PartyTestHarness =
        PartyTestHarness(
            engineFactory = { scope -> engineWithHistories(scope, oilHistory, landHistory) },
            ticker = ticker,
        )

    private fun engineWithHistories(
        scope: CoroutineScope,
        oilHistory: List<BigDecimal>,
        landHistory: List<BigDecimal>,
    ): GameEngine {
        val base = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))
        val session = base.copy(
            date = LocalDate.of(2000, 12, 31),
            world = base.world.copy(
                globalOilPrice = oilHistory.last(),
                landPrice = landHistory.last(),
                oilPriceHistory = oilHistory,
                landPriceHistory = landHistory,
            ),
        )
        return GameEngine(
            scope = scope,
            session = session,
            random = SeededRandomSource(seed = 42),
            ticker = PartyTestTicker(),
        )
    }

    private fun monthClosed(session: GameSession): MonthClosed =
        MonthClosed(
            closedMonth = YearMonth.of(1999, 12),
            estate = session.estate,
            taxes = emptyList(),
            bankUpdate = BankUpdate(
                deposits = MoneyDelta(previous = BigDecimal.ZERO, current = BigDecimal.ZERO),
                loans = MoneyDelta(previous = BigDecimal.ZERO, current = BigDecimal.ZERO),
            ),
            priceUpdates = emptyList(),
            payoutReport = PayoutReport(
                items = listOf(
                    PayoutItem(
                        kind = PayoutKind.INCOME_TAX,
                        amount = BigDecimal("-10.00"),
                        direction = PayoutDirection.WRITE_OFF,
                    ),
                ),
                total = BigDecimal("-10.00"),
            ),
        )
}
