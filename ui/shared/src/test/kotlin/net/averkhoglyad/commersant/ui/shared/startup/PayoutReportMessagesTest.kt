package net.averkhoglyad.commersant.ui.shared.startup

import net.averkhoglyad.commersant.core.domain.content.MonthMessages
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Фабрика сообщения-отчёта о выплатах: одно сообщение на непустой отчёт, подписи из
 * контента ядра, знак списания из знаковой суммы payload и плюс поступления по явному
 * направлению, суммы целыми гроблями, итог как есть; пустой отчёт не создаёт сообщения
 * (spec `game/month-messages`, design `add-month-payout-report` §«Одно сообщение-отчёт
 * в общей очереди UI»).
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
    fun `tax report becomes one message with canonical title and labels`() {
        val message = assertNotNull(PayoutReportMessages.from(taxReport()))

        assertNull(message.title, "the report text lives in the form, not in the generic title")
        assertEquals("", message.line)
        assertNull(message.yearGreeting)

        val report = assertNotNull(message.payoutReport)
        assertEquals(MonthMessages.REPORT_TITLE, report.title)
        assertEquals(
            listOf(
                "${MonthMessages.INCOME_TAX_TITLE} — -100",
                "${MonthMessages.HOUSE_TITLE} — -200",
                "${MonthMessages.LAND_TITLE} — -300",
            ),
            report.items,
        )
        assertEquals("${MonthMessages.TOTAL_TITLE} — -600", report.total)
    }

    @Test
    fun `both bank items use new labels direction signs and the payload total`() {
        val message = assertNotNull(PayoutReportMessages.from(bankReport()))
        val report = assertNotNull(message.payoutReport)

        assertEquals(
            listOf(
                "${MonthMessages.INCOME_TAX_TITLE} — -100",
                "${MonthMessages.DEPOSIT_PAYOUT_TITLE} — +200",
                "${MonthMessages.LOAN_REPAYMENT_TITLE} — -300",
            ),
            report.items,
        )
        assertEquals(
            "${MonthMessages.TOTAL_TITLE} — -200",
            report.total,
            "a negative total is rendered as is",
        )
    }

    @Test
    fun `amounts are whole grobels rounded half up`() {
        val message = assertNotNull(
            PayoutReportMessages.from(
                PayoutReport(
                    items = listOf(
                        item(PayoutKind.HOUSE_BILL, "-100.49", PayoutDirection.WRITE_OFF),
                        item(PayoutKind.INCOME_TAX, "-100.50", PayoutDirection.WRITE_OFF),
                    ),
                    total = BigDecimal("-200.99"),
                ),
            ),
        )
        val report = assertNotNull(message.payoutReport)

        assertEquals(
            listOf(
                "${MonthMessages.HOUSE_TITLE} — -100",
                "${MonthMessages.INCOME_TAX_TITLE} — -101",
            ),
            report.items,
        )
        assertEquals("${MonthMessages.TOTAL_TITLE} — -201", report.total)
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

    private fun taxReport(): PayoutReport =
        PayoutReport(
            items = listOf(
                item(PayoutKind.INCOME_TAX, "-100.00", PayoutDirection.WRITE_OFF),
                item(PayoutKind.HOUSE_BILL, "-200.00", PayoutDirection.WRITE_OFF),
                item(PayoutKind.LAND_BILL, "-300.00", PayoutDirection.WRITE_OFF),
            ),
            total = BigDecimal("-600.00"),
        )

    private fun bankReport(): PayoutReport =
        PayoutReport(
            items = listOf(
                item(PayoutKind.INCOME_TAX, "-100.00", PayoutDirection.WRITE_OFF),
                item(PayoutKind.DEPOSIT_PAYOUT, "200.00", PayoutDirection.RECEIPT),
                item(PayoutKind.LOAN_REPAYMENT, "-300.00", PayoutDirection.WRITE_OFF),
            ),
            total = BigDecimal("-200.00"),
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
