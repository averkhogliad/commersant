package net.averkhoglyad.commersant.core.domain.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Тексты годового баннера из контента ядра (spec `add-year-events-ui`, требование
 * «Текст поздравления из контента ядра»): точные строки оригинала и отсутствие числа года.
 */
class YearGreetingTest {

    // Строки CS 0ab6: 190C «С Новым », 1915 « Годом!»

    @Test
    fun `banner parts keep canonical strings`() {
        assertEquals("С Новым ", YearGreeting.BANNER_PREFIX)
        assertEquals(" Годом!", YearGreeting.BANNER_SUFFIX)
    }

    @Test
    fun `banner parts keep canonical boundary spaces`() {
        assertTrue(YearGreeting.BANNER_PREFIX.endsWith(" "))
        assertTrue(YearGreeting.BANNER_SUFFIX.startsWith(" "))
    }

    @Test
    fun `banner parts contain no year number`() {
        assertFalse(YearGreeting.BANNER_PREFIX.any { it.isDigit() })
        assertFalse(YearGreeting.BANNER_SUFFIX.any { it.isDigit() })
    }
}
