package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * Сообщения результата операции с имуществом: успех — хром адаптера с наименованием
 * актива из контент-слоя по ключу или количеством, отказ — канонические тексты
 * контент-слоя общего UI-модуля для каждой причины движка (design
 * `refactor-level-asset-vo` §«Общий UI: рынок, имущество и сообщения по ключу»).
 */
class EstateOperationMessagesTest {

    @Test
    fun `bought asset names the asset from the intent key via content layer`() {
        val message = EstateOperationMessages.accepted(
            EstateTradeIntent.BuyLevelAsset(key = "car.moskvich-2141", insurance = false),
            session(),
        )

        assertNull(message.title)
        assertEquals("Куплено: Москвич-2141", message.line)
        assertNull(message.yearGreeting)
        assertFalse(message.line.contains("уровень", ignoreCase = true), "success must not name a numeric level")
    }

    @Test
    fun `bought asset preserves exact canonical names with trailing spaces historical spelling and full house names`() {
        val cases = listOf(
            EstateTradeIntent.BuyLevelAsset(key = "car.luaz-969", insurance = false) to
                "Куплено: ЛуАЗ-969    ",
            EstateTradeIntent.BuyLevelAsset(key = "car.moskvich-412", insurance = true) to
                "Куплено: Москвич-412 ",
            EstateTradeIntent.BuyLevelAsset(key = "car.mercedes", insurance = false) to
                "Куплено: Мерседесс   ",
            EstateTradeIntent.BuyLevelAsset(key = "car.audi", insurance = true) to
                "Куплено: Ауди        ",
            EstateTradeIntent.BuyLevelAsset(key = "property.01", insurance = false) to
                "Куплено: 1-комнатный",
            EstateTradeIntent.BuyLevelAsset(key = "property.11", insurance = false) to
                "Куплено: 11-комнатный",
        )

        cases.forEach { (intent, expectedLine) ->
            val message = EstateOperationMessages.accepted(intent, session())

            assertNull(message.title, "intent: $intent")
            assertEquals(expectedLine, message.line, "intent: $intent")
            assertFalse(message.line.contains("уровень", ignoreCase = true), "intent: $intent")
        }
    }

    @Test
    fun `sold asset names the asset by the key captured before the sale`() {
        val car = EstateOperationMessages.accepted(
            EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
            session(),
            soldKey = "car.moskvich-412",
        )
        val house = EstateOperationMessages.accepted(
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            session(),
            soldKey = "property.03",
        )
        val mercedes = EstateOperationMessages.accepted(
            EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
            session(),
            soldKey = "car.mercedes",
        )

        assertNull(car.title)
        assertEquals("Продано: Москвич-412 ", car.line)
        assertNull(car.yearGreeting)
        assertFalse(car.line.contains("уровень", ignoreCase = true), "sale must not name a numeric level")
        assertNull(house.title)
        assertEquals("Продано: 3-комнатный", house.line)
        assertNull(house.yearGreeting)
        assertNull(mercedes.title)
        assertEquals("Продано: Мерседесс   ", mercedes.line)
        assertNull(mercedes.yearGreeting)
    }

    @Test
    fun `sold asset without the captured key falls back to the canonical asset label`() {
        val car = EstateOperationMessages.accepted(
            EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
            session(),
        )
        val house = EstateOperationMessages.accepted(
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            session(),
        )

        assertEquals("Продано: Машина", car.line)
        assertEquals("Продано: Дом", house.line)
        assertFalse(car.line.contains("уровень", ignoreCase = true))
        assertFalse(house.line.contains("уровень", ignoreCase = true))
    }

    @Test
    fun `bought oil names the whole quantity and the canonical unit`() {
        val message = EstateOperationMessages.accepted(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 100.0),
            session(),
        )

        assertNull(message.title)
        assertEquals("Куплено: 100 баррелей", message.line)
        assertNull(message.yearGreeting)
    }

    @Test
    fun `sold land names the whole quantity and the canonical unit`() {
        val message = EstateOperationMessages.accepted(
            EstateTradeIntent.SellStockAsset(StockAsset.LAND, 75.0),
            session(),
        )

        assertNull(message.title)
        assertEquals("Продано: 75 акров", message.line)
        assertNull(message.yearGreeting)
    }

    @Test
    fun `every rejection reason uses the canonical sorry title`() {
        EstateTradeRejectionReason.entries.forEach { reason ->
            val message = EstateOperationMessages.rejected(
                EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1.0),
                reason,
            )

            assertEquals(EstateMessages.SORRY, message.title, "title for $reason")
            assertNull(message.yearGreeting, "refusal for $reason carries no banner")
        }
    }

    @Test
    fun `common rejection reasons carry no second line`() {
        val common = listOf(
            EstateTradeRejectionReason.ASSET_ABSENT,
            EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
            EstateTradeRejectionReason.BROKEN_CAR_MODEL,
            EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
            EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
        )

        common.forEach { reason ->
            val assetSale = EstateOperationMessages.rejected(
                EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
                reason,
            )
            val assetPurchase = EstateOperationMessages.rejected(
                EstateTradeIntent.BuyLevelAsset(
                    key = "car.moskvich-2141",
                    insurance = true,
                ),
                reason,
            )

            assertEquals(EstateMessages.SORRY, assetSale.title, "title for $reason")
            assertEquals(
                "",
                assetSale.line,
                "asset sale line for $reason must be mechanically empty",
            )
            assertEquals(EstateMessages.SORRY, assetPurchase.title, "title for $reason")
            assertEquals(
                "",
                assetPurchase.line,
                "asset purchase line for $reason must be mechanically empty",
            )
        }
    }

    @Test
    fun `stock bounds uses the canonical line of the sold asset`() {
        val land = EstateOperationMessages.rejected(
            EstateTradeIntent.SellStockAsset(StockAsset.LAND, 100.0),
            EstateTradeRejectionReason.STOCK_BOUNDS,
        )
        val oil = EstateOperationMessages.rejected(
            EstateTradeIntent.SellStockAsset(StockAsset.OIL, 300.0),
            EstateTradeRejectionReason.STOCK_BOUNDS,
        )

        assertEquals(EstateMessages.SORRY, land.title)
        assertEquals(EstateMessages.NO_LAND, land.line)

        assertEquals(EstateMessages.SORRY, oil.title)
        assertEquals(EstateMessages.NO_OIL, oil.line)
    }

    @Test
    fun `contract asset absent rejection is shown by the canonical title only`() {
        val rejected = EstateTradeResult.Rejected(EstateTradeRejectionReason.ASSET_ABSENT)

        val message = EstateOperationMessages.rejected(
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            rejected.reason,
        )

        assertEquals(EstateMessages.SORRY, message.title)
        assertEquals("", message.line)
    }

    @Test
    fun `contract level unavailable and broken car rejections use the canonical title only`() {
        listOf(
            EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
            EstateTradeRejectionReason.BROKEN_CAR_MODEL,
        ).forEach { reason ->
            val rejected = EstateTradeResult.Rejected(reason)

            val message = EstateOperationMessages.rejected(
                EstateTradeIntent.BuyLevelAsset(key = "car.moskvich-2141", insurance = false),
                rejected.reason,
            )

            assertEquals(EstateMessages.SORRY, message.title, "title for $reason")
            assertEquals("", message.line, "line for $reason")
        }
    }

    private fun session(): GameSession =
        startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))
}
