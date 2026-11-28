package net.averkhoglyad.commersant.core.domain.event

import net.averkhoglyad.commersant.core.domain.session.Estate
import java.math.BigDecimal
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Типы событий смены месяца (change `add-month-events`, R-M4, R-M5b, R-M5c) и года
 * (change `add-year-events`, R-Y4): payload структурирован, денежные поля —
 * `BigDecimal`, текстов и ссылок на UI нет.
 */
class GameEventTest {

    private fun monthClosed(): MonthClosed = MonthClosed(
        closedMonth = YearMonth.of(1999, 4),
        estate = Estate(
            carLevel = 3,
            carValue = BigDecimal("20000.00"),
            houseLevel = 3,
            houseValue = BigDecimal("10000.00"),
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
    fun `payload types carry no text fields`() {
        val payloadTypes = listOf(
            MonthClosed::class.java,
            Estate::class.java,
            TaxCharge::class.java,
            BankUpdate::class.java,
            MoneyDelta::class.java,
            PriceUpdate::class.java,
            YearClosed::class.java,
        )

        val textFields = payloadTypes.flatMap { type ->
            type.declaredFields
                .filter { field -> field.type == String::class.java }
                .map { field -> "${type.simpleName}.${field.name}" }
        }

        assertEquals(emptyList(), textFields)
    }
}
