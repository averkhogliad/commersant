package net.averkhoglyad.commersant.ui.shared.startup

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Состояние панели имущества без Compose: разбор количества, доступность подтверждения и
 * построение интента для всех четырёх операций (design `add-estate-trade-ui` §2–§3).
 */
class EstatePanelStateTest {

    @Test
    fun `default state has no asset no quantity and no intent`() {
        val panel = EstatePanelState()

        assertNull(panel.asset)
        assertEquals(EstateTradeDirection.BUY, panel.direction)
        assertEquals("", panel.amount)
        assertFalse(panel.isStock)
        assertNull(panel.parsedQuantity)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `stock flag is true only for oil and land`() {
        assertFalse(EstatePanelState(asset = EstateAsset.CAR).isStock)
        assertFalse(EstatePanelState(asset = EstateAsset.HOUSE).isStock)
        assertTrue(EstatePanelState(asset = EstateAsset.OIL).isStock)
        assertTrue(EstatePanelState(asset = EstateAsset.LAND).isStock)
    }

    @Test
    fun `positive whole quantity is parsed after trim and with leading zeros`() {
        val accepted = listOf("100", " 100 ", "00100")

        accepted.forEach { input ->
            val panel = stockPanel(input)

            assertEquals(100L, panel.parsedQuantity, "input: $input")
            assertTrue(panel.canConfirm, "input: $input")
        }
    }

    @Test
    fun `empty non-numeric fractional signed zero and overflowing quantities are rejected`() {
        val rejected = listOf(
            "",
            "   ",
            "abc",
            "0",
            "-5",
            "+5",
            "1.5",
            "1,5",
            "99999999999999999999",
        )

        rejected.forEach { input ->
            val panel = stockPanel(input)

            assertNull(panel.parsedQuantity, "input: $input")
            assertFalse(panel.canConfirm, "input: $input")
            assertNull(panel.toIntent(), "input: $input")
        }
    }

    @Test
    fun `level operation confirms without a quantity`() {
        val car = EstatePanelState(asset = EstateAsset.CAR)
        val house = EstatePanelState(asset = EstateAsset.HOUSE)

        assertTrue(car.canConfirm)
        assertTrue(house.canConfirm)
        assertEquals(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR), car.toIntent())
        assertEquals(EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE), house.toIntent())
    }

    @Test
    fun `level operation ignores stale quantity after switching from a stock asset`() {
        val switched = EstatePanelState(
            asset = EstateAsset.CAR,
            amount = "not a number",
        )

        assertFalse(switched.isStock)
        assertTrue(switched.canConfirm)
        assertEquals(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR), switched.toIntent())
    }

    @Test
    fun `stock operation without a parsed quantity cannot be confirmed`() {
        val oil = EstatePanelState(asset = EstateAsset.OIL)

        assertFalse(oil.canConfirm)
        assertNull(oil.toIntent())
    }

    @Test
    fun `direction selects buy or sell intent for a level asset`() {
        val buy = EstatePanelState(asset = EstateAsset.CAR, direction = EstateTradeDirection.BUY)
        val sell = EstatePanelState(asset = EstateAsset.HOUSE, direction = EstateTradeDirection.SELL)

        assertEquals(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR), buy.toIntent())
        assertEquals(EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE), sell.toIntent())
    }

    @Test
    fun `direction and parsed quantity select buy or sell intent for a stock asset`() {
        val buyOil = EstatePanelState(
            asset = EstateAsset.OIL,
            direction = EstateTradeDirection.BUY,
            amount = "100",
        )
        val sellLand = EstatePanelState(
            asset = EstateAsset.LAND,
            direction = EstateTradeDirection.SELL,
            amount = "75",
        )

        assertEquals(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 100.0),
            buyOil.toIntent(),
        )
        assertEquals(
            EstateTradeIntent.SellStockAsset(StockAsset.LAND, 75.0),
            sellLand.toIntent(),
        )
        assertEquals(
            EstateTradeIntent.SellStockAsset(StockAsset.OIL, 100.0),
            buyOil.copy(direction = EstateTradeDirection.SELL).toIntent(),
        )
        assertEquals(
            EstateTradeIntent.BuyStockAsset(StockAsset.LAND, 75.0),
            sellLand.copy(direction = EstateTradeDirection.BUY).toIntent(),
        )
    }

    private fun stockPanel(amount: String): EstatePanelState =
        EstatePanelState(asset = EstateAsset.OIL, amount = amount)
}
