package net.averkhoglyad.commersant.core.domain.event

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import java.math.BigDecimal
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Типы событий смены месяца (change `add-month-events`, R-M4, R-M5b, R-M5c) и года
 * (change `add-year-events`, R-Y4): payload структурирован, денежные поля —
 * `BigDecimal`, текстов и ссылок на UI нет.
 *
 * Отчёт о выплатах (change `add-month-payout-report`, R1): пункты и итог — типизированные
 * данные события без текстов, суммы — денежный `BigDecimal` scale 2.
 */
class GameEventTest {

    private fun monthClosed(): MonthClosed = MonthClosed(
        closedMonth = YearMonth.of(1999, 4),
        estate = Estate(
            car = OwnedAsset(
                key = AssetKeyCatalog.carKey(3),
                value = BigDecimal("20000.00"),
                insurance = AssetInsurance(insured = false, coveragePercent = 80),
            ),
            house = OwnedAsset(
                key = AssetKeyCatalog.houseKey(3),
                value = BigDecimal("10000.00"),
                insurance = AssetInsurance(insured = true, coveragePercent = 90),
            ),
            oil = 200.0,
            land = 75.0,
        ),
        taxes = listOf(
            TaxCharge(TaxKind.INCOME, BigDecimal("100.00")),
            TaxCharge(TaxKind.HOUSE, BigDecimal("200.00")),
            TaxCharge(TaxKind.LAND, BigDecimal("50.00")),
        ),
        bankUpdate = BankUpdate(
            deposits = MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
            loans = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
        ),
        priceUpdates = listOf(
            PriceUpdate(PriceAsset.LAND, BigDecimal("250.00"), BigDecimal("262.50")),
            PriceUpdate(PriceAsset.OIL, BigDecimal("30.00"), BigDecimal("31.50")),
        ),
        payoutReport = PayoutReport(
            items = listOf(
                PayoutItem(PayoutKind.INCOME_TAX, BigDecimal("-100.00"), PayoutDirection.WRITE_OFF),
                PayoutItem(PayoutKind.HOUSE_BILL, BigDecimal("-200.00"), PayoutDirection.WRITE_OFF),
                PayoutItem(PayoutKind.LAND_BILL, BigDecimal("-50.00"), PayoutDirection.WRITE_OFF),
            ),
            total = BigDecimal("-350.00"),
        ),
    )

    @Test
    fun `month closed is a game event`() {
        val event: GameEvent = monthClosed()

        assertEquals(MonthClosed::class, event::class)
    }

    @Test
    fun `month closed carries closed month and ordered charges`() {
        val event = monthClosed()

        assertEquals(YearMonth.of(1999, 4), event.closedMonth)
        assertEquals(
            listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND),
            event.taxes.map { charge -> charge.kind },
        )
        assertEquals(
            listOf(BigDecimal("100.00"), BigDecimal("200.00"), BigDecimal("50.00")),
            event.taxes.map { charge -> charge.amount },
        )
    }

    @Test
    fun `month closed carries bank update with previous and current amounts`() {
        val event = monthClosed()

        assertEquals(
            MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
            event.bankUpdate.deposits,
        )
        assertEquals(
            MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            event.bankUpdate.loans,
        )
    }

    @Test
    fun `month closed carries price updates for land and oil`() {
        val event = monthClosed()

        assertEquals(
            listOf(PriceAsset.LAND, PriceAsset.OIL),
            event.priceUpdates.map { update -> update.asset },
        )
        assertEquals(
            listOf(BigDecimal("262.50"), BigDecimal("31.50")),
            event.priceUpdates.map { update -> update.current },
        )
        assertEquals(
            listOf(BigDecimal("250.00"), BigDecimal("30.00")),
            event.priceUpdates.map { update -> update.previous },
        )
    }

    @Test
    fun `month closed carries payout report with signed items and total`() {
        val event = monthClosed()

        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL, PayoutKind.LAND_BILL),
            event.payoutReport.items.map { item -> item.kind },
        )
        assertEquals(
            listOf(BigDecimal("-100.00"), BigDecimal("-200.00"), BigDecimal("-50.00")),
            event.payoutReport.items.map { item -> item.amount },
        )
        assertEquals(
            listOf(PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF, PayoutDirection.WRITE_OFF),
            event.payoutReport.items.map { item -> item.direction },
        )
        assertEquals(BigDecimal("-350.00"), event.payoutReport.total)
        assertTrue(event.payoutReport.total.signum() < 0)
    }

    @Test
    fun `month closed declares payout report and keeps previous payload fields`() {
        val fields = MonthClosed::class.java.declaredFields

        // Карта «имя → тип»: новый раздел отчёта добавлен, прежние поля сохранены
        // без изменения типов; порядок объявления не важен.
        assertEquals(
            mapOf<String, Class<*>>(
                "closedMonth" to YearMonth::class.java,
                "estate" to Estate::class.java,
                "taxes" to List::class.java,
                "bankUpdate" to BankUpdate::class.java,
                "priceUpdates" to List::class.java,
                "payoutReport" to PayoutReport::class.java,
            ),
            fields.associate { field -> field.name to field.type },
        )
    }

    @Test
    fun `payout report money fields are BigDecimal with money scale`() {
        assertEquals(
            BigDecimal::class.java,
            PayoutItem::class.java.getDeclaredField("amount").type,
        )
        assertEquals(
            BigDecimal::class.java,
            PayoutReport::class.java.getDeclaredField("total").type,
        )

        val report = monthClosed().payoutReport
        assertEquals(MoneyMath.MONEY_SCALE, report.total.scale())
        report.items.forEach { item ->
            assertEquals(MoneyMath.MONEY_SCALE, item.amount.scale())
        }
    }

    @Test
    fun `payout report and item equality is value based`() {
        val item = PayoutItem(PayoutKind.DEPOSIT_PAYOUT, BigDecimal("200.00"), PayoutDirection.RECEIPT)
        val report = PayoutReport(items = listOf(item), total = BigDecimal("200.00"))

        assertEquals(item, item.copy())
        assertEquals(report, report.copy())
        assertEquals(report, PayoutReport(items = listOf(item.copy()), total = BigDecimal("200.00")))
    }

    @Test
    fun `payout report allows negative item amounts and negative total`() {
        val report = PayoutReport(
            items = listOf(
                PayoutItem(PayoutKind.LOAN_REPAYMENT, BigDecimal("-300.00"), PayoutDirection.WRITE_OFF),
            ),
            total = BigDecimal("-300.00"),
        )

        assertEquals(BigDecimal("-300.00"), report.items.single().amount)
        assertEquals(BigDecimal("-300.00"), report.total)
        assertTrue(report.total.signum() < 0)
    }

    @Test
    fun `payout item keeps signed amount and explicit direction independent of sign`() {
        val writeOff = PayoutItem(PayoutKind.LOAN_REPAYMENT, BigDecimal("-300.00"), PayoutDirection.WRITE_OFF)
        val receipt = PayoutItem(PayoutKind.DEPOSIT_PAYOUT, BigDecimal("200.00"), PayoutDirection.RECEIPT)

        assertEquals(BigDecimal("-300.00"), writeOff.amount)
        assertEquals(PayoutDirection.WRITE_OFF, writeOff.direction)
        assertEquals(PayoutKind.LOAN_REPAYMENT, writeOff.kind)
        assertEquals(BigDecimal("200.00"), receipt.amount)
        assertEquals(PayoutDirection.RECEIPT, receipt.direction)
        assertEquals(PayoutKind.DEPOSIT_PAYOUT, receipt.kind)
    }

    @Test
    fun `empty payout report is allowed at type level`() {
        assertEquals(emptyList<PayoutItem>(), PayoutReport().items)
        assertEquals(BigDecimal("0.00"), PayoutReport().total)
    }

    @Test
    fun `month closed equality is value based`() {
        assertEquals(monthClosed(), monthClosed())
        assertEquals(monthClosed(), monthClosed().copy())
    }

    private fun yearClosed(): YearClosed = YearClosed(closedYear = 1999)

    @Test
    fun `year closed is a game event`() {
        val event: GameEvent = yearClosed()

        assertEquals(YearClosed::class, event::class)
    }

    @Test
    fun `year closed carries closed year`() {
        assertEquals(1999, yearClosed().closedYear)
    }

    @Test
    fun `year closed equality is value based`() {
        assertEquals(yearClosed(), yearClosed())
        assertEquals(yearClosed(), yearClosed().copy())
    }

    @Test
    fun `year closed payload declares only closed year`() {
        val fields = YearClosed::class.java.declaredFields

        // Карта «имя → тип»: фиксирует отсутствие новых полей и тип существующего,
        // не завися от порядка объявления полей.
        assertEquals(
            mapOf<String, Class<*>>("closedYear" to Int::class.javaPrimitiveType!!),
            fields.associate { field -> field.name to field.type },
        )
    }

    @Test
    fun `payload types carry no text fields except stable asset keys`() {
        val payloadTypes = listOf(
            MonthClosed::class.java,
            Estate::class.java,
            OwnedAsset::class.java,
            AssetInsurance::class.java,
            TaxCharge::class.java,
            BankUpdate::class.java,
            MoneyDelta::class.java,
            PriceUpdate::class.java,
            PayoutItem::class.java,
            PayoutReport::class.java,
            YearClosed::class.java,
        )

        val textFields = payloadTypes.flatMap { type ->
            type.declaredFields
                .filter { field -> field.type == String::class.java }
                .map { field -> "${type.simpleName}.${field.name}" }
        }

        assertEquals(listOf("OwnedAsset.key"), textFields)
    }
}
