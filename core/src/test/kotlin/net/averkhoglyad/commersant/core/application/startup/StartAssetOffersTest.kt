package net.averkhoglyad.commersant.core.application.startup

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Снимок предложений [net.averkhoglyad.commersant.core.domain.session.GameSession.assetOffers]
 * старта: только положительные цены, порядок и ключи каталога, признак сломанной модели
 * авто и неизменная последовательность розыгрышей.
 *
 * Источник: `openspec/changes/refactor-level-asset-vo/tasks.md` 1.3; design
 * §«Предложения активов в снимке (`AssetOffer`)», §«Совместимость формул, розыгрышей
 * и негативный скоуп».
 */
class StartAssetOffersTest {

    @Test
    fun `start builds positive offers in catalog order with unbroken flags`() {
        val session = startNewGame("Игрок", StartGameConfig(), SeededRandomSource(seed = 42))
        val offers = session.assetOffers

        assertEquals(AssetKeyCatalog.carKeys, offers.cars.map { offer -> offer.key })
        assertEquals(AssetKeyCatalog.houseKeys, offers.houses.map { offer -> offer.key })
        (offers.cars + offers.houses).forEach { offer ->
            assertTrue(offer.price > BigDecimal.ZERO, "${offer.key} price must be positive")
            assertEquals(MoneyMath.MONEY_SCALE, offer.price.scale(), "${offer.key} price scale")
        }
        assertTrue(offers.cars.none { offer -> offer.brokenModel })
        assertTrue(offers.houses.none { offer -> offer.brokenModel })
    }

    @Test
    fun `start offers keep fixed seed reference prices and estate connection`() {
        val session = startNewGame("Игрок", StartGameConfig(), SeededRandomSource(seed = 42))
        val carsByKey = session.assetOffers.cars.associate { offer -> offer.key to offer.price }
        val housesByKey = session.assetOffers.houses.associate { offer -> offer.key to offer.price }

        assertEquals(MoneyMath.of(17_419), carsByKey[AssetKeyCatalog.carKey(2)])
        assertEquals(MoneyMath.of(158_692), housesByKey[AssetKeyCatalog.houseKey(1)])
        assertEquals(AssetKeyCatalog.carKey(2), session.estate.car.key)
        assertEquals(AssetKeyCatalog.houseKey(4), session.estate.house.key)
        assertEquals(carsByKey[session.estate.car.key], session.estate.car.value)
        assertEquals(housesByKey[session.estate.house.key], session.estate.house.value)
    }

    @Test
    fun `builds offers only from positive price levels`() {
        val prices = AssetPrices(
            carByLevel = listOf(
                MoneyMath.of(0),
                MoneyMath.of(15_000),
                MoneyMath.of(-5),
                MoneyMath.of(0),
                MoneyMath.of(25_000),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
            ),
            houseByLevel = listOf(
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(12_500),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(0),
                MoneyMath.of(33_000),
            ),
        )

        val offers = buildAssetOffers(
            prices = prices,
            brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { false },
        )

        assertEquals(
            listOf(
                AssetKeyCatalog.carKey(2) to MoneyMath.of(15_000),
                AssetKeyCatalog.carKey(5) to MoneyMath.of(25_000),
            ),
            offers.cars.map { offer -> offer.key to offer.price },
        )
        assertEquals(
            listOf(
                AssetKeyCatalog.houseKey(3) to MoneyMath.of(12_500),
                AssetKeyCatalog.houseKey(11) to MoneyMath.of(33_000),
            ),
            offers.houses.map { offer -> offer.key to offer.price },
        )
        assertTrue((offers.cars + offers.houses).all { offer -> offer.price > BigDecimal.ZERO })
    }

    @Test
    fun `maps broken car model flags by level and keeps houses unbroken`() {
        val prices = AssetPrices(
            carByLevel = List(AssetKeyCatalog.LEVELS_COUNT) { index -> MoneyMath.of((index + 1) * 1_000) },
            houseByLevel = List(AssetKeyCatalog.LEVELS_COUNT) { index -> MoneyMath.of((index + 1) * 2_000) },
        )
        val brokenFlags = MutableList(World.BROKEN_CAR_MODELS_COUNT) { false }.also { flags ->
            flags[0] = true
            flags[5] = true
            flags[11] = true
        }

        val offers = buildAssetOffers(prices = prices, brokenCarModels = brokenFlags)

        assertEquals(AssetKeyCatalog.carKeys, offers.cars.map { offer -> offer.key })
        assertEquals(AssetKeyCatalog.houseKeys, offers.houses.map { offer -> offer.key })
        offers.cars.forEach { offer ->
            val level = AssetKeyCatalog.carLevel(offer.key)
            assertEquals(brokenFlags[level], offer.brokenModel, "car ${offer.key}")
            assertEquals(MoneyMath.of(level * 1_000), offer.price, "car ${offer.key}")
        }
        offers.houses.forEach { offer ->
            assertTrue(!offer.brokenModel, "house ${offer.key} must not be broken")
        }
        assertTrue(!offers.cars.single { it.key == AssetKeyCatalog.carKey(1) }.brokenModel)
        assertTrue(offers.cars.single { it.key == AssetKeyCatalog.carKey(5) }.brokenModel)
        assertTrue(offers.cars.single { it.key == AssetKeyCatalog.carKey(11) }.brokenModel)
    }

    @Test
    fun `builds offers without extra random draws and keeps fixed seed sequence`() {
        val random = RecordingStartRandomSource(seed = 42)

        val session = startNewGame("Игрок", StartGameConfig(), random)

        assertEquals(START_INT_DRAWS, random.calls.count { call -> call.startsWith("int(") })
        assertEquals(START_DOUBLE_DRAWS, random.calls.count { call -> call == "double" })
        assertEquals(AssetKeyCatalog.carKeys, session.assetOffers.cars.map { offer -> offer.key })
        assertEquals(AssetKeyCatalog.houseKeys, session.assetOffers.houses.map { offer -> offer.key })
        assertEquals(
            MoneyMath.of(17_419),
            session.assetOffers.cars.single { offer -> offer.key == AssetKeyCatalog.carKey(2) }.price,
        )

        // Продолжение того же источника после стартовых розыгрышей: построение предложений
        // не сдвинуло эталонную последовательность.
        assertEquals(88, random.nextInt(fromInclusive = 0, untilExclusive = 100))
        assertEquals(0.07994707793193578, random.nextDouble())
    }
}

/** Целочисленных розыгрышей в стартовом сценарии эталона (`reverse/STATE_7.48.md` §8.1.0). */
private const val START_INT_DRAWS: Int = 40

/** Дробных розыгрышей старта: заметность, отопление и таблица стоимостей уровней. */
private const val START_DOUBLE_DRAWS: Int = 50

private class RecordingStartRandomSource(seed: Long) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    val calls: MutableList<String> = mutableListOf()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        calls += "int($fromInclusive,$untilExclusive)"
        return delegate.nextInt(fromInclusive, untilExclusive)
    }

    override fun nextDouble(): Double {
        calls += "double"
        return delegate.nextDouble()
    }
}
