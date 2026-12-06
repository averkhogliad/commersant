package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Фабрика сообщения-отчёта о расходах: одно сообщение на непустой отчёт, подписи из
 * контент-слоя общего UI-модуля, суммы положительными целыми гроблями с разделителем
 * тысяч, итог — пара «Итого» и абсолютная сумма; пустой или полностью нулевой отчёт не
 * создаёт сообщения, а существующий формат без группировки не меняется (spec
 * `game/month-messages`, design `polish-month-report` §«Сообщение-отчёт как
 * структурированные строки», R7).
 */
class PayoutReportMessagesTest {

    @Test
    fun `empty report produces no message`() {
        assertNull(PayoutReportMessages.from(PayoutReport()))
        assertNull(
            PayoutReportMessages.from(
                PayoutReport(items = emptyList(), total = BigDecimal("-100.00")),
            ),
        )
    }

    @Test
    fun `report with only zero rounded lines produces no message`() {
        val report = PayoutReport(
            items = listOf(
                item(PayoutKind.INCOME_TAX, "-0.49", PayoutDirection.WRITE_OFF),
                item(PayoutKind.HOUSE_BILL, "0.00", PayoutDirection.WRITE_OFF),
            ),
            total = BigDecimal("0.00"),
        )

        assertNull(PayoutReportMessages.from(report))
    }

    @Test
    fun `tax report becomes structured lines with canonical labels and positive amounts`() {
        val message = assertNotNull(PayoutReportMessages.from(taxReport()))

        assertNull(message.title, "the report text lives in the form, not in the generic title")
        assertEquals("", message.line)
        assertNull(message.yearGreeting)

        val report = assertNotNull(message.payoutReport)
        assertEquals(MonthMessages.REPORT_TITLE, report.title)
        assertEquals(
            listOf(
                line(MonthMessages.INCOME_TAX_TITLE, "100"),
                line(MonthMessages.HOUSE_TITLE, "200"),
                line(MonthMessages.LAND_TITLE, "300"),
            ),
            report.items,
        )
        assertEquals(line(MonthMessages.TOTAL_TITLE, "600"), report.total)
        assertFalse(
            report.items.any { row -> row.amount.startsWith("+") || row.amount.startsWith("-") },
            "report amounts carry no direction sign",
        )
    }

    @Test
    fun `zero rounded lines are dropped while boundary half up stays visible`() {
        val report = PayoutReport(
            items = listOf(
                item(PayoutKind.INCOME_TAX, "-100.49", PayoutDirection.WRITE_OFF),
                item(PayoutKind.HOUSE_BILL, "-0.49", PayoutDirection.WRITE_OFF),
                item(PayoutKind.LAND_BILL, "-100.50", PayoutDirection.WRITE_OFF),
            ),
            total = BigDecimal("-201.00"),
        )

        val message = assertNotNull(PayoutReportMessages.from(report))
        val structured = assertNotNull(message.payoutReport)

        assertEquals(
            listOf(
                line(MonthMessages.INCOME_TAX_TITLE, "100"),
                line(MonthMessages.LAND_TITLE, "101"),
            ),
            structured.items,
        )
        assertEquals(line(MonthMessages.TOTAL_TITLE, "201"), structured.total)
    }

    @Test
    fun `amounts use a positive thousands separator`() {
        val report = PayoutReport(
            items = listOf(item(PayoutKind.INCOME_TAX, "-1234567.00", PayoutDirection.WRITE_OFF)),
            total = BigDecimal("-1234567.00"),
        )

        val message = assertNotNull(PayoutReportMessages.from(report))
        val structured = assertNotNull(message.payoutReport)

        assertEquals(listOf(line(MonthMessages.INCOME_TAX_TITLE, "1 234 567")), structured.items)
        assertEquals(line(MonthMessages.TOTAL_TITLE, "1 234 567"), structured.total)
    }

    @Test
    fun `grouped format prints positive whole grobels with spaces every three digits`() {
        assertEquals("1 000", PartyMoneyFormat.formatGrobelsGrouped(BigDecimal("1000")))
        assertEquals("1 234 567", PartyMoneyFormat.formatGrobelsGrouped(BigDecimal("1234567.00")))
        assertEquals("1 000 000", PartyMoneyFormat.formatGrobelsGrouped(BigDecimal("1000000")))
        assertEquals("999", PartyMoneyFormat.formatGrobelsGrouped(BigDecimal("999.49")))
        assertEquals("1 001", PartyMoneyFormat.formatGrobelsGrouped(BigDecimal("-1000.50")))
        assertEquals("0", PartyMoneyFormat.formatGrobelsGrouped(BigDecimal("-0.49")))
    }

    @Test
    fun `grouped format is independent of the default locale`() {
        val default = Locale.getDefault()
        try {
            listOf("de-DE", "fr-FR", "ru-RU", "en-US").forEach { tag ->
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals(
                    "1 234 567",
                    PartyMoneyFormat.formatGrobelsGrouped(BigDecimal("1234567")),
                    "grouped format must not depend on the $tag locale",
                )
            }
        } finally {
            Locale.setDefault(default)
        }
    }

    @Test
    fun `existing grobels format keeps the ungrouped view`() {
        assertEquals("400", PartyMoneyFormat.formatGrobels(BigDecimal("400.00")))
        assertEquals("1234567", PartyMoneyFormat.formatGrobels(BigDecimal("1234567.00")))
        assertEquals("-101", PartyMoneyFormat.formatGrobels(BigDecimal("-100.50")))
    }

    @Test
    fun `previous message forms keep a null report form`() {
        val plain = PartyMessage(title = MonthMessages.HOUSE_TITLE, line = "Вы должны 200")
        assertNull(plain.payoutReport)
        assertNull(plain.yearGreeting)

        val greeting = PartyMessage(
            title = null,
            line = "",
            yearGreeting = YearGreetingBanner(prefix = "С Новым ", suffix = " Годом!"),
        )
        assertNull(greeting.payoutReport)
    }

    private fun line(label: String, amount: String): PayoutReportLine =
        PayoutReportLine(label = label, amount = amount)

    private fun taxReport(): PayoutReport =
        PayoutReport(
            items = listOf(
                item(PayoutKind.INCOME_TAX, "-100.00", PayoutDirection.WRITE_OFF),
                item(PayoutKind.HOUSE_BILL, "-200.00", PayoutDirection.WRITE_OFF),
                item(PayoutKind.LAND_BILL, "-300.00", PayoutDirection.WRITE_OFF),
            ),
            total = BigDecimal("-600.00"),
        )

    private fun item(
        kind: PayoutKind,
        amount: String,
        direction: PayoutDirection,
    ): PayoutItem =
        PayoutItem(
            kind = kind,
            amount = BigDecimal(amount),
            direction = direction,
        )
}
