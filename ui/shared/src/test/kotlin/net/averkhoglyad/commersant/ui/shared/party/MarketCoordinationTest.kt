package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Координация окна рынка в [PartyComponent] (`game/market-ui`, требования «Вход в окно
 * рынка и выход», «Эксклюзивность окна рынка и приоритет сообщения», «Клавиши окна
 * рынка»; design `add-market-purchase-ui` §«Интеграция в движок партийного экрана»):
 * вход/выход, пауза через единый интервал удержания с сохранением ручной, эксклюзивность
 * с банком, имуществом, биржей, Секретарём и сообщением, приоритет сообщения, шаги
 * подтверждения/страховки и инвариантность снимка до вызова движка.
 */
class MarketCoordinationTest {

    @Test
    fun `window starts closed and intents before opening are no-ops`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            assertNull(component.marketPanel.value)

            component.closeMarketPanel()
            component.selectMarketOffer(CAR_OFFER_KEY)
            component.confirmMarketStep()
            component.cancelMarketStep()

            assertNull(component.marketPanel.value)
            assertSame(snapshot, component.state.value)
            assertEquals(emptyList(), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `opening the window pauses time once and closing resumes it once`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openMarketPanel()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
            assertTrue(component.paused.value)
            assertEquals(snapshot.date, component.state.value.date)
            assertSame(snapshot, component.state.value, "opening the window must not change the snapshot")

            component.closeMarketPanel()

            assertNull(component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value, "closing resumes time when there was no manual pause")
            assertSame(snapshot, component.state.value, "closing the window must not change the snapshot")
        }
    }

    @Test
    fun `repeated opening and closing are no-ops and cycles keep working`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openMarketPanel()
            val panel = assertNotNull(component.marketPanel.value)
            component.openMarketPanel()
            assertSame(panel, component.marketPanel.value, "the second open is a no-op")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.closeMarketPanel()
            component.closeMarketPanel()
            assertNull(component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)

            component.openMarketPanel()
            assertNotNull(component.marketPanel.value, "the window opens again after closing")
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

            component.openMarketPanel()
            assertNotNull(component.marketPanel.value)

            component.closeMarketPanel()

            assertTrue(
                harness.ticker.calls.none { call -> call == TickerCall.RESUME },
                "resume() must not cancel the manual pause",
            )
            assertTrue(component.paused.value, "the manual pause indication survives closing")
            assertNull(component.marketPanel.value)
        }
    }

    @Test
    fun `manual pause intent inside the open window survives closing`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            val callsAtOpen = harness.ticker.calls.toList()

            component.togglePause()

            assertEquals(callsAtOpen, harness.ticker.calls, "the intent toggle must not touch the ticker")
            assertTrue(component.paused.value)

            component.closeMarketPanel()

            assertEquals(callsAtOpen, harness.ticker.calls, "the manual intent keeps the pause after closing")
            assertTrue(component.paused.value)

            component.togglePause()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `market window does not open while the estate panel is open and the estate panel stays open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openEstatePanel()
            val snapshot = component.state.value

            component.openMarketPanel()

            assertNull(component.marketPanel.value, "F2 must be a no-op while the estate panel is open")
            assertNotNull(component.estatePanel.value, "the open estate panel stays open")
            assertSame(snapshot, component.state.value)
        }
    }

    @Test
    fun `bank panel does not open while the market window is open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            assertNotNull(component.marketPanel.value)
            val snapshot = component.state.value

            component.openBankPanel()

            assertNull(component.bankPanel.value, "F1 must be a no-op while the market window is open")
            assertNotNull(component.marketPanel.value, "the open market window stays open")
            assertSame(snapshot, component.state.value)
        }
    }

    @Test
    fun `estate panel does not open while the market window is open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            assertNotNull(component.marketPanel.value)
            val snapshot = component.state.value

            component.openEstatePanel()

            assertNull(component.estatePanel.value, "F4 must be a no-op while the market window is open")
            assertNotNull(component.marketPanel.value, "the open market window stays open")
            assertSame(snapshot, component.state.value)
        }
    }

    @Test
    fun `market window and bank panel are mutually exclusive`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openBankPanel()
            assertNotNull(component.bankPanel.value)
            component.openMarketPanel()

            assertNull(component.marketPanel.value, "F2 must be a no-op while the bank panel is open")
            assertNotNull(component.bankPanel.value, "the open bank panel stays open")

            component.closeBankPanel()
            component.openMarketPanel()
            assertNotNull(component.marketPanel.value)

            component.openBankPanel()

            assertNull(component.bankPanel.value, "the bank panel must not open over the market window")
            assertNotNull(component.marketPanel.value, "the market window stays open")
        }
    }

    @Test
    fun `market window is mutually exclusive with exchange and secretary windows`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openExchangePanel()
            component.openMarketPanel()
            assertNull(component.marketPanel.value)
            assertNotNull(component.exchangePanel.value)
            component.closeExchangePanel()

            component.openSecretaryPanel()
            component.openMarketPanel()
            assertNull(component.marketPanel.value)
            assertNotNull(component.secretaryPanel.value)
            component.closeSecretaryPanel()

            component.openMarketPanel()
            component.openExchangePanel()
            component.openSecretaryPanel()
            assertNull(component.exchangePanel.value)
            assertNull(component.secretaryPanel.value)
            assertNotNull(component.marketPanel.value)
        }
    }

    @Test
    fun `market window does not open while a message is open and opens after it is confirmed`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.openMarketPanel()

            assertNull(component.marketPanel.value, "a message has priority over the market window")
            assertNotNull(component.message.value, "the open message stays on top")

            repeat(3) { component.confirmCurrentMessage() }
            assertNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)

            component.openMarketPanel()

            assertNotNull(component.marketPanel.value, "after the message the window opens normally")
        }
    }

    @Test
    fun `message intercepts input of the open market window and keeps its step`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            component.selectMarketOffer(CAR_OFFER_KEY)
            component.confirmMarketStep()
            val stepBefore = assertNotNull(component.marketPanel.value)
            assertEquals(
                MarketStep.Insurance(LevelAsset.CAR, CAR_OFFER_KEY, "3300"),
                stepBefore.step,
            )
            val snapshot = component.state.value

            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)
            assertEquals(stepBefore, component.marketPanel.value)
            assertSame(snapshot, component.state.value)

            // Ввод при открытом сообщении подтверждает сообщение, а не шаг окна рынка.
            repeat(3) { component.confirmCurrentMessage() }

            assertNull(component.message.value, "the message queue is confirmed")
            assertNotNull(component.marketPanel.value, "the market window stays open")
            assertEquals(stepBefore, component.marketPanel.value, "the open step is not advanced")
            assertSame(snapshot, component.state.value)
            assertTrue(component.paused.value, "the open window keeps the hold after the last message")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `closing the window while a message is open keeps the hold interval`() {
        PartyTestHarness().use { harness ->
            val component = harness.component

            component.openMarketPanel()
            harness.emitEvent(YearClosed(closedYear = 1999))
            assertNotNull(component.message.value)

            component.closeMarketPanel()

            assertNull(component.marketPanel.value)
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
    fun `confirmation step opens insurance and Esc by steps returns to sections without calling the engine`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            val snapshot = component.state.value

            component.selectMarketOffer(CAR_OFFER_KEY)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, CAR_OFFER_KEY, "3300"),
                component.marketPanel.value?.step,
            )
            assertSame(snapshot, component.state.value, "opening the confirmation step must not change the snapshot")

            component.confirmMarketStep()
            assertEquals(
                MarketStep.Insurance(LevelAsset.CAR, CAR_OFFER_KEY, "3300"),
                component.marketPanel.value?.step,
            )
            assertSame(snapshot, component.state.value, "opening the insurance step must not change the snapshot")
            assertNull(component.message.value, "steps before the engine call must not enqueue messages")

            component.cancelMarketStep()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step, "Esc on a step cancels the step")
            assertNotNull(component.marketPanel.value, "Esc on a step keeps the market window open")
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertTrue(component.paused.value, "the open window keeps the hold interval")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `Enter without a step does not call a trade or change the snapshot`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            val panel = assertNotNull(component.marketPanel.value)
            val snapshot = component.state.value

            component.confirmMarketStep()

            assertSame(panel, component.marketPanel.value, "Enter on sections is a no-op")
            assertEquals(MarketStep.Sections, component.marketPanel.value?.step)
            assertSame(snapshot, component.state.value, "Enter without a step must not change the snapshot")
            assertNull(component.message.value, "Enter without a step must not enqueue messages")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `selection keys while a step is open are ignored and keep the snapshot`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            val snapshot = component.state.value
            component.selectMarketOffer(CAR_OFFER_KEY)
            val confirmation = component.marketPanel.value

            component.selectMarketOffer(HOUSE_OFFER_KEY)

            assertSame(confirmation, component.marketPanel.value)
            assertSame(snapshot, component.state.value)

            component.confirmMarketStep()
            val insurance = component.marketPanel.value

            component.selectMarketOffer(HOUSE_OFFER_KEY)

            assertSame(insurance, component.marketPanel.value)
            assertSame(snapshot, component.state.value)
        }
    }

    @Test
    fun `opening closing and steps keep the snapshot and the message queue untouched`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openMarketPanel()
            component.selectMarketOffer(HOUSE_OFFER_KEY)
            component.confirmMarketStep()
            component.cancelMarketStep()
            component.closeMarketPanel()

            assertSame(snapshot, component.state.value, "the market window must not change the snapshot")
            assertNull(component.message.value, "the market window must not enqueue messages")
            assertNull(component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
        }
    }
}

private const val CAR_OFFER_KEY = "car.moskvich-2141"
private const val HOUSE_OFFER_KEY = "property.02"
