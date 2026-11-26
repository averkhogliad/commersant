package net.averkhoglyad.commersant.core.domain.content

import net.averkhoglyad.commersant.core.domain.event.TaxKind
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Тексты месячных сообщений из контента ядра (spec `add-month-events-ui`, R-MM5):
 * точные строки оригинала, отображение всех видов начисления и границы округления.
 */
class MonthMessagesTest {

    // Строки CS 0000: 01DD «Счет за дом», 01F4 «Счет за землю», 01E9 «Вы должны »

    @Test
    fun `canonical titles keep original strings`() {
        assertEquals("Счет за дом", MonthMessages.HOUSE_TITLE)
        assertEquals("Счет за землю", MonthMessages.LAND_TITLE)
        assertEquals("Вы должны ", MonthMessages.CHARGE_PREFIX)
    }

    @Test
    fun `title maps house charge to canonical title`() {
        assertEquals("Счет за дом", MonthMessages.title(TaxKind.HOUSE))
    }

    @Test
    fun `title maps land charge to canonical title`() {
        assertEquals("Счет за землю", MonthMessages.title(TaxKind.LAND))
    }

    @Test
    fun `title has no canonical header for income tax`() {
        assertNull(MonthMessages.title(TaxKind.INCOME))
    }

    @Test
    fun `title resolves every tax kind`() {
        val expected = mapOf(
            TaxKind.INCOME to null,
            TaxKind.HOUSE to "Счет за дом",
            TaxKind.LAND to "Счет за землю",
        )

        assertEquals(expected, TaxKind.entries.associateWith { MonthMessages.title(it) })
    }

    // Границы округления представления: 200.49 → 200, 200.50 → 201

    @Test
    fun `charge line rounds amount half up to whole groshes`() {
        assertEquals("Вы должны 200", MonthMessages.chargeLine(BigDecimal("200.00")))
        assertEquals("Вы должны 200", MonthMessages.chargeLine(BigDecimal("200.49")))
        assertEquals("Вы должны 201", MonthMessages.chargeLine(BigDecimal("200.50")))
    }

    @Test
    fun `charge line renders zero amount as whole number`() {
        assertEquals("Вы должны 0", MonthMessages.chargeLine(BigDecimal.ZERO))
    }
}
