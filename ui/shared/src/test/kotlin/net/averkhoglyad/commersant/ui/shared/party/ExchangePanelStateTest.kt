package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Состояние шага покупки окна биржи без Compose (`game/exchange-ui`, требования
 * «Шаг покупки» и «Вызов сделки»): канонический вопрос количества, разбор
 * положительного целого, доступность подтверждения и построение только интента
 * покупки `BuyStockAsset`; продаж в состоянии нет, баланс не проверяется.
 */
class ExchangePanelStateTest {

    @Test
    fun `default state has no purchase step no quantity and no intent`() {
        val panel = purchaseState()

        assertNull(panel.purchaseAsset)
        assertNull(panel.purchaseQuestion)
        assertEquals("", panel.amount)
        assertNull(panel.parsedQuantity)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `oil and land purchase steps expose the canonical content-layer questions`() {
        val oil = purchaseState(asset = StockAsset.OIL)
        val land = purchaseState(asset = StockAsset.LAND)

        assertEquals(ExchangeMessages.ASK_BARRELS, oil.purchaseQuestion)
        assertEquals("Сколько баррелей:", oil.purchaseQuestion)
        assertEquals(ExchangeMessages.ASK_ACRES, land.purchaseQuestion)
        assertEquals("Сколько акров:", land.purchaseQuestion)
    }

    @Test
    fun `positive whole quantity is parsed after trim and builds buy intent for each stock asset`() {
        StockAsset.entries.forEach { asset ->
            listOf("250", " 250 ", "00250").forEach { input ->
                val panel = purchaseState(asset = asset, amount = input)

                assertEquals(250L, panel.parsedQuantity, "asset: $asset, input: $input")
                assertTrue(panel.canConfirm, "asset: $asset, input: $input")
                assertEquals(
                    EstateTradeIntent.BuyStockAsset(asset, 250.0),
                    panel.toIntent(),
                    "asset: $asset, input: $input",
                )
            }
        }
    }

    @Test
    fun `lower and upper long boundaries are accepted`() {
        val lower = purchaseState(asset = StockAsset.OIL, amount = "1")

        assertEquals(1L, lower.parsedQuantity)
        assertTrue(lower.canConfirm)
        assertEquals(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 1.0),
            lower.toIntent(),
        )

        val upper = purchaseState(asset = StockAsset.OIL, amount = Long.MAX_VALUE.toString())

        assertEquals(Long.MAX_VALUE, upper.parsedQuantity)
        assertTrue(upper.canConfirm)
        assertEquals(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, Long.MAX_VALUE.toDouble()),
            upper.toIntent(),
        )
    }

    @Test
    fun `empty non-numeric fractional signed zero and overflowing quantities block confirmation`() {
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

        StockAsset.entries.forEach { asset ->
            rejected.forEach { input ->
                val panel = purchaseState(asset = asset, amount = input)

                assertNull(panel.parsedQuantity, "asset: $asset, input: $input")
                assertFalse(panel.canConfirm, "asset: $asset, input: $input")
                assertNull(panel.toIntent(), "asset: $asset, input: $input")
            }
        }
    }

    @Test
    fun `purchase state builds only buy intents and never sale intents`() {
        val cases: List<Pair<ExchangePanelState, EstateTradeIntent>> = listOf(
            purchaseState(asset = StockAsset.OIL, amount = "250") to
                EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 250.0),
            purchaseState(asset = StockAsset.LAND, amount = "25") to
                EstateTradeIntent.BuyStockAsset(StockAsset.LAND, 25.0),
        )

        cases.forEach { (panel, expected) ->
            val intent = assertNotNull(panel.toIntent(), "asset: ${panel.purchaseAsset}")
            assertEquals(expected, intent)
            assertFalse(intent is EstateTradeIntent.SellStockAsset, "purchase step must not sell")
            assertFalse(intent is EstateTradeIntent.SellLevelAsset, "purchase step must not sell levels")
            assertFalse(intent is EstateTradeIntent.BuyLevelAsset, "exchange window buys stock only")
            assertTrue(intent is EstateTradeIntent.BuyStockAsset, "purchase step builds buy intent")
        }
    }

    private fun purchaseState(
        asset: StockAsset? = null,
        amount: String = "",
    ): ExchangePanelState =
        ExchangePanelState(
            oilHistory = ExchangeHistoryRowState(label = ExchangeMessages.ROW_OIL, records = emptyList()),
            landHistory = ExchangeHistoryRowState(label = ExchangeMessages.ROW_LAND, records = emptyList()),
            currentPrices = ExchangeCurrentPriceState(oil = "30", land = "250"),
            purchaseAsset = asset,
            amount = amount,
        )
}
