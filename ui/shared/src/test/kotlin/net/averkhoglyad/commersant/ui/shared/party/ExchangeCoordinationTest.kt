package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.event.YearClosed
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Координация окна биржи в [PartyComponent] (`game/exchange-ui` R1–R2, design
 * `add-exchange-ui` §«Компонент окна»): вход/выход, пауза через единый интервал
 * удержания с сохранением ручной, эксклюзивность с банком, имуществом, Секретарём
 * и сообщением, приоритет сообщения и инвариантность снимка.
 */
class ExchangeCoordinationTest {

    @Test
    fun `window starts closed and intents before opening are no-ops`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            assertNull(component.exchangePanel.value)

            component.closeExchangePanel()

            assertNull(component.exchangePanel.value)
            assertEquals(emptyList(), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `opening the window pauses time once and closing resumes it once`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openExchangePanel()

            assertNotNull(component.exchangePanel.value)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
            assertTrue(component.paused.value)
            assertEquals(snapshot.date, component.state.value.date)
            assertSame(snapshot, component.state.value, "opening the window must not change the snapshot")

            component.closeExchangePanel()

            assertNull(component.exchangePanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value, "closing resumes time when there was no manual pause")
            assertSame(snapshot, component.state.value, "closing the window must not change the snapshot")
        }
    }

    @Test
    fun `repeated opening and closing are no-ops and cycles keep working`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openExchangePanel()
            val panel = assertNotNull(component.exchangePanel.value)
            component.openExchangePanel()
            assertSame(panel, component.exchangePanel.value, "the second open is a no-op")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.closeExchangePanel()
            component.closeExchangePanel()
            assertNull(component.exchangePanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)

            component.openExchangePanel()
            assertNotNull(component.exchangePanel.value, "the window opens again after closing")
            assertEquals(
                listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE),
                harness.ticker.calls,
            )
        }
    }

    @Test
    fun `manual pause set before opening survives closing`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            harness.ticker.pause()

            component.openExchangePanel()
            assertNotNull(component.exchangePanel.value)

            component.closeExchangePanel()

            assertTrue(
                harness.ticker.calls.none { call -> call == TickerCall.RESUME },
                "resume() must not cancel the manual pause",
            )
            assertTrue(component.paused.value, "the manual pause indication survives closing")
            assertNull(component.exchangePanel.value)
        }
    }

    @Test
    fun `manual pause intent inside the open window survives closing`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            val callsAtOpen = harness.ticker.calls.toList()

            component.togglePause()

            assertEquals(callsAtOpen, harness.ticker.calls, "the intent toggle must not touch the ticker")
            assertTrue(component.paused.value)

            component.closeExchangePanel()

            assertEquals(callsAtOpen, harness.ticker.calls, "the manual intent keeps the pause after closing")
            assertTrue(component.paused.value)

            component.togglePause()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `exchange window does not open while the estate panel is open and the estate panel stays open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            val snapshot = component.state.value

            component.openExchangePanel()

            assertNull(component.exchangePanel.value, "F3 must be a no-op while the estate panel is open")
            assertNotNull(component.estatePanel.value, "the open estate panel stays open")
            assertSame(snapshot, component.state.value)
        }
    }

    @Test
    fun `estate panel does not open while the exchange window is open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            assertNotNull(component.exchangePanel.value)
            val snapshot = component.state.value

            component.openEstatePanel()

            assertNull(component.estatePanel.value, "F4 must be a no-op while the exchange window is open")
            assertNotNull(component.exchangePanel.value, "the open exchange window stays open")
            assertSame(snapshot, component.state.value)
        }
    }

    @Test
    fun `exchange window and bank panel are mutually exclusive`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openBankPanel()
            assertNotNull(component.bankPanel.value)
            component.openExchangePanel()

            assertNull(component.exchangePanel.value, "F3 must be a no-op while the bank panel is open")
            assertNotNull(component.bankPanel.value, "the open bank panel stays open")

            component.closeBankPanel()
            component.openExchangePanel()
            assertNotNull(component.exchangePanel.value)

            component.openBankPanel()

            assertNull(component.bankPanel.value, "the bank panel must not open over the exchange window")
            assertNotNull(component.exchangePanel.value, "the exchange window stays open")
        }
    }

    @Test
    fun `exchange window and secretary window are mutually exclusive`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openSecretaryPanel()
            assertNotNull(component.secretaryPanel.value)
            component.openExchangePanel()

            assertNull(component.exchangePanel.value, "F3 must be a no-op while the secretary window is open")
            assertNotNull(component.secretaryPanel.value, "the open secretary window stays open")

            component.closeSecretaryPanel()
            component.openExchangePanel()
            assertNotNull(component.exchangePanel.value)

            component.openSecretaryPanel()

            assertNull(component.secretaryPanel.value, "the secretary window must not open over the exchange window")
            assertNotNull(component.exchangePanel.value, "the exchange window stays open")
        }
    }

    @Test
    fun `exchange window does not open while a message is open and opens after it is confirmed`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.openExchangePanel()

            assertNull(component.exchangePanel.value, "a message has priority over the exchange window")
            assertNotNull(component.message.value, "the open message stays on top")

            repeat(3) { component.confirmCurrentMessage() }
            assertNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)

            component.openExchangePanel()

            assertNotNull(component.exchangePanel.value, "after the message the window opens normally")
        }
    }

    @Test
    fun `message intercepts input of the open exchange window and keeps it open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            val snapshot = component.state.value

            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)
            assertNotNull(component.exchangePanel.value)
            assertSame(snapshot, component.state.value)

            // Ввод при открытом сообщении подтверждает сообщение, а не окно биржи.
            repeat(3) { component.confirmCurrentMessage() }

            assertNull(component.message.value, "the message queue is confirmed")
            assertNotNull(component.exchangePanel.value, "the exchange window stays open")
            assertSame(snapshot, component.state.value)
            assertTrue(component.paused.value, "the open window keeps the hold after the last message")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `closing the window while a message is open keeps the hold interval`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openExchangePanel()
            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)

            component.closeExchangePanel()

            assertNull(component.exchangePanel.value)
            assertEquals(
                listOf(TickerCall.PAUSE),
                harness.ticker.calls,
                "the message keeps the hold interval open",
            )
            assertTrue(component.paused.value)

            repeat(3) { component.confirmCurrentMessage() }

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `opening and closing the window keep the snapshot and the message queue untouched`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openExchangePanel()
            component.togglePause()
            component.togglePause()
            component.closeExchangePanel()

            assertSame(snapshot, component.state.value, "the window must not change the snapshot")
            assertNull(component.message.value, "the window must not enqueue messages")
            assertNull(component.exchangePanel.value)
        }
    }
}
