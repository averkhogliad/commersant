package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.averkhoglyad.commersant.core.ports.clock.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Фиктивный монотонный источник времени, управляемый тестом. */
private class FakeClock(var now: Long = 1_000) : Clock {
    override fun monotonicMillis(): Long = now
}

class MonotonicGameTickerTest {

    // 3.1 Дельта = фактически прошедшее время, конфление одним слотом

    @Test
    fun `delta equals elapsed of injected monotonic source per quantum`() = runTest {
        val clock = FakeClock()
        val ticker = MonotonicGameTicker(clock = clock, scope = backgroundScope)

        val received = mutableListOf<Long>()
        backgroundScope.launch { ticker.deltas.collect { received += it } }
        runCurrent()
        assertEquals(0, received.size)

        clock.now = 1_025
        advanceTimeBy(25)
        runCurrent()
        assertEquals(listOf(25L), received)

        clock.now = 1_050
        advanceTimeBy(25)
        runCurrent()
        assertEquals(listOf(25L, 25L), received)
    }

    @Test
    fun `long consumer stall is compressed into single delta of all elapsed time`() = runTest {
        val clock = FakeClock()
        val ticker = MonotonicGameTicker(clock = clock, scope = backgroundScope)

        val received = mutableListOf<Long>()
        val stall = CompletableDeferred<Unit>()
        backgroundScope.launch {
            ticker.deltas.collect { delta ->
                received += delta
                if (received.size == 1) stall.await()
            }
        }
        runCurrent()

        clock.now = 1_025
        advanceTimeBy(25)
        runCurrent()
        assertEquals(listOf(25L), received)

        // Потребитель стоит: ещё 300 мс активного времени за один шаг источника
        clock.now = 1_325
        advanceTimeBy(300)
        runCurrent()
        assertEquals(1, received.size)

        stall.complete(Unit)
        runCurrent()

        assertEquals(listOf(25L, 300L), received)
    }

    // Факт паузы — наблюдаемое состояние тикера (review `add-gui-layout`, minor 3)

    @Test
    fun `paused state is observable and mirrors pause and resume`() = runTest {
        val ticker = MonotonicGameTicker(clock = FakeClock(), scope = backgroundScope)

        assertFalse(ticker.paused.value)

        ticker.pause()
        assertTrue(ticker.paused.value)

        ticker.resume()
        assertFalse(ticker.paused.value)
    }

    // 3.2 Пауза перезадаёт базу отсчёта

    @Test
    fun `paused time does not get into deltas after resume`() = runTest {
        val clock = FakeClock()
        val ticker = MonotonicGameTicker(clock = clock, scope = backgroundScope)

        val received = mutableListOf<Long>()
        val stall = CompletableDeferred<Unit>()
        backgroundScope.launch {
            ticker.deltas.collect { delta ->
                received += delta
                if (received.size == 1) stall.await()
            }
        }
        runCurrent()

        clock.now = 1_025
        advanceTimeBy(25)
        runCurrent()
        assertEquals(listOf(25L), received)

        ticker.pause()
        clock.now = 6_025 // произвольная пауза — 5 с паузного времени
        advanceTimeBy(200)
        runCurrent()
        assertEquals(1, received.size)

        ticker.resume()
        clock.now = 6_050
        advanceTimeBy(25)
        runCurrent()

        assertEquals(1, received.size) // паузный зазор сжат: ждёт одна следующая дельта

        stall.complete(Unit)
        runCurrent()

        assertEquals(listOf(25L, 25L), received)
    }

    @Test
    fun `rejects non-positive period`() {
        assertFailsWith<IllegalArgumentException> {
            MonotonicGameTicker(
                clock = FakeClock(),
                scope = CoroutineScope(EmptyCoroutineContext),
                periodMillis = 0,
            )
        }
    }
}
