package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.ui.shared.content.SecretaryMessages
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Координация окна Секретаря в [PartyComponent] (`game/secretary-ui` R10;
 * `game/gui-layout` R11–R13; design `add-secretary-ui` §«Компонент и GUI-хром»).
 *
 * Проверяются интенты входа/выхода, эксклюзивность с банковской панелью, панелью
 * имущества и сообщением, приоритет сообщения и синхронизация единого интервала
 * удержания: закрытие окна не снимает общую паузу, пока открыта другая сцена.
 * Содержимое окна (сводка и журнал) построено компонентом sec3 и в этом классе
 * проверяется только шов координации: окно читает текущий снимок партии.
 */
class SecretaryCoordinationTest {

    @Test
    fun `window starts closed and intents before opening are no-ops`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            assertNull(component.secretaryPanel.value)

            component.closeSecretaryPanel()

            assertNull(component.secretaryPanel.value)
            assertEquals(emptyList(), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `opening shows the window from the current snapshot and pauses once`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openSecretaryPanel()

            val panel = assertNotNull(component.secretaryPanel.value)
            assertEquals(snapshot.player.name, panel.summary.name)
            assertEquals(PartyMoneyFormat.formatGrobels(snapshot.player.balance), panel.summary.balance)
            assertEquals(snapshot.date, panel.summary.date)
            assertEquals(
                listOf(SecretaryRowKind.BIRTHDAY, SecretaryRowKind.HEATING),
                panel.rows.map { row -> row.kind },
                "the start snapshot keeps the birthday and heating rows",
            )
            assertEquals(SecretaryMessages.KIND_BIRTHDAY, panel.rows.first().title)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
            assertTrue(component.paused.value)

            component.closeSecretaryPanel()

            assertNull(component.secretaryPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `repeated opening and closing are no-ops and cycles keep working`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openSecretaryPanel()
            val panel = assertNotNull(component.secretaryPanel.value)
            component.openSecretaryPanel()
            assertSame(panel, component.secretaryPanel.value, "the second open is a no-op")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.closeSecretaryPanel()
            component.closeSecretaryPanel()
            assertNull(component.secretaryPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)

            component.openSecretaryPanel()
            assertNotNull(component.secretaryPanel.value, "the window opens again after closing")
            assertEquals(
                listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE),
                harness.ticker.calls,
            )
        }
    }

    @Test
    fun `secretary window and bank panel are mutually exclusive`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openBankPanel()
            assertNotNull(component.bankPanel.value)
            component.openSecretaryPanel()

            assertNull(component.secretaryPanel.value, "F9 must be a no-op while the bank panel is open")
            assertNotNull(component.bankPanel.value, "the open bank panel stays open")

            component.closeBankPanel()
            component.openSecretaryPanel()
            assertNotNull(component.secretaryPanel.value)

            component.openBankPanel()

            assertNull(component.bankPanel.value, "the bank panel must not open over the secretary window")
            assertNotNull(component.secretaryPanel.value, "the secretary window stays open")
        }
    }

    @Test
    fun `secretary window and estate panel are mutually exclusive`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openEstatePanel()
            assertNotNull(component.estatePanel.value)
            component.openSecretaryPanel()

            assertNull(component.secretaryPanel.value, "F9 must be a no-op while the estate panel is open")
            assertNotNull(component.estatePanel.value, "the open estate panel stays open")

            component.closeEstatePanel()
            component.openSecretaryPanel()
            assertNotNull(component.secretaryPanel.value)

            component.openEstatePanel()

            assertNull(component.estatePanel.value, "the estate panel must not open over the secretary window")
            assertNotNull(component.secretaryPanel.value, "the secretary window stays open")
        }
    }

    @Test
    fun `secretary window does not open while a message is open and opens after it is confirmed`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.openSecretaryPanel()

            assertNull(component.secretaryPanel.value, "a message has priority over the secretary window")
            assertNotNull(component.message.value, "the open message stays on top")

            repeat(3) { component.confirmCurrentMessage() }
            assertNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)

            component.openSecretaryPanel()

            assertNotNull(component.secretaryPanel.value, "after the message the window opens normally")
        }
    }

    @Test
    fun `closing the window while a message is open keeps the hold interval`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openSecretaryPanel()
            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)

            component.closeSecretaryPanel()

            assertNull(component.secretaryPanel.value)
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
    fun `toggle pause inside the window only flips the manual intent`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openSecretaryPanel()
            val callsAtOpen = harness.ticker.calls.toList()

            component.togglePause()

            assertEquals(callsAtOpen, harness.ticker.calls, "the toggle must not touch the ticker")
            assertTrue(component.paused.value)

            component.closeSecretaryPanel()

            assertEquals(callsAtOpen, harness.ticker.calls, "the manual intent keeps the pause")
            assertTrue(component.paused.value)

            component.togglePause()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `manual pause set before opening the window survives closing`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            harness.ticker.pause()

            component.openSecretaryPanel()
            component.closeSecretaryPanel()

            assertTrue(
                harness.ticker.calls.none { call -> call == TickerCall.RESUME },
                "resume() must not cancel the manual pause",
            )
            assertTrue(component.paused.value)
            assertNull(component.secretaryPanel.value)
        }
    }

    @Test
    fun `opening and closing the window keep the snapshot and do not call the engine`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openSecretaryPanel()
            component.togglePause()
            component.togglePause()
            component.closeSecretaryPanel()

            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
        }
    }
}
