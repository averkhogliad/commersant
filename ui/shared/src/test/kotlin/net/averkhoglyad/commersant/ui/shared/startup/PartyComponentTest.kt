package net.averkhoglyad.commersant.ui.shared.startup

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.content.BankMessages
import net.averkhoglyad.commersant.core.domain.content.MonthMessages
import net.averkhoglyad.commersant.core.domain.content.YearGreeting
import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.TaxCharge
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.PlayerName
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Подставной тикер: фиксирует intents паузы, их порядок и факт паузы для индикации. */
private class PartyTestTicker : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()

    private val mutablePaused = MutableStateFlow(false)
    override val paused: StateFlow<Boolean> = mutablePaused

    /** Журнал intents в порядке вызова. */
    val calls: MutableList<TickerCall> = mutableListOf()

    /** Наблюдатель момента pause: проверка порядка «pause → сообщение». */
    var onPause: () -> Unit = {}

    /** Наблюдатель момента resume: проверка порядка «последнее сообщение → resume». */
    var onResume: () -> Unit = {}

    override fun pause() {
        calls += TickerCall.PAUSE
        mutablePaused.value = true
        onPause()
    }

    override fun resume() {
        calls += TickerCall.RESUME
        mutablePaused.value = false
        onResume()
    }
}

private enum class TickerCall { PAUSE, RESUME }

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

        assertEquals(
            MonthMessages.chargeLine(BigDecimal("10.00")),
            component.message.value?.line,
        )
    }

    @Test
    fun `shows charges in payload order and clears after the last`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(
            monthClosed(
                TaxKind.LAND to "100.00",
                TaxKind.INCOME to "200.00",
                TaxKind.HOUSE to "300.00",
            ),
        )

        assertEquals(MonthMessages.LAND_TITLE, component.message.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("100.00")),
            component.message.value?.line,
        )

        component.confirmCurrentMessage()

        assertNull(component.message.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("200.00")),
            component.message.value?.line,
        )

        component.confirmCurrentMessage()

        assertEquals(MonthMessages.HOUSE_TITLE, component.message.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("300.00")),
            component.message.value?.line,
        )

        component.confirmCurrentMessage()

        assertNull(component.message.value)
    }

    @Test
    fun `house charge uses the canonical title and an integer amount`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "200.00"))

        assertEquals("Счет за дом", component.message.value?.title)
        assertTrue(component.message.value?.line.orEmpty().contains("200"))
    }

    @Test
    fun `income charge has no title and a non-empty line`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "200.00"))

        assertNull(component.message.value?.title)
        assertTrue(component.message.value?.line.orEmpty().isNotBlank())
    }

    @Test
    fun `empty charges show nothing`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed())

        assertNull(component.message.value)
    }

    @Test
    fun `year closed alone creates a single greeting from the core banner`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(YearClosed(closedYear = 1999))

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

        val greeting = assertNotNull(component.message.value)
        val banner = assertNotNull(greeting.yearGreeting)
        val text = banner.prefix + banner.suffix

        assertTrue(greeting.line.isEmpty(), "greeting must not carry a money line")
        assertFalse(text.contains("1999"), "banner must not contain the year number")
        assertFalse(text.contains(MonthMessages.CHARGE_PREFIX), "banner must not contain a charge prefix")
    }

    @Test
    fun `repeated year closed adds another greeting to the same queue`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(YearClosed(closedYear = 1999))
        events.emitEvent(YearClosed(closedYear = 2000))

        assertNotNull(component.message.value?.yearGreeting)

        component.confirmCurrentMessage()

        assertNotNull(component.message.value?.yearGreeting)

        component.confirmCurrentMessage()

        assertNull(component.message.value)
    }

    @Test
    fun `december transition shows charges in payload order and then the greeting`() {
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

        assertEquals(MonthMessages.LAND_TITLE, component.message.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("100.00")),
            component.message.value?.line,
        )

        component.confirmCurrentMessage()

        assertNull(component.message.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("200.00")),
            component.message.value?.line,
        )

        component.confirmCurrentMessage()

        assertEquals(MonthMessages.HOUSE_TITLE, component.message.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("300.00")),
            component.message.value?.line,
        )

        component.confirmCurrentMessage()

        assertNotNull(
            component.message.value?.yearGreeting,
            "confirming the last charge opens the greeting",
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
    fun `second month is appended behind the open one`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertEquals(
            MonthMessages.chargeLine(BigDecimal("10.00")),
            component.message.value?.line,
        )

        component.confirmCurrentMessage()

        assertEquals(MonthMessages.HOUSE_TITLE, component.message.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("20.00")),
            component.message.value?.line,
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
            MonthMessages.chargeLine(BigDecimal("10.00")),
            component.message.value?.line,
        )

        scope.cancel()
        component.confirmCurrentMessage()
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertNull(component.message.value)
    }

    @Test
    fun `three charges pause once before the first message and resume once after the last`() {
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
        assertNull(messagesAtPause.single(), "pause() must precede the first message")

        component.confirmCurrentMessage()
        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "no pause or resume between messages")

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertNull(messagesAtResume.single(), "resume() must follow the last message")
    }

    @Test
    fun `party stays paused while any message is open`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00", TaxKind.HOUSE to "20.00"))
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()
        assertTrue(component.paused.value)

        component.confirmCurrentMessage()
        assertFalse(component.paused.value)
    }

    @Test
    fun `empty charges neither pause nor resume`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(monthClosed())

        assertNull(component.message.value)
        assertEquals(emptyList(), ticker.calls)
        assertFalse(component.paused.value)
    }

    @Test
    fun `manual pause set before messages survives until the last message`() {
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
    fun `toggle pause during a message only flips the intent`() {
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
    }

    @Test
    fun `december transition pauses once before the first message and resumes once after the greeting`() {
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
        assertNull(messagesAtPause.single(), "pause() must precede the first charge")

        component.confirmCurrentMessage()
        component.confirmCurrentMessage()
        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "no ticker calls between confirmations")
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
        assertNotNull(component.message.value?.yearGreeting)

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
        assertNull(component.message.value)
    }

    @Test
    fun `manual pause before december messages survives every confirmation`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        ticker.pause()
        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00", TaxKind.HOUSE to "20.00"))
        events.emitEvent(YearClosed(closedYear = 1999))

        repeat(3) { component.confirmCurrentMessage() }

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
     * `YearClosed` всегда добавляет поздравление. Единственный вход — приватный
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
        assertEquals(MonthMessages.HOUSE_TITLE, component.message.value?.title)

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

        assertNotNull(component.message.value?.yearGreeting, "the next year greeting works normally")
        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)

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
    fun `bank panel starts closed with deposit and an empty amount`() {
        val component = createComponent(eventFlow())

        assertNull(component.bankPanel.value)

        component.selectBankOperation(BankOperationKind.LOAN)
        component.updateBankAmount("100.00")

        assertNull(component.bankPanel.value, "intents before opening must not create the panel")

        component.openBankPanel()

        val panel = assertNotNull(component.bankPanel.value)
        assertEquals(BankOperationKind.DEPOSIT, panel.operation)
        assertEquals("", panel.amount)
    }

    @Test
    fun `bank panel intents update the operation and the amount`() {
        val component = createComponent(eventFlow())
        component.openBankPanel()

        component.selectBankOperation(BankOperationKind.LOAN)
        component.updateBankAmount("400,5")

        val panel = assertNotNull(component.bankPanel.value)
        assertEquals(BankOperationKind.LOAN, panel.operation)
        assertEquals("400,5", panel.amount)
        assertEquals(BigDecimal("400.50"), panel.parsedAmount)
        assertTrue(panel.canConfirm)
    }

    @Test
    fun `amount parsing accepts dot comma and surrounding spaces without a locale`() {
        val panelState = BankPanelState()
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
            assertTrue(panel.canConfirm, "input: $input")
        }
    }

    @Test
    fun `invalid or non-positive amounts block confirmation`() {
        val panelState = BankPanelState()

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
        val snapshot = component.state.value
        val callsAtOpen = ticker.calls.toList()

        component.updateBankAmount("abc")
        component.confirmBankOperation()

        assertSame(snapshot, component.state.value)
        assertNull(component.message.value)
        assertEquals(callsAtOpen, ticker.calls)
        assertEquals("abc", component.bankPanel.value?.amount)

        component.updateBankAmount("0.001")
        component.confirmBankOperation()

        assertSame(snapshot, component.state.value)
        assertNull(component.message.value)
        assertEquals(callsAtOpen, ticker.calls)
        assertEquals("0.001", component.bankPanel.value?.amount)
    }

    @Test
    fun `successful deposit updates balance and deposits and enqueues the accepted message`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)
        val before = component.state.value
        val amount = BigDecimal("100.00")

        component.openBankPanel()
        component.updateBankAmount(amount.toPlainString())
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
        assertEquals("", component.bankPanel.value?.amount)
        assertNotNull(component.bankPanel.value)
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
        component.confirmBankOperation()

        val after = component.state.value
        assertEquals(MoneyMath.normalize(before.player.balance + amount), after.player.balance)
        assertEquals(MoneyMath.normalize(before.bank.loansTotal + amount), after.bank.loansTotal)
        assertEquals(
            BankOperationMessages.accepted(BankOperation.TakeLoan(amount)),
            component.message.value,
        )
        assertEquals("", component.bankPanel.value?.amount)
        assertNotNull(component.bankPanel.value)
    }

    @Test
    fun `deposit above balance is rejected without a snapshot change`() {
        val events = eventFlow()
        val component = createComponent(events)
        val before = component.state.value

        component.openBankPanel()
        component.updateBankAmount(before.player.balance.add(BigDecimal("0.01")).toPlainString())
        component.confirmBankOperation()

        assertSame(before, component.state.value)
        assertEquals(
            BankOperationMessages.rejected(BankOperationRejectionReason.INSUFFICIENT_FUNDS),
            component.message.value,
        )
        assertEquals(BankMessages.SORRY, component.message.value?.title)
        assertEquals(BankMessages.TOO_MUCH, component.message.value?.line)
        assertEquals("", component.bankPanel.value?.amount)
        assertNotNull(component.bankPanel.value)
    }

    @Test
    fun `loan above the doubled balance is rejected without a snapshot change`() {
        val events = eventFlow()
        val component = createComponent(events)
        val before = component.state.value

        component.openBankPanel()
        component.selectBankOperation(BankOperationKind.LOAN)
        val overLimit = MoneyMath.normalize(
            before.player.balance * BigDecimal("2") + BigDecimal("0.01"),
        )
        component.updateBankAmount(overLimit.toPlainString())
        component.confirmBankOperation()

        assertSame(before, component.state.value)
        assertEquals(
            BankOperationMessages.rejected(BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED),
            component.message.value,
        )
        assertEquals(BankMessages.SORRY, component.message.value?.title)
        assertEquals(BankMessages.TOO_MUCH, component.message.value?.line)
        assertEquals("", component.bankPanel.value?.amount)
        assertNotNull(component.bankPanel.value)
    }

    @Test
    fun `deposit equal to balance is accepted at the boundary`() {
        val events = eventFlow()
        val component = createComponent(events)
        val before = component.state.value
        val amount = before.player.balance

        component.openBankPanel()
        component.updateBankAmount(amount.toPlainString())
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
        assertEquals(MonthMessages.chargeLine(BigDecimal("10.00")), first.line)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertEquals(first, component.message.value, "the open message stays on top")
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls, "the open panel already holds the pause")

        component.confirmCurrentMessage()

        assertEquals(MonthMessages.HOUSE_TITLE, component.message.value?.title)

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
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    ): PartyComponent =
        PartyComponent(
            engine = createEngine(),
            ticker = ticker,
            scope = scope,
            events = events,
        )

    private fun createEngine(): GameEngine =
        GameEngine(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            session = startNewGame(PlayerName.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42)),
            random = SeededRandomSource(seed = 42),
            ticker = PartyTestTicker(),
        )

    private fun eventFlow(): MutableSharedFlow<GameEvent> =
        MutableSharedFlow(extraBufferCapacity = EVENTS_BUFFER_CAPACITY)

    private fun MutableSharedFlow<GameEvent>.emitEvent(event: GameEvent) {
        check(tryEmit(event)) { "event buffer overflow" }
    }

    private fun monthClosed(vararg charges: Pair<TaxKind, String>): MonthClosed =
        MonthClosed(
            closedMonth = YearMonth.of(1999, 1),
            estate = Estate(
                carLevel = 1,
                carValue = BigDecimal("1000.00"),
                houseLevel = 1,
                houseValue = BigDecimal("2000.00"),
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
        )

    private companion object {
        /** Размер буфера фиктивного потока: тесты подают не больше десятка событий. */
        const val EVENTS_BUFFER_CAPACITY = 16

        val ZERO: BigDecimal = BigDecimal("0.00")
    }
}
