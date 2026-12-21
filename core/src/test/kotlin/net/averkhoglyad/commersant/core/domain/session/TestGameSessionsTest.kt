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
        assertEquals(AssetKeyCatalog.LEVELS_COUNT, session.assetOffers.cars.size)
        assertEquals(AssetKeyCatalog.LEVELS_COUNT, session.assetOffers.houses.size)
        assertEquals(AssetKeyCatalog.carKeys, session.assetOffers.cars.map { it.key })
        assertEquals(AssetKeyCatalog.houseKeys, session.assetOffers.houses.map { it.key })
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
