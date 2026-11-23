package net.averkhoglyad.commersant.core.ports.random

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SeededRandomSourceTest {

    @Test
    fun `two sources with the same seed produce the same sequences`() {
        val first = SeededRandomSource(seed = 42)
        val second = SeededRandomSource(seed = 42)

        repeat(100) {
            assertEquals(second.nextDouble(), first.nextDouble())
            assertEquals(second.nextInt(0, 100), first.nextInt(0, 100))
        }
    }

    @Test
    fun `different seeds produce different sequences`() {
        val first = SeededRandomSource(seed = 1)
        val second = SeededRandomSource(seed = 2)

        val firstValues = List(10) { first.nextInt(0, 1_000) }
        val secondValues = List(10) { second.nextInt(0, 1_000) }

        assertNotEquals(firstValues, secondValues)
    }
}
