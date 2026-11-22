package net.averkhoglyad.commersant.core.application.loop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TickAccumulatorTest {

    @Test
    fun `accumulates whole ticks and keeps remainder`() {
        val accumulator = TickAccumulator(tickDurationMillis = 100)

        assertEquals(2, accumulator.advance(250))
        assertEquals(50, accumulator.remainderMillis)
    }

    @Test
    fun `accumulates remainder across calls without drift`() {
        val accumulator = TickAccumulator(tickDurationMillis = 100)

        assertEquals(0, accumulator.advance(60))
        assertEquals(1, accumulator.advance(60))
        assertEquals(20, accumulator.remainderMillis)
        assertEquals(3, accumulator.advance(300))
        assertEquals(20, accumulator.remainderMillis)
    }

    @Test
    fun `reset drops remainder`() {
        val accumulator = TickAccumulator(tickDurationMillis = 100)
        accumulator.advance(90)

        accumulator.reset()

        assertEquals(0, accumulator.remainderMillis)
        assertEquals(0, accumulator.advance(90))
    }

    @Test
    fun `rejects non-positive tick duration`() {
        assertFailsWith<IllegalArgumentException> {
            TickAccumulator(tickDurationMillis = 0)
        }
    }

    @Test
    fun `rejects negative delta`() {
        val accumulator = TickAccumulator(tickDurationMillis = 100)

        assertFailsWith<IllegalArgumentException> {
            accumulator.advance(-1)
        }
    }
}
