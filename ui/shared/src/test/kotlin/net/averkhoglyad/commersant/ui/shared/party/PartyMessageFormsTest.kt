package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.content.YearGreeting
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Инвариант взаимоисключающих форм [PartyMessage] (`game/year-review`, design
 * `add-year-price-charts` §«Сцены графиков — новая форма сообщения единой очереди»):
 * заполнена ровно одна форма; прежние формы и их тесты не меняются, новая форма
 * сцены годового графика добавлена рядом с ними.
 */
class PartyMessageFormsTest {

    private val greetingMessage = PartyMessage(
        title = null,
        line = "",
        yearGreeting = YearGreetingBanner(
            prefix = YearGreeting.BANNER_PREFIX,
            suffix = YearGreeting.BANNER_SUFFIX,
        ),
    )

    private val reportMessage = assertNotNull(
        PayoutReportMessages.from(
            PayoutReport(
                items = listOf(
                    PayoutItem(
                        kind = PayoutKind.INCOME_TAX,
                        amount = BigDecimal("-10.00"),
                        direction = PayoutDirection.WRITE_OFF,
                    ),
                ),
                total = BigDecimal("-10.00"),
            ),
        ),
    )

    private val chartMessage = PartyMessage(
        title = null,
        line = "",
        yearChart = YearChartMessage(
            label = StatusPanel.OIL,
            points = listOf(BigDecimal("30.00"), BigDecimal("31.00")),
        ),
    )

    @Test
    fun `previous forms keep the chart form null`() {
        listOf(
            PartyMessage(title = MonthMessages.HOUSE_TITLE, line = "Вы должны 200"),
            PartyMessage(title = EstateMessages.SORRY, line = ""),
            PartyMessage(title = null, line = "Вклад открыт: 100"),
            reportMessage,
            greetingMessage,
        ).forEach { message ->
            assertNull(message.yearChart, "a previous form must not carry the chart form")
        }
    }

    @Test
    fun `chart form carries only the chart form`() {
        assertNull(chartMessage.title)
        assertEquals("", chartMessage.line)
        assertNull(chartMessage.yearGreeting)
        assertNull(chartMessage.payoutReport)
        assertEquals(StatusPanel.OIL, chartMessage.yearChart?.label)
        assertEquals(listOf(BigDecimal("30.00"), BigDecimal("31.00")), chartMessage.yearChart?.points)
    }

    @Test
    fun `previous forms keep their own fields`() {
        val plain = PartyMessage(title = MonthMessages.HOUSE_TITLE, line = "Вы должны 200")
        assertEquals(MonthMessages.HOUSE_TITLE, plain.title)
        assertEquals("Вы должны 200", plain.line)
        assertNull(plain.yearGreeting)
        assertNull(plain.payoutReport)
        assertNull(plain.yearChart)

        val report = assertNotNull(reportMessage.payoutReport)
        assertEquals(MonthMessages.REPORT_TITLE, report.title)
        assertNull(reportMessage.yearGreeting)
        assertNull(reportMessage.yearChart)

        assertEquals(YearGreeting.BANNER_PREFIX, greetingMessage.yearGreeting?.prefix)
        assertEquals(YearGreeting.BANNER_SUFFIX, greetingMessage.yearGreeting?.suffix)
        assertNull(greetingMessage.payoutReport)
        assertNull(greetingMessage.yearChart)
    }

    @Test
    fun `message without any form is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            PartyMessage(title = null, line = "")
        }
    }

    @Test
    fun `message with several forms is rejected`() {
        val report = reportMessage.payoutReport
        val banner = greetingMessage.yearGreeting
        val chart = chartMessage.yearChart
        assertNotNull(report)
        assertNotNull(banner)
        assertNotNull(chart)

        val invalidMessages = listOf<() -> PartyMessage>(
            { PartyMessage(title = null, line = "", payoutReport = report, yearChart = chart) },
            { PartyMessage(title = null, line = "", yearGreeting = banner, yearChart = chart) },
            { PartyMessage(title = null, line = "", payoutReport = report, yearGreeting = banner) },
            { PartyMessage(title = "Заголовок", line = "Строка", yearChart = chart) },
            { PartyMessage(title = null, line = "Строка", payoutReport = report) },
            { PartyMessage(title = "Заголовок", line = "", yearGreeting = banner) },
        )
        invalidMessages.forEachIndexed { index, create ->
            assertFailsWith<IllegalArgumentException>("combination #$index must be rejected") {
                create()
            }
        }
    }
}
