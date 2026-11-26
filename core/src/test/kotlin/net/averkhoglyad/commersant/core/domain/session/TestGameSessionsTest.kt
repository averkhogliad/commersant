package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestGameSessionsTest {

    @Test
    fun `assembled fixture is valid`() {
        val session = TestGameSessions.assembled()

        assertEquals(GameSession.START_DATE, session.date)
        assertTrue(session.player.notability in 5_556.0..11_112.0)
        assertTrue(session.player.balance > BigDecimal.ZERO)
        assertEquals(World.BROKEN_CAR_MODELS_COUNT, session.world.brokenCarModels.size)
        assertEquals(MonthlyStructures.MONTHS_COUNT, session.monthly.landHistory.size)
        assertEquals(MonthlyStructures.MONTHS_COUNT, session.monthly.oilHistory.size)
        assertEquals(AssetPrices.LEVELS_COUNT, session.prices.carByLevel.size)
        assertEquals(AssetPrices.LEVELS_COUNT, session.prices.houseByLevel.size)
    }

    @Test
    fun `assembled session snapshot is immutable`() {
        val session = TestGameSessions.assembled()
        val another = TestGameSessions.assembled()

        // Вал-поля и read-only колекции (List): снапшот нельзя изменить, только заменить копией
        assertEquals(session, another)
        assertEquals(session, session.copy())
    }
}
