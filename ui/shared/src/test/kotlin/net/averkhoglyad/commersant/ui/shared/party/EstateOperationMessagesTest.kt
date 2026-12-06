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
import kotlin.test.assertNull

/**
 * Сообщения результата операции с имуществом: успех — хром адаптера с уровнем или
 * количеством, отказ — канонические тексты контент-слоя общего UI-модуля для каждой
 * причины движка (design `add-estate-trade-ui` §4).
 */
class EstateOperationMessagesTest {

    @Test
    fun `bought level names the asset and the new level from the snapshot`() {
        val message = EstateOperationMessages.accepted(
            EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR),
            session(carLevel = 3),
        )

        assertNull(message.title)
        assertEquals("Куплено: Машина, уровень 3", message.line)
        assertNull(message.yearGreeting)
    }

    @Test
    fun `sold level names the asset and the new level from the snapshot`() {
        val message = EstateOperationMessages.accepted(
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            session(houseLevel = 2),
        )

        assertNull(message.title)
        assertEquals("Продано: Дом, уровень 2", message.line)
        assertNull(message.yearGreeting)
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
            EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
            EstateTradeRejectionReason.LEVEL_BOUNDS,
            EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
        )

        common.forEach { reason ->
            val message = EstateOperationMessages.rejected(
                EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1.0),
                reason,
            )

            assertEquals("", message.line, "line for $reason must be mechanically empty")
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
    fun `contract level bounds rejection is shown by the canonical title only`() {
        val rejected = EstateTradeResult.Rejected(EstateTradeRejectionReason.LEVEL_BOUNDS)

        val message = EstateOperationMessages.rejected(
            EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR),
            rejected.reason,
        )

        assertEquals(EstateMessages.SORRY, message.title)
        assertEquals("", message.line)
    }

    private fun session(carLevel: Int = 1, houseLevel: Int = 1): GameSession {
        val base = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))
        return base.copy(estate = base.estate.copy(carLevel = carLevel, houseLevel = houseLevel))
    }
}
