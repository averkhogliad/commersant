package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Инварианты набора предложений активов [AssetOffers]: уникальность ключей,
 * категории, порядок уровней и признак сломанной модели домов.
 *
 * Источник: `openspec/changes/refactor-level-asset-vo/tasks.md` 1.2; design
 * §«Предложения активов в снимке (`AssetOffer`)».
 */
class AssetOffersTest {

    private fun offer(
        key: String,
        price: BigDecimal = MoneyMath.of(1_000),
        brokenModel: Boolean = false,
    ): AssetOffer = AssetOffer(key = key, price = price, brokenModel = brokenModel)

    @Test
    fun `accepts empty offer lists`() {
        val offers = AssetOffers(cars = emptyList(), houses = emptyList())

        assertEquals(emptyList(), offers.cars)
        assertEquals(emptyList(), offers.houses)
    }

    @Test
    fun `accepts ordered offers and preserves lists`() {
        val cars = listOf(
            offer("car.luaz-969", brokenModel = true),
            offer("car.vaz-2109"),
            offer("car.rolls-royce"),
        )
        val houses = listOf(
            offer("property.01"),
            offer("property.10"),
        )

        val offers = AssetOffers(cars = cars, houses = houses)

        assertEquals(cars, offers.cars)
        assertEquals(houses, offers.houses)
        assertTrue(offers.cars.first().brokenModel)
        assertTrue(offers.houses.none { item -> item.brokenModel })
    }

    @Test
    fun `rejects duplicate car keys`() {
        assertFailsWith<IllegalArgumentException> {
            AssetOffers(
                cars = listOf(offer("car.audi"), offer("car.audi")),
                houses = emptyList(),
            )
        }
    }

    @Test
    fun `rejects duplicate house keys`() {
        assertFailsWith<IllegalArgumentException> {
            AssetOffers(
                cars = emptyList(),
                houses = listOf(offer("property.03"), offer("property.03")),
            )
        }
    }

    @Test
    fun `rejects wrong category in cars and houses`() {
        listOf("property.01", "other.asset", "Car.audi", "car", "car.").forEach { key ->
            assertFailsWith<IllegalArgumentException>("car offer with key '$key'") {
                AssetOffers(cars = listOf(offer(key)), houses = emptyList())
            }
        }
        listOf("car.audi", "other.asset", "Property.01", "property", "property.").forEach { key ->
            assertFailsWith<IllegalArgumentException>("house offer with key '$key'") {
                AssetOffers(cars = emptyList(), houses = listOf(offer(key)))
            }
        }
    }

    @Test
    fun `rejects broken model flag on house offers`() {
        assertFailsWith<IllegalArgumentException> {
            AssetOffers(
                cars = emptyList(),
                houses = listOf(offer("property.01", brokenModel = true)),
            )
        }
    }

    @Test
    fun `rejects offers not ordered by ascending level`() {
        assertFailsWith<IllegalArgumentException> {
            AssetOffers(
                cars = listOf(offer("car.audi"), offer("car.luaz-969")),
                houses = emptyList(),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            AssetOffers(
                cars = emptyList(),
                houses = listOf(offer("property.02"), offer("property.01")),
            )
        }
    }

    @Test
    fun `rejects keys outside the core catalog`() {
        assertFailsWith<IllegalArgumentException> {
            AssetOffers(cars = listOf(offer("car.unknown")), houses = emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            AssetOffers(cars = emptyList(), houses = listOf(offer("property.12")))
        }
    }
}
