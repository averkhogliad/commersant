package net.averkhoglyad.commersant.core.domain.time

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class GameCalendarTest {

    @Test
    fun `leap february moves through the 29th`() {
        assertEquals(LocalDate.of(2024, 2, 29), GameCalendar.nextDay(LocalDate.of(2024, 2, 28)))
        assertEquals(LocalDate.of(2024, 3, 1), GameCalendar.nextDay(LocalDate.of(2024, 2, 29)))
    }

    @Test
    fun `non-leap february ends on the 28th`() {
        assertEquals(LocalDate.of(1999, 3, 1), GameCalendar.nextDay(LocalDate.of(1999, 2, 28)))
    }

    @Test
    fun `month lengths are honest`() {
        assertEquals(LocalDate.of(1999, 4, 1), GameCalendar.nextDay(LocalDate.of(1999, 3, 31)))
        assertEquals(LocalDate.of(1999, 6, 1), GameCalendar.nextDay(LocalDate.of(1999, 5, 31)))
        assertEquals(LocalDate.of(1999, 8, 1), GameCalendar.nextDay(LocalDate.of(1999, 7, 31)))
        assertEquals(LocalDate.of(2000, 3, 1), GameCalendar.nextDay(LocalDate.of(2000, 2, 29)))
    }

    @Test
    fun `short month ends on the last day`() {
        assertEquals(LocalDate.of(1999, 5, 1), GameCalendar.nextDay(LocalDate.of(1999, 4, 30)))
    }

    @Test
    fun `end of year turns over to january 1 of the next year`() {
        assertEquals(LocalDate.of(2000, 1, 1), GameCalendar.nextDay(LocalDate.of(1999, 12, 31)))
    }

    @Test
    fun `day of week rotates monday through sunday`() {
        var date = LocalDate.of(1999, 1, 4) // понедельник
        assertEquals(1, date.dayOfWeek.value)

        val rotation = mutableListOf<Int>()
        repeat(7) {
            date = GameCalendar.nextDay(date)
            rotation += date.dayOfWeek.value
        }

        assertEquals(listOf(2, 3, 4, 5, 6, 7, 1), rotation)
    }
}
