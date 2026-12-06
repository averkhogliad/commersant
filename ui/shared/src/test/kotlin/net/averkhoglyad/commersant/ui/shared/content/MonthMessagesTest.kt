package net.averkhoglyad.commersant.ui.shared.content

import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * Тексты месячных сообщений и отчёта о выплатах из контент-слоя общего UI-модуля (spec
 * `add-month-payout-report`): точные строки оригинала и новых констант, отображение
 * всех видов начисления и статьи отчёта, границы округления.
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

    // Строки CS 0000 §14.1: 0189 «С Вас за прошлый месяц - » (заголовок без дефиса
    // и завершающего пробела — осознанное отклонение), 01A3 «Налоговая инспекция»

    @Test
    fun `report strings keep canonical and new content values`() {
        assertEquals("С Вас за прошлый месяц", MonthMessages.REPORT_TITLE)
        assertEquals("Налоговая инспекция", MonthMessages.INCOME_TAX_TITLE)
        assertEquals("Выплата вклада", MonthMessages.DEPOSIT_PAYOUT_TITLE)
        assertEquals("Погашение кредита", MonthMessages.LOAN_REPAYMENT_TITLE)
        assertEquals("Итого", MonthMessages.TOTAL_TITLE)
    }

    @Test
    fun `report title is exact approved value without hyphen and trailing space`() {
        assertEquals("С Вас за прошлый месяц", MonthMessages.REPORT_TITLE)
        assertFalse(MonthMessages.REPORT_TITLE.endsWith(" "))
        assertFalse('-' in MonthMessages.REPORT_TITLE)
    }

    @Test
    fun `payout label resolves every payout kind`() {
        val expected = mapOf(
            PayoutKind.INCOME_TAX to "Налоговая инспекция",
            PayoutKind.HOUSE_BILL to "Счет за дом",
            PayoutKind.LAND_BILL to "Счет за землю",
            PayoutKind.DEPOSIT_PAYOUT to "Выплата вклада",
            PayoutKind.LOAN_REPAYMENT to "Погашение кредита",
        )

        assertEquals(expected, PayoutKind.entries.associateWith { MonthMessages.payoutLabel(it) })
    }

    @Test
    fun `payout label reuses existing bill titles`() {
        assertEquals(MonthMessages.HOUSE_TITLE, MonthMessages.payoutLabel(PayoutKind.HOUSE_BILL))
        assertEquals(MonthMessages.LAND_TITLE, MonthMessages.payoutLabel(PayoutKind.LAND_BILL))
    }

    @Test
    fun `bill titles are declared once`() {
        val stringConstants = MonthMessages::class.java.declaredFields
            .filter { field -> field.type == String::class.java }
            .associate { field -> field.name to field.get(null) as String }

        assertEquals(
            listOf("HOUSE_TITLE"),
            stringConstants.filterValues { value -> value == "Счет за дом" }.keys.toList(),
        )
        assertEquals(
            listOf("LAND_TITLE"),
            stringConstants.filterValues { value -> value == "Счет за землю" }.keys.toList(),
        )
    }

    @Test
    fun `payout labels are distinct per kind`() {
        val labels = PayoutKind.entries.map { kind -> MonthMessages.payoutLabel(kind) }

        assertEquals(labels.size, labels.toSet().size)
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
