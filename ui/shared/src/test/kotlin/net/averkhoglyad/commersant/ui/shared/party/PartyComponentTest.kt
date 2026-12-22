package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.core.domain.event.TaxCharge
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.BankMessages
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import net.averkhoglyad.commersant.ui.shared.content.YearGreeting
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.YearMonth
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PartyComponentTest {

    @Test
    fun `starts without a message and keeps the snapshot`() {
        val events = eventFlow()
        val component = createComponent(events)
        val snapshot = component.state.value

        assertNull(component.message.value)
        assertSame(snapshot, component.state.value)
    }

    @Test
    fun `receives month closed right after construction`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))

        val report = assertNotNull(component.message.value?.payoutReport)
        assertEquals(MonthMessages.REPORT_TITLE, report.title)
        assertEquals(listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")), report.items)
    }

    @Test
    fun `shows one report with items in payload order and clears after one confirmation`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(
            monthClosed(
                TaxKind.LAND to "100.00",
                TaxKind.INCOME to "200.00",
                TaxKind.HOUSE to "300.00",
            ),
        )

        val report = assertNotNull(component.message.value?.payoutReport)
        assertEquals(MonthMessages.REPORT_TITLE, report.title)
        assertEquals(
            listOf(
                reportLine(MonthMessages.LAND_TITLE, "100"),
                reportLine(MonthMessages.INCOME_TAX_TITLE, "200"),
                reportLine(MonthMessages.HOUSE_TITLE, "300"),
            ),
            report.items,
        )
        assertEquals(reportLine(MonthMessages.TOTAL_TITLE, "600"), report.total)

        component.confirmCurrentMessage()

        assertNull(component.message.value, "one confirmation closes the whole report")
    }

    @Test
    fun `report item uses the canonical house label and a whole signed amount`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "200.00"))

        val report = assertNotNull(component.message.value?.payoutReport)
        assertEquals(listOf(reportLine(MonthMessages.HOUSE_TITLE, "200")), report.items)
        assertEquals(reportLine(MonthMessages.TOTAL_TITLE, "200"), report.total)
    }

    @Test
    fun `report message carries its text in the report form only`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "200.00"))

        val message = assertNotNull(component.message.value)
        assertNull(message.title)
        assertEquals("", message.line)
        assertEquals(listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "200")), message.payoutReport?.items)
    }

    @Test
    fun `empty report shows nothing even when taxes are present`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(PayoutReport(), TaxKind.INCOME to "10.00"))

        assertNull(component.message.value, "the component shows only the payload report")
    }

    @Test
    fun `report with only zero rounded lines shows nothing and does not pause`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(
            monthClosed(
                PayoutReport(
                    items = listOf(
                        PayoutItem(
                            kind = PayoutKind.INCOME_TAX,
                            amount = BigDecimal("-0.49"),
                            direction = PayoutDirection.WRITE_OFF,
                        ),
                    ),
                    total = MoneyMath.of(0),
                ),
            ),
        )

        assertNull(component.message.value, "zero rounded lines must not open a report")
        assertEquals(emptyList(), ticker.calls, "a fully zero report must not pause the ticker")
        assertFalse(component.paused.value)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the next month report works")
        assertNotNull(component.message.value?.payoutReport)
    }

    @Test
    fun `bank update payout and repayment fields never become report lines`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(
            monthClosed(TaxKind.INCOME to "10.00").copy(
                bankUpdate = BankUpdate(
                    deposits = MoneyDelta(
                        previous = BigDecimal("2400.00"),
                        current = BigDecimal("400.00"),
                    ),
                    loans = MoneyDelta(
                        previous = BigDecimal("5000.00"),
                        current = BigDecimal("2000.00"),
                    ),
                    depositPayout = BigDecimal("2000.00"),
                    loanRepayment = BigDecimal("3000.00"),
                ),
            ),
        )

        val report = assertNotNull(component.message.value?.payoutReport)
        assertEquals(listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")), report.items)
        assertFalse(report.items.any { row -> row.label == MonthMessages.DEPOSIT_PAYOUT_TITLE })
        assertFalse(report.items.any { row -> row.label == MonthMessages.LOAN_REPAYMENT_TITLE })
    }

    @Test
    fun `year closed alone creates two charts then a single greeting from the content-layer banner`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(YearClosed(closedYear = 1999))

        assertNotNull(component.message.value?.yearChart, "the oil chart opens first")
        component.confirmCurrentMessage()

        assertNotNull(component.message.value?.yearChart, "the land chart opens second")
        component.confirmCurrentMessage()

        val greeting = assertNotNull(component.message.value)
        assertNull(greeting.title)
        assertEquals(YearGreeting.BANNER_PREFIX, greeting.yearGreeting?.prefix)
        assertEquals(YearGreeting.BANNER_SUFFIX, greeting.yearGreeting?.suffix)

        component.confirmCurrentMessage()

        assertNull(component.message.value)
    }

    @Test
    fun `greeting has no money line, charges or year number`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(YearClosed(closedYear = 1999))
        repeat(2) { component.confirmCurrentMessage() }

        val greeting = assertNotNull(component.message.value)
        val banner = assertNotNull(greeting.yearGreeting)
        val text = banner.prefix + banner.suffix

        assertTrue(greeting.line.isEmpty(), "greeting must not carry a money line")
        assertFalse(text.contains("1999"), "banner must not contain the year number")
        assertFalse(text.contains(MonthMessages.CHARGE_PREFIX), "banner must not contain a charge prefix")
    }

    @Test
    fun `repeated year closed adds two more charts and another greeting to the same queue`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(YearClosed(closedYear = 1999))
        events.emitEvent(YearClosed(closedYear = 2000))

        assertNotNull(component.message.value?.yearChart, "oil chart of the first year")

        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearChart, "land chart of the first year")

        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearGreeting, "greeting of the first year")

        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearChart, "oil chart of the second year")

        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearChart, "land chart of the second year")

        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearGreeting, "greeting of the second year")

        component.confirmCurrentMessage()

        assertNull(component.message.value)
    }

    @Test
    fun `december transition shows one report then the charts and then the greeting`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(
            monthClosed(
                TaxKind.LAND to "100.00",
                TaxKind.INCOME to "200.00",
                TaxKind.HOUSE to "300.00",
            ),
        )
        events.emitEvent(YearClosed(closedYear = 1999))

        val report = assertNotNull(component.message.value?.payoutReport)
        assertEquals(
            listOf(
                reportLine(MonthMessages.LAND_TITLE, "100"),
                reportLine(MonthMessages.INCOME_TAX_TITLE, "200"),
                reportLine(MonthMessages.HOUSE_TITLE, "300"),
            ),
            report.items,
        )

        component.confirmCurrentMessage()

        assertNotNull(
            component.message.value?.yearChart,
            "confirming the report opens the oil chart",
        )

        component.confirmCurrentMessage()

        assertNotNull(
            component.message.value?.yearChart,
            "confirming the oil chart opens the land chart",
        )

        component.confirmCurrentMessage()

        assertNotNull(
            component.message.value?.yearGreeting,
            "confirming the land chart opens the greeting",
        )

        component.confirmCurrentMessage()

        assertNull(component.message.value)
    }

    @Test
    fun `greeting appears even when december charges are empty`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed())
        events.emitEvent(YearClosed(closedYear = 1999))

        assertNotNull(component.message.value?.yearChart, "the oil chart opens first")
        repeat(2) { component.confirmCurrentMessage() }
        assertNotNull(component.message.value?.yearGreeting)
    }

    @Test
    fun `year closed does not change the party snapshot`() {
        val events = eventFlow()
        val component = createComponent(events)
        val snapshot = component.state.value

        events.emitEvent(YearClosed(closedYear = 1999))

        assertSame(snapshot, component.state.value)
    }

    @Test
    fun `second month report is appended behind the open one`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertEquals(
            listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")),
            component.message.value?.payoutReport?.items,
        )

        component.confirmCurrentMessage()

        assertEquals(
            listOf(reportLine(MonthMessages.HOUSE_TITLE, "20")),
            component.message.value?.payoutReport?.items,
        )

        component.confirmCurrentMessage()

        assertNull(component.message.value)
    }

    @Test
    fun `confirm without an open message is a no-op`() {
        val events = eventFlow()
        val component = createComponent(events)

        component.confirmCurrentMessage()

        assertNull(component.message.value)
    }

    @Test
    fun `event handling does not change the party snapshot`() {
        val events = eventFlow()
        val component = createComponent(events)
        val snapshot = component.state.value

        events.emitEvent(monthClosed(TaxKind.HOUSE to "200.00"))
        component.confirmCurrentMessage()

        assertSame(snapshot, component.state.value)
    }

    @Test
    fun `cancelled party scope stops event handling`() {
        val events = eventFlow()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val component = createComponent(events, scope = scope)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        assertEquals(
            listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")),
            component.message.value?.payoutReport?.items,
        )

        scope.cancel()
        component.confirmCurrentMessage()
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertNull(component.message.value)
    }

    @Test
    fun `report pauses once before it and resumes once after one confirmation`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        lateinit var component: PartyComponent
        val messagesAtPause = mutableListOf<PartyMessage?>()
        val messagesAtResume = mutableListOf<PartyMessage?>()
        ticker.onPause = { messagesAtPause += component.message.value }
        ticker.onResume = { messagesAtResume += component.message.value }
        component = createComponent(events, ticker)

        events.emitEvent(
            monthClosed(
                TaxKind.INCOME to "10.00",
                TaxKind.HOUSE to "20.00",
                TaxKind.LAND to "30.00",
            ),
        )

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertNull(messagesAtPause.single(), "pause() must precede the report")

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertNull(messagesAtResume.single(), "resume() must follow the report")
        assertNull(component.message.value)
    }

    @Test
    fun `party stays paused while any message is open`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()
        assertFalse(component.paused.value)
    }

    @Test
    fun `empty report neither pauses nor resumes and the next event works`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(monthClosed())

        assertNull(component.message.value)
        assertEquals(emptyList(), ticker.calls)
        assertFalse(component.paused.value)

        events.emitEvent(YearClosed(closedYear = 1999))

        assertNotNull(component.message.value?.yearChart, "the next event works after an empty report")
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearChart)
        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearGreeting)
        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
    }

    @Test
    fun `manual pause set before the report survives its confirmation`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        ticker.pause()
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertTrue(component.paused.value)

        component.confirmCurrentMessage()

        assertTrue(ticker.calls.none { it == TickerCall.RESUME }, "resume() must not cancel manual pause")
        assertTrue(component.paused.value)
    }

    @Test
    fun `toggle pause during the report only flips the intent`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))
        component.togglePause()

        assertTrue(component.paused.value, "ticker stays paused while a message is open")
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)

        component.confirmCurrentMessage()

        assertTrue(ticker.calls.none { it == TickerCall.RESUME }, "manual intent keeps the pause")
        assertTrue(component.paused.value)

        component.togglePause()

        assertFalse(component.paused.value, "outside messages toggle works as before")
    }

    @Test
    fun `toggle pause outside messages controls the ticker`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        component.togglePause()
        assertTrue(component.paused.value)

        component.togglePause()
        assertFalse(component.paused.value)

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
    }

    @Test
    fun `lost event leaves no pause and the next month works`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        assertNull(component.message.value)
        assertEquals(emptyList(), ticker.calls)
        assertFalse(component.paused.value)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertNotNull(component.message.value?.payoutReport, "the next month report works")
        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()

        assertEquals(TickerCall.RESUME, ticker.calls.last())
        assertFalse(component.paused.value)
    }

    @Test
    fun `december transition pauses once before the report and resumes once after the greeting`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        lateinit var component: PartyComponent
        val messagesAtPause = mutableListOf<PartyMessage?>()
        val messagesAtResume = mutableListOf<PartyMessage?>()
        ticker.onPause = { messagesAtPause += component.message.value }
        ticker.onResume = { messagesAtResume += component.message.value }
        component = createComponent(events, ticker)

        events.emitEvent(
            monthClosed(
                TaxKind.INCOME to "10.00",
                TaxKind.HOUSE to "20.00",
                TaxKind.LAND to "30.00",
            ),
        )
        events.emitEvent(YearClosed(closedYear = 1999))

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the whole transition pauses the ticker once")
        assertNull(messagesAtPause.single(), "pause() must precede the report")

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the oil chart keeps the interval")
        assertNotNull(component.message.value?.yearChart, "the oil chart follows the report")

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the land chart keeps the interval")
        assertNotNull(component.message.value?.yearChart, "the land chart follows the oil chart")

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the greeting keeps the interval")
        assertNotNull(component.message.value?.yearGreeting, "the greeting is the last message")

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertNull(messagesAtResume.single(), "resume() must follow the greeting")
        assertNull(component.message.value)
    }

    @Test
    fun `greeting without monthly charges pauses before it and resumes after confirmation`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(YearClosed(closedYear = 1999))

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)
        assertNotNull(component.message.value?.yearChart, "the oil chart opens first")

        component.confirmCurrentMessage()
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)
        assertNotNull(component.message.value?.yearChart, "the land chart keeps the pause")

        component.confirmCurrentMessage()
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)
        assertNotNull(component.message.value?.yearGreeting)

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
        assertNull(component.message.value)
    }

    @Test
    fun `manual pause before december report survives every confirmation`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        ticker.pause()
        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00", TaxKind.HOUSE to "20.00"))
        events.emitEvent(YearClosed(closedYear = 1999))

        repeat(4) { component.confirmCurrentMessage() }

        assertTrue(
            ticker.calls.none { it == TickerCall.RESUME },
            "no confirmation may cancel the manual pause",
        )
        assertTrue(component.paused.value)
        assertNull(component.message.value)
    }

    @Test
    fun `manual pause switched off inside the interval is applied only after it closes`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        component.togglePause()
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))
        val callsAtOpen = ticker.calls.toList()

        component.togglePause()

        assertEquals(callsAtOpen, ticker.calls, "toggle inside the interval must not touch the ticker")
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()

        assertEquals(TickerCall.RESUME, ticker.calls.last())
        assertEquals(
            1,
            ticker.calls.count { it == TickerCall.RESUME },
            "the switched-off intent resumes the ticker exactly once after the interval closes",
        )
        assertFalse(component.paused.value, "the switched-off intent applies after the interval closes")
    }

    /**
     * Защитная ветка [PartyComponent] «пустой список не открывает интервал» недостижима через
     * публичные события: `MonthClosed` с пустыми налогами отсекается до наполнения очереди, а
     * `YearClosed` всегда добавляет две сцены графиков и поздравление. Единственный вход — приватный
     * `appendToQueue`, поэтому кейс находит его по имени через рефлексию. Имя метода — принятая
     * цена запрета менять `ui/shared/src/main` (plan.md, «Риски»): переименование без правки
     * теста уронит кейс.
     */
    @Test
    fun `empty message list never opens the pause interval`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        component.appendToQueue(emptyList())

        assertEquals(emptyList(), ticker.calls, "an empty list must not pause the ticker")
        assertFalse(component.paused.value, "an empty list must not open the pause interval")
        assertNull(component.message.value)

        // Интервал не открыт: следующее непустое событие работает штатно.
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)
        assertEquals(
            listOf(reportLine(MonthMessages.HOUSE_TITLE, "20")),
            component.message.value?.payoutReport?.items,
        )

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
        assertNull(component.message.value)
    }

    @Test
    fun `lost year closed leaves no pause and the next greeting works`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        // YearClosed за 1999 не доставлен: событие at-most-once, время продолжается.
        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)

        events.emitEvent(YearClosed(closedYear = 2000))

        assertNotNull(component.message.value?.yearChart, "the next year charts work normally")
        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearChart)
        component.confirmCurrentMessage()
        assertNotNull(component.message.value?.yearGreeting)
        component.confirmCurrentMessage()

        assertEquals(TickerCall.RESUME, ticker.calls.last())
        assertFalse(component.paused.value)
    }

    @Test
    fun `drained queue closes the interval so the next toggle reaches the ticker`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))
        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertNull(component.message.value)

        component.togglePause()

        assertEquals(TickerCall.PAUSE, ticker.calls.last())
        assertTrue(component.paused.value)
    }

    @Test
    fun `bank panel starts closed with no operation and an empty amount`() {
        val component = createComponent(eventFlow())

        assertNull(component.bankPanel.value)

        component.selectBankOperation(BankOperationKind.LOAN)
        component.updateBankAmount("100.00")
        component.confirmBankOperation()
        component.cancelBankStep()

        assertNull(component.bankPanel.value, "intents before opening must not create the panel")

        component.openBankPanel()

        val panel = assertNotNull(component.bankPanel.value)
        assertNull(panel.operation)
        assertEquals("", panel.amount)
        assertFalse(panel.canConfirm)
    }

    @Test
    fun `bank panel intents update the operation the amount and the term`() {
        val component = createComponent(eventFlow())
        component.openBankPanel()

        component.selectBankOperation(BankOperationKind.LOAN)
        component.updateBankAmount("400")
        component.updateBankTerm(2)

        val panel = assertNotNull(component.bankPanel.value)
        assertEquals(BankOperationKind.LOAN, panel.operation)
        assertEquals("400", panel.amount)
        assertEquals(BigDecimal("400.00"), panel.parsedAmount)
        assertEquals(BigDecimal("400.00"), panel.parsedWholeAmount)
        assertEquals(2, panel.term)
        assertTrue(panel.canConfirm)

        // Дробная форма разбирается, но целостность отсекает её на подтверждении.
        val fractional = component.bankPanel.value?.copy(amount = "400,5")
        assertEquals(BigDecimal("400.50"), fractional?.parsedAmount)
        assertFalse(fractional?.canConfirm ?: true)
    }

    @Test
    fun `bank operation selection opens the step and clears the amount`() {
        val component = createComponent(eventFlow())
        component.openBankPanel()
        component.updateBankAmount("100")

        component.selectBankOperation(BankOperationKind.DEPOSIT)

        val deposit = assertNotNull(component.bankPanel.value)
        assertEquals(BankOperationKind.DEPOSIT, deposit.operation)
        assertEquals("", deposit.amount)

        component.updateBankAmount("400")
        component.selectBankOperation(BankOperationKind.LOAN)

        val loan = assertNotNull(component.bankPanel.value)
        assertEquals(BankOperationKind.LOAN, loan.operation)
        assertEquals("", loan.amount)
    }

    @Test
    fun `cancel bank step closes the step clears the amount and keeps the panel open`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)
        component.openBankPanel()
        component.cancelBankStep()

        assertEquals(
            BankPanelState(),
            component.bankPanel.value,
            "cancelling an unopened step is a no-op",
        )

        component.selectBankOperation(BankOperationKind.LOAN)
        component.updateBankAmount("300")
        val snapshot = component.state.value
        val callsAtOpen = ticker.calls.toList()

        component.cancelBankStep()

        val panel = assertNotNull(component.bankPanel.value)
        assertNull(panel.operation)
        assertEquals("", panel.amount)
        assertSame(snapshot, component.state.value)
        assertNull(component.message.value)
        assertEquals(callsAtOpen, ticker.calls)
    }

    @Test
    fun `confirmation without a selected bank operation never calls the engine`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)
        component.openBankPanel()
        component.updateBankAmount("100")
        val snapshot = component.state.value
        val callsAtOpen = ticker.calls.toList()

        component.confirmBankOperation()

        assertSame(snapshot, component.state.value)
        assertNull(component.message.value)
        assertEquals(callsAtOpen, ticker.calls)
        val panel = assertNotNull(component.bankPanel.value)
        assertNull(panel.operation, "the step must stay closed after a no-op confirmation")
        assertEquals("100", panel.amount)
    }

    @Test
    fun `amount parsing accepts dot comma and surrounding spaces without a locale`() {
        val panelState = BankPanelState(operation = BankOperationKind.DEPOSIT, term = 3)
        val accepted = listOf(
            "400" to "400.00",
            "400.5" to "400.50",
            "400,5" to "400.50",
            " 400 " to "400.00",
            "1000.00" to "1000.00",
        )

        accepted.forEach { (input, expected) ->
            val panel = panelState.copy(amount = input)
            assertEquals(BigDecimal(expected), panel.parsedAmount, "input: $input")
            // Разбор локаль-независим и принимает десятичные формы; подтверждение
            // доступно только целой положительной сумме (решение 2026-12-19).
            assertEquals(
                BigDecimal(expected).stripTrailingZeros().scale() <= 0,
                panel.parsedWholeAmount != null,
                "input: $input",
            )
            assertEquals(
                BigDecimal(expected).stripTrailingZeros().scale() <= 0,
                panel.canConfirm,
                "input: $input",
            )
        }
    }

    @Test
    fun `invalid or non-positive amounts block confirmation`() {
        val panelState = BankPanelState(operation = BankOperationKind.DEPOSIT)

        listOf("", "   ", "abc").forEach { input ->
            assertNull(panelState.copy(amount = input).parsedAmount, "input: $input")
            assertFalse(panelState.copy(amount = input).canConfirm, "input: $input")
        }

        val zero = panelState.copy(amount = "0")
        assertEquals(BigDecimal("0.00"), zero.parsedAmount)
        assertFalse(zero.canConfirm)

        val negative = panelState.copy(amount = "-5")
        assertEquals(BigDecimal("-5.00"), negative.parsedAmount)
        assertFalse(negative.canConfirm)

        val zeroAfterNormalization = panelState.copy(amount = "0.001")
        assertEquals(BigDecimal("0.00"), zeroAfterNormalization.parsedAmount)
        assertFalse(zeroAfterNormalization.canConfirm)
    }

    @Test
    fun `opening and closing the bank panel keep the party snapshot`() {
        val component = createComponent(eventFlow())
        val snapshot = component.state.value

        component.openBankPanel()
        assertSame(snapshot, component.state.value)

        component.closeBankPanel()
        assertSame(snapshot, component.state.value)
    }

    @Test
    fun `opening the bank panel pauses once and closing resumes once`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        component.openBankPanel()
        component.openBankPanel()

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)
        assertNotNull(component.bankPanel.value)

        component.closeBankPanel()
        component.closeBankPanel()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
        assertNull(component.bankPanel.value)
    }

    @Test
    fun `manual pause before opening the bank panel survives closing`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        ticker.pause()
        component.openBankPanel()
        assertNotNull(component.bankPanel.value)

        component.closeBankPanel()

        assertTrue(
            ticker.calls.none { it == TickerCall.RESUME },
            "resume() must not cancel the manual pause",
        )
        assertTrue(component.paused.value)
        assertNull(component.bankPanel.value)
    }

    @Test
    fun `toggle pause inside the bank panel only flips the intent`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        component.openBankPanel()
        val callsAtOpen = ticker.calls.toList()
        assertEquals(listOf(TickerCall.PAUSE), callsAtOpen)

        component.togglePause()

        assertEquals(callsAtOpen, ticker.calls, "toggle inside the hold must not touch the ticker")
        assertTrue(component.paused.value)

        component.closeBankPanel()

        assertEquals(callsAtOpen, ticker.calls, "the manual intent keeps the pause after closing")
        assertTrue(component.paused.value)

        component.togglePause()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
    }

    @Test
    fun `invalid amount never calls the engine and leaves the snapshot and message untouched`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)
        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.DEPOSIT)
        val snapshot = component.state.value
        val callsAtOpen = ticker.calls.toList()

        listOf("", "abc", "0.001").forEach { input ->
            component.updateBankAmount(input)
            component.confirmBankOperation()

            assertSame(snapshot, component.state.value, "input: $input")
            assertNull(component.message.value, "input: $input")
            assertEquals(callsAtOpen, ticker.calls, "input: $input")
            val panel = assertNotNull(component.bankPanel.value)
            assertEquals(input, panel.amount, "input: $input")
            assertEquals(BankOperationKind.DEPOSIT, panel.operation, "the step stays open")
        }
    }

    @Test
    fun `successful deposit updates balance and deposits and enqueues the accepted message`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)
        val before = component.state.value
        val amount = BigDecimal("100.00")

        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.DEPOSIT)
        component.updateBankAmount(amount.toPlainString())
        component.updateBankTerm(3)
        component.confirmBankOperation()

        val after = component.state.value
        assertEquals(MoneyMath.normalize(before.player.balance - amount), after.player.balance)
        assertEquals(
            MoneyMath.normalize(before.bank.depositsTotal + amount),
            after.bank.depositsTotal,
        )
        assertEquals(
            BankOperationMessages.accepted(BankOperation.OpenDeposit(amount)),
            component.message.value,
        )
        val panel = assertNotNull(component.bankPanel.value)
        assertNull(panel.operation, "the step closes after confirmation")
        assertEquals("", panel.amount)
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)

        component.confirmCurrentMessage()

        assertEquals(
            listOf(TickerCall.PAUSE),
            ticker.calls,
            "the open panel keeps the hold after the operation message",
        )
        assertTrue(component.paused.value)

        component.closeBankPanel()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
    }

    @Test
    fun `successful loan updates balance and loans and enqueues the accepted message`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)
        val before = component.state.value
        val amount = BigDecimal("200.00")

        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.LOAN)
        component.updateBankAmount(amount.toPlainString())
        component.updateBankTerm(2)
        component.confirmBankOperation()

        val after = component.state.value
        assertEquals(MoneyMath.normalize(before.player.balance + amount), after.player.balance)
        assertEquals(MoneyMath.normalize(before.bank.loansTotal + amount), after.bank.loansTotal)
        assertEquals(
            BankOperationMessages.accepted(BankOperation.TakeLoan(amount)),
            component.message.value,
        )
        val panel = assertNotNull(component.bankPanel.value)
        assertNull(panel.operation, "the step closes after confirmation")
        assertEquals("", panel.amount)
    }

    @Test
    fun `deposit above balance is rejected without a snapshot change`() {
        val events = eventFlow()
        val component = createComponent(events)
        val before = component.state.value

        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.DEPOSIT)
        component.updateBankAmount(before.player.balance.add(BigDecimal("1")).toPlainString())
        component.updateBankTerm(3)
        component.confirmBankOperation()

        assertSame(before, component.state.value)
        assertEquals(
            BankOperationMessages.rejected(BankOperationRejectionReason.INSUFFICIENT_FUNDS),
            component.message.value,
        )
        assertEquals(BankMessages.SORRY, component.message.value?.title)
        assertEquals(BankMessages.TOO_MUCH, component.message.value?.line)
        val panel = assertNotNull(component.bankPanel.value)
        assertNull(panel.operation, "the step closes after a rejection")
        assertEquals("", panel.amount)
    }

    @Test
    fun `loan above the doubled balance is rejected without a snapshot change`() {
        val events = eventFlow()
        val component = createComponent(events)
        val before = component.state.value

        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.LOAN)
        val overLimit = MoneyMath.normalize(
            before.player.balance * BigDecimal("2") + BigDecimal("1"),
        )
        component.updateBankAmount(overLimit.toPlainString())
        component.updateBankTerm(2)
        component.confirmBankOperation()

        assertSame(before, component.state.value)
        assertEquals(
            BankOperationMessages.rejected(BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED),
            component.message.value,
        )
        assertEquals(BankMessages.SORRY, component.message.value?.title)
        assertEquals(BankMessages.TOO_MUCH, component.message.value?.line)
        val panel = assertNotNull(component.bankPanel.value)
        assertNull(panel.operation, "the step closes after a rejection")
        assertEquals("", panel.amount)
    }

    @Test
    fun `deposit equal to balance is accepted at the boundary`() {
        val events = eventFlow()
        val component = createComponent(events)
        val before = component.state.value
        val amount = before.player.balance

        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.DEPOSIT)
        component.updateBankAmount(amount.toPlainString())
        component.updateBankTerm(3)
        component.confirmBankOperation()

        val after = component.state.value
        assertEquals(BigDecimal("0.00"), after.player.balance)
        assertEquals(
            MoneyMath.normalize(before.bank.depositsTotal + amount),
            after.bank.depositsTotal,
        )
        assertEquals(
            BankOperationMessages.accepted(BankOperation.OpenDeposit(amount)),
            component.message.value,
        )
    }

    @Test
    fun `loan equal to the doubled balance is accepted at the boundary`() {
        val events = eventFlow()
        val component = createComponent(events)
        val before = component.state.value
        val limit = MoneyMath.normalize(before.player.balance * BigDecimal("2"))

        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.LOAN)
        component.updateBankAmount(limit.toPlainString())
        component.updateBankTerm(2)
        component.confirmBankOperation()

        val after = component.state.value
        assertEquals(MoneyMath.normalize(before.player.balance + limit), after.player.balance)
        assertEquals(MoneyMath.normalize(before.bank.loansTotal + limit), after.bank.loansTotal)
        assertEquals(
            BankOperationMessages.accepted(BankOperation.TakeLoan(limit)),
            component.message.value,
        )
    }

    @Test
    fun `month event during an open panel queues behind the current message and keeps the pause`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        component.openBankPanel()
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        val first = assertNotNull(component.message.value)
        assertEquals(listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")), first.payoutReport?.items)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertEquals(first, component.message.value, "the open message stays on top")
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the open panel already holds the pause")

        component.confirmCurrentMessage()

        assertEquals(
            listOf(reportLine(MonthMessages.HOUSE_TITLE, "20")),
            component.message.value?.payoutReport?.items,
        )

        component.confirmCurrentMessage()

        assertNull(component.message.value)
        assertTrue(component.paused.value, "the open panel keeps the pause after the last message")
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)

        component.closeBankPanel()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
    }

    @Test
    fun `open bank panel is a no-op while a message is open`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        assertNotNull(component.message.value)
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)

        component.openBankPanel()

        assertNull(component.bankPanel.value)
        assertNotNull(component.message.value)
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
    }

    @Test
    fun `closing the panel while a message is open keeps the hold interval`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        component.openBankPanel()
        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        assertNotNull(component.message.value)

        component.closeBankPanel()

        assertNull(component.bankPanel.value)
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the message keeps the interval open")
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
    }

    @Test
    fun `lost event leaves no hold and the bank panel opens normally`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        assertEquals(emptyList(), ticker.calls)
        assertNull(component.message.value)
        assertFalse(component.paused.value)

        component.openBankPanel()

        assertNotNull(component.bankPanel.value)
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)

        component.closeBankPanel()

        assertNull(component.bankPanel.value)
        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
    }

    /**
     * Estate panel: default state, snapshot neutrality and intents before opening.
     */
    @Test
    fun `estate panel starts closed and opens with no asset and an empty amount`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            assertNull(component.estatePanel.value)

            component.openEstatePanel()

            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset)
            assertEquals("", panel.amount)
            assertFalse(panel.canConfirm)
            assertNull(panel.toIntent())

            component.closeEstatePanel()

            assertNull(component.estatePanel.value)
        }
    }

    @Test
    fun `opening and closing the estate panel keep the party snapshot`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openEstatePanel()
            assertSame(snapshot, component.state.value)

            component.closeEstatePanel()
            assertSame(snapshot, component.state.value)
        }
    }

    @Test
    fun `estate panel intents without an open panel are no-ops`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.selectEstateAsset(EstateAsset.CAR)
            component.updateEstateAmount("100")
            component.confirmEstateOperation()
            component.cancelEstateStep()
            component.cancelBankStep()
            component.closeEstatePanel()

            assertNull(component.estatePanel.value)
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertEquals(emptyList(), harness.ticker.calls)
        }
    }

    /**
     * Estate panel: the single hold interval and its manual-pause intent.
     */
    @Test
    fun `opening the estate panel pauses once and closing resumes once`() {
        PartyTestHarness().use { harness ->
            val ticker = harness.ticker
            val component = harness.component

            component.openEstatePanel()
            val panel = component.estatePanel.value
            assertNotNull(panel)

            component.openEstatePanel()

            assertEquals(panel, component.estatePanel.value)
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
            assertTrue(component.paused.value)

            component.closeEstatePanel()
            component.closeEstatePanel()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
            assertFalse(component.paused.value)
            assertNull(component.estatePanel.value)
        }
    }

    @Test
    fun `estate panel does not open while a message is open or pending`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            harness.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
            harness.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

            component.openEstatePanel()

            assertNull(component.estatePanel.value)
            assertEquals(
                listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")),
                component.message.value?.payoutReport?.items,
                "the open report stays on top",
            )
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `manual pause before opening the estate panel survives closing`() {
        PartyTestHarness().use { harness ->
            val ticker = harness.ticker
            val component = harness.component

            ticker.pause()
            component.openEstatePanel()
            assertNotNull(component.estatePanel.value)

            component.closeEstatePanel()

            assertTrue(
                ticker.calls.none { it == TickerCall.RESUME },
                "resume() must not cancel the manual pause",
            )
            assertTrue(component.paused.value)
            assertNull(component.estatePanel.value)
        }
    }

    @Test
    fun `manual pause switched off inside the estate panel is applied after closing`() {
        PartyTestHarness().use { harness ->
            val ticker = harness.ticker
            val component = harness.component

            component.togglePause()
            component.openEstatePanel()
            val callsAtOpen = ticker.calls.toList()

            component.togglePause()

            assertEquals(callsAtOpen, ticker.calls, "toggle inside the panel must not touch the ticker")
            assertTrue(component.paused.value)

            component.closeEstatePanel()

            assertEquals(TickerCall.RESUME, ticker.calls.last())
            assertEquals(
                1,
                ticker.calls.count { it == TickerCall.RESUME },
                "the switched-off intent resumes the ticker exactly once after closing",
            )
            assertFalse(component.paused.value)
        }
    }

    /**
     * Estate panel: one panel at a time and mutual exclusion with the bank.
     */
    @Test
    fun `bank and estate panels are mutually exclusive`() {
        PartyTestHarness().use { harness ->
            val ticker = harness.ticker
            val component = harness.component

            component.openEstatePanel()
            component.openBankPanel()

            assertNull(component.bankPanel.value)
            assertNotNull(component.estatePanel.value)

            component.closeEstatePanel()
            component.openBankPanel()

            assertNotNull(component.bankPanel.value)

            component.openEstatePanel()

            assertNull(component.estatePanel.value)
            assertNotNull(component.bankPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE), ticker.calls)
        }
    }

    /**
     * Estate panel: intents, confirmation availability and quantity parsing on the component.
     */
    @Test
    fun `estate asset selection opens and replaces the step and clears the amount`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()

            component.selectEstateAsset(EstateAsset.OIL)
            component.updateEstateAmount("100")

            val oil = assertNotNull(component.estatePanel.value)
            assertEquals(EstateAsset.OIL, oil.asset)
            assertEquals("100", oil.amount)
            assertTrue(oil.canConfirm)
            assertEquals(EstateTradeIntent.SellStockAsset(StockAsset.OIL, 100.0), oil.toIntent())

            component.selectEstateAsset(EstateAsset.LAND)

            val land = assertNotNull(component.estatePanel.value)
            assertEquals(EstateAsset.LAND, land.asset)
            assertEquals("", land.amount)
            assertFalse(land.canConfirm)
            assertNull(land.toIntent())
        }
    }

    @Test
    fun `cancel estate step closes the step clears the amount and keeps the panel open`() {
        PartyTestHarness().use { harness ->
            val ticker = harness.ticker
            val component = harness.component
            component.openEstatePanel()
            component.cancelEstateStep()

            assertEquals(
                EstatePanelState(),
                component.estatePanel.value,
                "cancelling an unopened step is a no-op",
            )

            component.selectEstateAsset(EstateAsset.LAND)
            component.updateEstateAmount("25")
            val snapshot = component.state.value
            val callsAtOpen = ticker.calls.toList()

            component.cancelEstateStep()

            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset)
            assertEquals("", panel.amount)
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertEquals(callsAtOpen, ticker.calls)
        }
    }

    @Test
    fun `level confirmation is available without a quantity after switching from a stock asset`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()

            val initial = assertNotNull(component.estatePanel.value)
            assertFalse(initial.canConfirm)

            component.selectEstateAsset(EstateAsset.OIL)
            component.updateEstateAmount("100")
            component.selectEstateAsset(EstateAsset.CAR)

            val panel = assertNotNull(component.estatePanel.value)
            assertTrue(panel.canConfirm)
            assertEquals("", panel.amount)
            assertEquals(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR), panel.toIntent())
        }
    }

    /**
     * Estate panel: four successful operations with exact snapshot fields and messages.
     */
    @Test
    fun `selling a car sells the whole asset and closes the step`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.CAR)

            component.confirmEstateOperation()

            val after = component.state.value
            assertEquals(BigDecimal("52500.00"), after.player.balance)
            assertNull(after.estate.car.key)
            assertEquals(BigDecimal("0.00"), after.estate.car.value)
            assertEquals("Продано: Москвич-412 ", component.message.value?.line)
            assertNull(component.message.value?.title)
            val panel = assertNotNull(
                component.estatePanel.value,
                "the panel stays open after the operation",
            )
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `selling a house sells the whole asset and enqueues the accepted message`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.HOUSE)

            component.confirmEstateOperation()

            val after = component.state.value
            assertEquals(BigDecimal("58000.00"), after.player.balance)
            assertNull(after.estate.house.key)
            assertEquals(BigDecimal("0.00"), after.estate.house.value)
            assertEquals("Продано: 3-комнатный", component.message.value?.line)
            assertNull(component.message.value?.title)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `selling oil subtracts the stock and closes the step`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.OIL)

            component.updateEstateAmount("100")
            component.confirmEstateOperation()

            val after = component.state.value
            assertEquals(100.0, after.estate.oil)
            assertEquals(BigDecimal("53000.00"), after.player.balance)
            assertEquals("Продано: 100 баррелей", component.message.value?.line)
            assertNull(component.message.value?.title)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `selling land subtracts the stock and enqueues the accepted message`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.LAND)

            component.updateEstateAmount("25")
            component.confirmEstateOperation()

            val after = component.state.value
            assertEquals(50.0, after.estate.land)
            assertEquals(BigDecimal("56250.00"), after.player.balance)
            assertEquals("Продано: 25 акров", component.message.value?.line)
            assertNull(component.message.value?.title)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    /**
     * Estate panel: engine rejections shown by canonical messages without snapshot changes.
     */
    @Test
    fun `selling one barrel of oil is accepted at the minimum quantity`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.OIL)
            component.updateEstateAmount("1")

            component.confirmEstateOperation()

            val after = component.state.value
            assertEquals(199.0, after.estate.oil)
            assertEquals(BigDecimal("50030.00"), after.player.balance)
            assertEquals("Продано: 1 баррелей", component.message.value?.line)
            assertNull(component.message.value?.title)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
        }
    }

    @Test
    fun `land sale above the stock is rejected with the canonical no land line`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.LAND)
            // Запас земли фикстуры — 75.0: 76 — первый недопустимый объём
            component.updateEstateAmount("76")
            val before = component.state.value

            component.confirmEstateOperation()

            assertSame(before, component.state.value)
            assertEquals(EstateMessages.SORRY, component.message.value?.title)
            assertEquals(EstateMessages.NO_LAND, component.message.value?.line)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after a rejection")
            assertEquals("", panel.amount)
        }
    }

    @Test
    fun `oil sale above the stock is rejected with the canonical no oil line`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.OIL)
            // Запас нефти фикстуры — 200.0: 201 — первый недопустимый объём
            component.updateEstateAmount("201")
            val before = component.state.value

            component.confirmEstateOperation()

            assertSame(before, component.state.value)
            assertEquals(EstateMessages.SORRY, component.message.value?.title)
            assertEquals(EstateMessages.NO_OIL, component.message.value?.line)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after a rejection")
            assertEquals("", panel.amount)
        }
    }

    /**
     * Estate panel: inclusive boundaries of balance and stock.
     */
    @Test
    fun `repeated sale of a sold level asset is rejected as asset absent`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.CAR)
            component.confirmEstateOperation()

            val beforeSecond = component.state.value
            assertNull(beforeSecond.estate.car.key)
            assertEquals(BigDecimal("0.00"), beforeSecond.estate.car.value)
            component.confirmCurrentMessage()
            assertNull(component.message.value)

            component.selectEstateAsset(EstateAsset.CAR)
            component.confirmEstateOperation()

            assertSame(beforeSecond, component.state.value)
            assertEquals(EstateMessages.SORRY, component.message.value?.title)
            assertEquals("", component.message.value?.line)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after a rejection")
            assertEquals("", panel.amount)
        }
    }

    @Test
    fun `stock sale equal to the whole stock is accepted and leaves zero`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.LAND)
            // Запас земли фикстуры — 75.0: ровно 75 принимается и оставляет 0.0
            component.updateEstateAmount("75")

            component.confirmEstateOperation()

            assertEquals(0.0, component.state.value.estate.land)
            assertEquals(BigDecimal("68750.00"), component.state.value.player.balance)
            assertEquals("Продано: 75 акров", component.message.value?.line)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
        }
    }

    @Test
    fun `selling the whole oil stock is accepted and leaves zero`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.OIL)
            // Запас нефти фикстуры — 200.0: ровно 200 принимается и оставляет 0.0
            component.updateEstateAmount("200")

            component.confirmEstateOperation()

            assertEquals(0.0, component.state.value.estate.oil)
            assertEquals(BigDecimal("56000.00"), component.state.value.player.balance)
            assertEquals("Продано: 200 баррелей", component.message.value?.line)
            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
        }
    }

    /**
     * Estate panel: inactive confirmation never reaches the engine, cleared quantity prevents
     * a repeated trade.
     */
    @Test
    fun `confirmation without an active intent never calls the engine`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value
            component.openEstatePanel()

            component.updateEstateAmount("100")
            component.confirmEstateOperation()

            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
            assertEquals("100", component.estatePanel.value?.amount)

            component.selectEstateAsset(EstateAsset.OIL)
            assertEquals("", component.estatePanel.value?.amount, "selection opens an empty step")

            listOf("", "0", "abc").forEach { input ->
                component.updateEstateAmount(input)
                component.confirmEstateOperation()

                assertSame(snapshot, component.state.value, "input: $input")
                assertNull(component.message.value, "input: $input")
                val panel = assertNotNull(component.estatePanel.value)
                assertEquals(EstateAsset.OIL, panel.asset, "the step stays open")
                assertEquals(input, panel.amount, "input: $input")
            }
        }
    }

    @Test
    fun `quantity is cleared after a confirmed stock operation and the repeat does not trade`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.OIL)
            component.updateEstateAmount("100")
            component.confirmEstateOperation()

            val afterFirst = component.state.value
            val messageAfterFirst = component.message.value
            val closed = assertNotNull(component.estatePanel.value)
            assertNull(closed.asset, "the step closes after confirmation")
            assertEquals("", closed.amount)

            component.confirmEstateOperation()

            assertSame(afterFirst, component.state.value)
            assertEquals(messageAfterFirst, component.message.value)
        }
    }

    /**
     * Estate panel: common queue, arrival order and pause held by the panel after the last
     * message.
     */
    @Test
    fun `month and year events queue behind the estate operation message and keep the pause`() {
        PartyTestHarness().use { harness ->
            val ticker = harness.ticker
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.CAR)
            component.confirmEstateOperation()

            val operationMessage = assertNotNull(component.message.value)
            assertEquals("Продано: Москвич-412 ", operationMessage.line)
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls)

            harness.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
            harness.emitEvent(YearClosed(closedYear = 1999))

            assertEquals(operationMessage, component.message.value, "the open message stays on top")

            component.confirmCurrentMessage()
            assertEquals(
                listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")),
                component.message.value?.payoutReport?.items,
            )

            component.confirmCurrentMessage()
            assertNotNull(component.message.value?.yearChart, "the oil chart follows the report")

            component.confirmCurrentMessage()
            assertNotNull(component.message.value?.yearChart, "the land chart follows the oil chart")

            component.confirmCurrentMessage()
            assertNotNull(component.message.value?.yearGreeting)

            component.confirmCurrentMessage()
            assertNull(component.message.value)
            assertTrue(component.paused.value, "the open panel keeps the pause after the last message")
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "no repeated pause on confirmations")

            component.closeEstatePanel()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `closing the estate panel while a message is open keeps the hold interval`() {
        PartyTestHarness().use { harness ->
            val ticker = harness.ticker
            val component = harness.component
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.CAR)
            component.confirmEstateOperation()
            assertNotNull(component.message.value)

            component.closeEstatePanel()

            assertNull(component.estatePanel.value)
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the message keeps the interval open")
            assertTrue(component.paused.value)

            component.confirmCurrentMessage()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    /**
     * Dedicated leak-кейс: фоновый диспетчер действительно создаёт поток, обрабатывает
     * событие в теле кейса и не оставляет живого потока после `close()`.
     */
    @Test
    fun `background harness thread processes events and stops after close`() {
        val harness = PartyTestHarness(background = true)
        var harnessThread: Thread? = null

        harness.use { active ->
            val thread = assertNotNull(active.thread, "background mode must own a thread")
            harnessThread = thread
            assertTrue(
                thread.name.startsWith("${PartyTestHarness.THREAD_NAME_PREFIX}-"),
                "thread name must carry the harness prefix",
            )
            assertTrue(thread.isAlive, "the harness thread must be alive during the case")

            active.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
            runBlocking {
                withTimeout(2_000) {
                    while (active.component.message.value == null) {
                        delay(POLL_INTERVAL_MILLIS)
                    }
                }
            }

            assertEquals(
                listOf(reportLine(MonthMessages.INCOME_TAX_TITLE, "10")),
                active.component.message.value?.payoutReport?.items,
            )
        }

        val thread = assertNotNull(harnessThread, "the case must observe the harness thread")
        assertFalse(thread.isAlive, "the harness thread must stop after close")
        assertTrue(assertNotNull(harness.executor).isTerminated, "the executor must terminate")
    }

    /**
     * Error path: исключение тела проходит через `use`, `close()` всё равно выполняется,
     * а исходная причина остаётся основной.
     */
    @Test
    fun `body failure keeps the original exception and still closes the harness`() {
        val marker = AssertionError("body failure")
        var harness: PartyTestHarness? = null

        val thrown = assertFails {
            PartyTestHarness(background = true).use { active ->
                harness = active
                throw marker
            }
        }

        assertSame(marker, thrown, "the body exception must stay primary")
        val used = assertNotNull(harness, "the case must observe the harness")
        assertTrue(assertNotNull(used.executor).isTerminated, "close() must run on the error path")
        assertFalse(assertNotNull(used.thread).isAlive, "the error path must stop the harness thread")
    }

    /**
     * Degraded path: корутина кейса переживает отмену дольше таймаута `join`, поэтому
     * `close()` падает с исходным таймаутом, но всё равно глушит executor и выполняет
     * проверки остановки.
     */
    @Test
    fun `join timeout still shuts the background thread down and keeps the timeout primary`() {
        val harness = PartyTestHarness(background = true)
        val started = CountDownLatch(1)
        harness.scope.launch(Dispatchers.Default) {
            withContext(NonCancellable) {
                started.countDown()
                delay(TIMEOUT_OVERFLOW_MILLIS)
            }
        }
        assertTrue(started.await(2, TimeUnit.SECONDS), "the uncancellable coroutine must start")

        val failure = assertFails { harness.close() }

        assertIs<TimeoutCancellationException>(failure, "the join timeout must stay the primary failure")
        assertTrue(
            failure.suppressed.isNotEmpty(),
            "cleanup checks must run and report on the timeout path",
        )
        assertTrue(assertNotNull(harness.executor).isTerminated, "the executor must be shut down")
        assertTrue(
            Thread.getAllStackTraces().keys.none { thread ->
                thread.isAlive && thread.name.startsWith(PartyTestHarness.THREAD_NAME_PREFIX)
            },
            "the timeout path must not leave a live harness thread",
        )
    }

    /**
     * Шов к защитной ветке «пустой список»: публичного входа нет, `main` менять запрещено,
     * поэтому приватный метод вызывается по имени через рефлексию.
     */
    private fun PartyComponent.appendToQueue(messages: List<PartyMessage>) {
        val method = PartyComponent::class.java.getDeclaredMethod("appendToQueue", List::class.java)
        method.isAccessible = true
        method.invoke(this, messages)
    }

    private fun createComponent(
        events: Flow<GameEvent>,
        ticker: PartyTestTicker = PartyTestTicker(),
        engine: GameEngine = createEngine(),
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    ): PartyComponent =
        PartyComponent(
            engine = engine,
            ticker = ticker,
            scope = scope,
            events = events,
        )

    private fun createEngine(): GameEngine =
        GameEngine(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            session = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42)),
            random = SeededRandomSource(seed = 42),
            ticker = PartyTestTicker(),
        )

    private fun eventFlow(): MutableSharedFlow<GameEvent> =
        MutableSharedFlow(extraBufferCapacity = EVENTS_BUFFER_CAPACITY)

    private fun MutableSharedFlow<GameEvent>.emitEvent(event: GameEvent) {
        check(tryEmit(event)) { "event buffer overflow" }
    }

    /**
     * Закрытие месяца с отчётом по умолчанию, построенным из [charges] в порядке
     * payload: налоговые пункты — списания, итог — их сумма. Тесты пустого отчёта
     * передают отчёт явно.
     */
    private fun monthClosed(vararg charges: Pair<TaxKind, String>): MonthClosed =
        monthClosed(reportOf(charges), *charges)

    /** Закрытие месяца с заданным отчётом; [charges] остаются прежним полем payload. */
    private fun monthClosed(
        report: PayoutReport,
        vararg charges: Pair<TaxKind, String>,
    ): MonthClosed =
        MonthClosed(
            closedMonth = YearMonth.of(1999, 1),
            estate = Estate(
                car = OwnedAsset(
                    key = "car.luaz-969",
                    value = BigDecimal("1000.00"),
                    insurance = AssetInsurance(insured = false, coveragePercent = 80),
                ),
                house = OwnedAsset(
                    key = "property.01",
                    value = BigDecimal("2000.00"),
                    insurance = AssetInsurance(insured = false, coveragePercent = 70),
                ),
                oil = 150.0,
                land = 50.0,
            ),
            taxes = charges.map { (kind, amount) ->
                TaxCharge(kind = kind, amount = BigDecimal(amount))
            },
            bankUpdate = BankUpdate(
                deposits = MoneyDelta(previous = ZERO, current = ZERO),
                loans = MoneyDelta(previous = ZERO, current = ZERO),
            ),
            priceUpdates = emptyList(),
            payoutReport = report,
        )

    /** Отчёт из начислений фикстуры: каждый пункт — списание со знаком минус. */
    private fun reportOf(charges: Array<out Pair<TaxKind, String>>): PayoutReport {
        val items = charges.map { (kind, amount) ->
            PayoutItem(
                kind = when (kind) {
                    TaxKind.INCOME -> PayoutKind.INCOME_TAX
                    TaxKind.HOUSE -> PayoutKind.HOUSE_BILL
                    TaxKind.LAND -> PayoutKind.LAND_BILL
                },
                amount = BigDecimal(amount).negate(),
                direction = PayoutDirection.WRITE_OFF,
            )
        }
        val total = items.fold(MoneyMath.of(0)) { sum, item -> sum + item.amount }
        return PayoutReport(items = items, total = MoneyMath.normalize(total))
    }

    /** Строка отчёта в ожиданиях: подпись из контент-слоя общего UI-модуля и положительная сумма. */
    private fun reportLine(label: String, amount: String): PayoutReportLine =
        PayoutReportLine(label = label, amount = amount)

    private companion object {
        /** Размер буфера фиктивного потока: тесты подают не больше десятка событий. */
        const val EVENTS_BUFFER_CAPACITY = 16

        /** Шаг ожидания события, обработанного фоновым потоком. */
        const val POLL_INTERVAL_MILLIS = 10L

        /** Запас, на который корутина degraded-кейса переживает таймаут `join`. */
        const val TIMEOUT_OVERFLOW_MILLIS = 5_000L

        val ZERO: BigDecimal = BigDecimal("0.00")
    }
}
