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
import net.averkhoglyad.commersant.core.domain.content.MonthMessages
import net.averkhoglyad.commersant.core.domain.content.YearGreeting
import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.TaxCharge
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.event.YearClosed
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

        assertNull(component.monthMessage.value)
        assertSame(snapshot, component.state.value)
    }

    @Test
    fun `receives month closed right after construction`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "10.00"))

        assertEquals(
            MonthMessages.chargeLine(BigDecimal("10.00")),
            component.monthMessage.value?.line,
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

        assertEquals(MonthMessages.LAND_TITLE, component.monthMessage.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("100.00")),
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("200.00")),
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertEquals(MonthMessages.HOUSE_TITLE, component.monthMessage.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("300.00")),
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value)
    }

    @Test
    fun `house charge uses the canonical title and an integer amount`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.HOUSE to "200.00"))

        assertEquals("Счет за дом", component.monthMessage.value?.title)
        assertTrue(component.monthMessage.value?.line.orEmpty().contains("200"))
    }

    @Test
    fun `income charge has no title and a non-empty line`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed(TaxKind.INCOME to "200.00"))

        assertNull(component.monthMessage.value?.title)
        assertTrue(component.monthMessage.value?.line.orEmpty().isNotBlank())
    }

    @Test
    fun `empty charges show nothing`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed())

        assertNull(component.monthMessage.value)
    }

    @Test
    fun `year closed alone creates a single greeting from the core banner`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(YearClosed(closedYear = 1999))

        val greeting = assertNotNull(component.monthMessage.value)
        assertNull(greeting.title)
        assertEquals(YearGreeting.BANNER_PREFIX, greeting.yearGreeting?.prefix)
        assertEquals(YearGreeting.BANNER_SUFFIX, greeting.yearGreeting?.suffix)

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value)
    }

    @Test
    fun `greeting has no money line, charges or year number`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(YearClosed(closedYear = 1999))

        val greeting = assertNotNull(component.monthMessage.value)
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

        assertNotNull(component.monthMessage.value?.yearGreeting)

        component.confirmCurrentMessage()

        assertNotNull(component.monthMessage.value?.yearGreeting)

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value)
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

        assertEquals(MonthMessages.LAND_TITLE, component.monthMessage.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("100.00")),
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("200.00")),
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertEquals(MonthMessages.HOUSE_TITLE, component.monthMessage.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("300.00")),
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertNotNull(
            component.monthMessage.value?.yearGreeting,
            "confirming the last charge opens the greeting",
        )

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value)
    }

    @Test
    fun `greeting appears even when december charges are empty`() {
        val events = eventFlow()
        val component = createComponent(events)

        events.emitEvent(monthClosed())
        events.emitEvent(YearClosed(closedYear = 1999))

        assertNotNull(component.monthMessage.value?.yearGreeting)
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
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertEquals(MonthMessages.HOUSE_TITLE, component.monthMessage.value?.title)
        assertEquals(
            MonthMessages.chargeLine(BigDecimal("20.00")),
            component.monthMessage.value?.line,
        )

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value)
    }

    @Test
    fun `confirm without an open message is a no-op`() {
        val events = eventFlow()
        val component = createComponent(events)

        component.confirmCurrentMessage()

        assertNull(component.monthMessage.value)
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
            component.monthMessage.value?.line,
        )

        scope.cancel()
        component.confirmCurrentMessage()
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertNull(component.monthMessage.value)
    }

    @Test
    fun `three charges pause once before the first message and resume once after the last`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        lateinit var component: PartyComponent
        val messagesAtPause = mutableListOf<MonthMessage?>()
        val messagesAtResume = mutableListOf<MonthMessage?>()
        ticker.onPause = { messagesAtPause += component.monthMessage.value }
        ticker.onResume = { messagesAtResume += component.monthMessage.value }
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

        assertNull(component.monthMessage.value)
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

        assertNull(component.monthMessage.value)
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
        val messagesAtPause = mutableListOf<MonthMessage?>()
        val messagesAtResume = mutableListOf<MonthMessage?>()
        ticker.onPause = { messagesAtPause += component.monthMessage.value }
        ticker.onResume = { messagesAtResume += component.monthMessage.value }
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
        assertNotNull(component.monthMessage.value?.yearGreeting, "the greeting is the last message")

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertNull(messagesAtResume.single(), "resume() must follow the greeting")
        assertNull(component.monthMessage.value)
    }

    @Test
    fun `greeting without monthly charges pauses before it and resumes after confirmation`() {
        val events = eventFlow()
        val ticker = PartyTestTicker()
        val component = createComponent(events, ticker)

        events.emitEvent(YearClosed(closedYear = 1999))

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)
        assertNotNull(component.monthMessage.value?.yearGreeting)

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
        assertNull(component.monthMessage.value)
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
        assertNull(component.monthMessage.value)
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
        assertNull(component.monthMessage.value)

        // Интервал не открыт: следующее непустое событие работает штатно.
        events.emitEvent(monthClosed(TaxKind.HOUSE to "20.00"))

        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(component.paused.value)
        assertEquals(MonthMessages.HOUSE_TITLE, component.monthMessage.value?.title)

        component.confirmCurrentMessage()

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(component.paused.value)
        assertNull(component.monthMessage.value)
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

        assertNotNull(component.monthMessage.value?.yearGreeting, "the next year greeting works normally")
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
        assertNull(component.monthMessage.value)

        component.togglePause()

        assertEquals(TickerCall.PAUSE, ticker.calls.last())
        assertTrue(component.paused.value)
    }

    /**
     * Шов к защитной ветке «пустой список»: публичного входа нет, `main` менять запрещено,
     * поэтому приватный метод вызывается по имени через рефлексию.
     */
    private fun PartyComponent.appendToQueue(messages: List<MonthMessage>) {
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
