package net.averkhoglyad.commersant.ui.shared.party

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Единый интервал удержания паузы без Decompose: открытие/закрытие по состояниям сцен,
 * намерение ручной паузы и границы смены состояний (design `refactor-party-machinery` D2,
 * ADR 0007 §3.5, ADR 0009 §3.3).
 */
class PauseHoldComponentTest {

    @Test
    fun `starts closed and reconcile with an open scene pauses once`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)

        assertFalse(hold.isOpen)
        assertEquals(emptyList(), ticker.calls)

        hold.reconcile(anySceneOpen = true)
        hold.reconcile(anySceneOpen = true)

        assertTrue(hold.isOpen)
        assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
        assertTrue(ticker.paused.value)
    }

    @Test
    fun `interval is already open when the ticker pause intent is issued`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)
        val openAtPause = mutableListOf<Boolean>()
        ticker.onPause = { openAtPause += hold.isOpen }

        hold.reconcile(anySceneOpen = true)

        assertEquals(listOf(true), openAtPause)
    }

    @Test
    fun `reconcile without open scenes closes the interval and resumes once`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)

        hold.reconcile(anySceneOpen = true)
        hold.reconcile(anySceneOpen = false)
        hold.reconcile(anySceneOpen = false)

        assertFalse(hold.isOpen)
        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
        assertFalse(ticker.paused.value)
    }

    @Test
    fun `reconcile without open scenes on a closed interval is a no-op`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)

        hold.reconcile(anySceneOpen = false)

        assertFalse(hold.isOpen)
        assertEquals(emptyList(), ticker.calls)
    }

    @Test
    fun `manual pause before opening survives closing the interval`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)

        ticker.pause()
        hold.reconcile(anySceneOpen = true)
        hold.reconcile(anySceneOpen = false)

        assertFalse(hold.isOpen)
        assertTrue(ticker.calls.none { it == TickerCall.RESUME }, "closing must not cancel manual pause")
        assertTrue(ticker.paused.value)
    }

    @Test
    fun `manual intent switched on inside the interval keeps the ticker paused after closing`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)

        hold.reconcile(anySceneOpen = true)
        hold.toggleManualIntent()
        hold.reconcile(anySceneOpen = false)

        assertTrue(ticker.calls.none { it == TickerCall.RESUME }, "the switched-on intent keeps the pause")
        assertTrue(ticker.paused.value)
    }

    @Test
    fun `manual intent switched off inside the interval resumes exactly once after closing`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)

        ticker.pause()
        hold.reconcile(anySceneOpen = true)
        val callsAtOpen = ticker.calls.toList()

        hold.toggleManualIntent()

        assertEquals(callsAtOpen, ticker.calls, "toggle inside the interval must not touch the ticker")
        assertTrue(ticker.paused.value)

        hold.reconcile(anySceneOpen = false)

        assertEquals(1, ticker.calls.count { it == TickerCall.RESUME })
        assertFalse(ticker.paused.value, "the switched-off intent applies after the interval closes")
    }

    @Test
    fun `toggle manual intent outside the interval does not touch the ticker`() {
        val ticker = PartyTestTicker()
        val hold = PauseHoldComponent(ticker)

        hold.toggleManualIntent()

        assertFalse(hold.isOpen)
        assertEquals(emptyList(), ticker.calls)

        hold.reconcile(anySceneOpen = true)
        hold.reconcile(anySceneOpen = false)

        assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
    }
}
