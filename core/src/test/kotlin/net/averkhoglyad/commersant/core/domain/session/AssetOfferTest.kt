package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Инварианты предложения актива [AssetOffer].
 *
 * Источник: `openspec/changes/refactor-level-asset-vo/tasks.md` 1.2; design
 * §«Предложения активов в снимке (`AssetOffer`)».
 */
class AssetOfferTest {

    @Test
    fun `accepts positive price with money scale and defaults broken model to false`() {
        val offer = AssetOffer(key = "car.audi", price = MoneyMath.of(1_000))

        assertEquals("car.audi", offer.key)
        assertEquals(MoneyMath.of(1_000), offer.price)
        assertEquals(MoneyMath.MONEY_SCALE, offer.price.scale())
        assertEquals(false, offer.brokenModel)
    }

    @Test
    fun `accepts explicit broken model flag and minimum positive price`() {
        val offer = AssetOffer(
            key = "car.ford",
            price = MoneyMath.MIN_PRICE,
            brokenModel = true,
        )

        assertEquals("car.ford", offer.key)
        assertEquals(MoneyMath.MIN_PRICE, offer.price)
        assertEquals(MoneyMath.MONEY_SCALE, offer.price.scale())
        assertTrue(offer.brokenModel)
    }

    @Test
    fun `rejects empty key`() {
        assertFailsWith<IllegalArgumentException> {
            AssetOffer(key = "", price = MoneyMath.of(100))
        }
    }

    @Test
    fun `rejects zero price`() {
        listOf(
            MoneyMath.of(0),
            MoneyMath.ofCents(0),
            BigDecimal("0.00"),
        ).forEach { price ->
            assertFailsWith<IllegalArgumentException>("zero price $price") {
                AssetOffer(key = "property.01", price = price)
            }
        }
    }

    @Test
    fun `rejects negative price`() {
        listOf(
            MoneyMath.of(-1),
            MoneyMath.ofCents(-1),
            BigDecimal("-0.01"),
            BigDecimal("-100.50"),
        ).forEach { price ->
            assertFailsWith<IllegalArgumentException>("negative price $price") {
                AssetOffer(key = "car.luaz-969", price = price)
            }
        }
    }

    @Test
    fun `rejects price without money scale`() {
        listOf(
            BigDecimal("100"),
            BigDecimal("100.0"),
            BigDecimal("100.000"),
            BigDecimal("1E+2"),
        ).forEach { price ->
            assertFailsWith<IllegalArgumentException>("non-money price $price") {
                AssetOffer(key = "car.mercedes", price = price)
            }
        }
    }

    @Test
    fun `copy revalidates price invariant`() {
        val valid = AssetOffer(key = "car.audi", price = MoneyMath.of(100))

        assertFailsWith<IllegalArgumentException> {
            valid.copy(price = MoneyMath.of(0))
        }
    }
}
