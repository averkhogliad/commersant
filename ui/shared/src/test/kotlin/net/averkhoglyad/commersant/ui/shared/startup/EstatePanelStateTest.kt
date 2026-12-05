package net.averkhoglyad.commersant.ui.shared.startup

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Состояние панели имущества без Compose: разбор количества, доступность подтверждения и
 * построение интента продажи для всех четырёх активов
 * (design `polish-estate-bank-panels` §1, §7).
 */
class EstatePanelStateTest {

    @Test
    fun `default state has no asset no quantity and no intent`() {
        val panel = EstatePanelState()

        assertNull(panel.asset)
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
            assertEquals(
                EstateTradeIntent.SellStockAsset(StockAsset.OIL, 100.0),
                panel.toIntent(),
                "input: $input",
            )
        }
    }

    @Test
    fun `lower and upper long boundaries are accepted`() {
        val lower = stockPanel("1")

        assertEquals(1L, lower.parsedQuantity)
        assertTrue(lower.canConfirm)
        assertEquals(
            EstateTradeIntent.SellStockAsset(StockAsset.OIL, 1.0),
            lower.toIntent(),
        )

        val upper = stockPanel(Long.MAX_VALUE.toString())

        assertEquals(Long.MAX_VALUE, upper.parsedQuantity)
        assertTrue(upper.canConfirm)
        assertEquals(
            EstateTradeIntent.SellStockAsset(StockAsset.OIL, Long.MAX_VALUE.toDouble()),
            upper.toIntent(),
        )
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
            "9223372036854775808",
        )

        rejected.forEach { input ->
            val panel = stockPanel(input)

            assertNull(panel.parsedQuantity, "input: $input")
            assertFalse(panel.canConfirm, "input: $input")
            assertNull(panel.toIntent(), "input: $input")
        }
    }

    @Test
    fun `level assets confirm without a quantity and build sale intents`() {
        val car = EstatePanelState(asset = EstateAsset.CAR)
        val house = EstatePanelState(asset = EstateAsset.HOUSE)

        assertTrue(car.canConfirm)
        assertTrue(house.canConfirm)
        assertEquals(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR), car.toIntent())
        assertEquals(EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE), house.toIntent())
    }

    @Test
    fun `level assets ignore a stale quantity`() {
        val switched = EstatePanelState(
            asset = EstateAsset.CAR,
            amount = "not a number",
        )

        assertFalse(switched.isStock)
        assertTrue(switched.canConfirm)
        assertEquals(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR), switched.toIntent())
    }

    @Test
    fun `stock assets without a parsed quantity cannot be confirmed`() {
        val oil = EstatePanelState(asset = EstateAsset.OIL)
        val land = EstatePanelState(asset = EstateAsset.LAND)

        assertFalse(oil.canConfirm)
        assertFalse(land.canConfirm)
        assertNull(oil.toIntent())
        assertNull(land.toIntent())
    }

    @Test
    fun `all four assets build only sale intents`() {
        val cases = listOf(
            EstatePanelState(asset = EstateAsset.CAR) to
                EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
            EstatePanelState(asset = EstateAsset.HOUSE) to
                EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            EstatePanelState(asset = EstateAsset.OIL, amount = "100") to
                EstateTradeIntent.SellStockAsset(StockAsset.OIL, 100.0),
            EstatePanelState(asset = EstateAsset.LAND, amount = "75") to
                EstateTradeIntent.SellStockAsset(StockAsset.LAND, 75.0),
        )

        cases.forEach { (panel, expected) ->
            assertTrue(panel.canConfirm, "asset: ${panel.asset}")
            val intent = assertNotNull(panel.toIntent(), "asset: ${panel.asset}")
            assertEquals(expected, intent, "asset: ${panel.asset}")
            assertTrue(
                intent is EstateTradeIntent.SellLevelAsset ||
                    intent is EstateTradeIntent.SellStockAsset,
                "asset ${panel.asset} must build a sale intent",
            )
        }
    }

    private fun stockPanel(amount: String): EstatePanelState =
        EstatePanelState(asset = EstateAsset.OIL, amount = amount)
}
