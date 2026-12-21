package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Модель имущества: вложенные активы [OwnedAsset], инварианты ключа и стоимости,
 * отсутствие числовых уровней и независимость страховочного состояния
 * (`openspec/changes/refactor-level-asset-vo/specs/game/estate/spec.md`:
 * «Граница ключей, денежных и не-денежных величин имущества», «Доменный объект
 * состояния имущества», «Игрок не дублирует имущество»).
 */
class EstateTest {

    private fun owned(
        key: String? = AssetKeyCatalog.carKey(3),
        value: BigDecimal = MoneyMath.of(20_000),
        insurance: AssetInsurance = AssetInsurance(insured = false, coveragePercent = 75),
    ): OwnedAsset = OwnedAsset(key = key, value = value, insurance = insurance)

    private fun estate(
        car: OwnedAsset = OwnedAsset(
            key = AssetKeyCatalog.carKey(3),
            value = MoneyMath.of(20_000),
            insurance = AssetInsurance(insured = false, coveragePercent = 75),
        ),
        house: OwnedAsset = OwnedAsset(
            key = AssetKeyCatalog.houseKey(3),
            value = MoneyMath.of(10_000),
            insurance = AssetInsurance(insured = false, coveragePercent = 75),
        ),
    ): Estate = Estate(
        car = car,
        house = house,
        oil = 200.0,
        land = 75.0,
    )

    @Test
    fun `absent asset has null key and zero monetary value of scale two`() {
        val absent = OwnedAsset(
            key = null,
            value = MoneyMath.of(0),
            insurance = AssetInsurance(insured = false, coveragePercent = 75),
        )

        assertNull(absent.key)
        assertEquals(MoneyMath.of(0), absent.value)
        assertEquals(MoneyMath.MONEY_SCALE, absent.value.scale())
        assertEquals(BigDecimal("0.00"), absent.value)
    }

    @Test
    fun `null key requires zero monetary value`() {
        assertFailsWith<IllegalArgumentException> {
            OwnedAsset(
                key = null,
                value = MoneyMath.of(100),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            OwnedAsset(
                key = null,
                value = BigDecimal("0.01"),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            )
        }
    }

    @Test
    fun `present key requires non empty key and positive monetary value of scale two`() {
        val valid = OwnedAsset(
            key = AssetKeyCatalog.carKey(1),
            value = MoneyMath.of(BigDecimal("0.01")),
            insurance = AssetInsurance(insured = true, coveragePercent = 80),
        )
        assertEquals(AssetKeyCatalog.carKey(1), valid.key)
        assertEquals(BigDecimal("0.01"), valid.value)
        assertEquals(MoneyMath.MONEY_SCALE, valid.value.scale())

        assertFailsWith<IllegalArgumentException> {
            owned(key = "", value = MoneyMath.of(100))
        }
        assertFailsWith<IllegalArgumentException> {
            owned(key = AssetKeyCatalog.carKey(2), value = MoneyMath.of(0))
        }
        assertFailsWith<IllegalArgumentException> {
            owned(key = AssetKeyCatalog.carKey(2), value = MoneyMath.of(-1))
        }
        assertFailsWith<IllegalArgumentException> {
            owned(key = AssetKeyCatalog.houseKey(2), value = BigDecimal("20000"))
        }
        assertFailsWith<IllegalArgumentException> {
            owned(key = AssetKeyCatalog.houseKey(2), value = BigDecimal("10000.000"))
        }
    }

    @Test
    fun `absence with null key is distinct from ownership with non empty key and positive value`() {
        val absent = estate(
            car = OwnedAsset(
                key = null,
                value = MoneyMath.of(0),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
            house = OwnedAsset(
                key = null,
                value = MoneyMath.of(0),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
        )
        val owned = estate(
            car = OwnedAsset(
                key = AssetKeyCatalog.carKey(1),
                value = MoneyMath.of(7_856),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
            house = OwnedAsset(
                key = AssetKeyCatalog.houseKey(1),
                value = MoneyMath.of(158_692),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
        )

        assertNull(absent.car.key)
        assertNull(absent.house.key)
        assertEquals(AssetKeyCatalog.carKey(1), owned.car.key)
        assertEquals(AssetKeyCatalog.houseKey(1), owned.house.key)
        assertEquals(MoneyMath.of(0), absent.car.value)
        assertEquals(MoneyMath.of(0), absent.house.value)
        assertEquals(MoneyMath.of(7_856), owned.car.value)
        assertEquals(MoneyMath.of(158_692), owned.house.value)
    }

    @Test
    fun `estate keeps monetary values with scale two for car and house`() {
        AssetKeyCatalog.carKeys.forEachIndexed { index, carKey ->
            val value = MoneyMath.of((index + 1) * 1_000)
            val withCar = estate(
                car = OwnedAsset(
                    key = carKey,
                    value = value,
                    insurance = AssetInsurance(insured = false, coveragePercent = 75),
                ),
            )
            assertEquals(MoneyMath.MONEY_SCALE, withCar.car.value.scale())
            assertEquals(value, withCar.car.value)
            assertEquals(carKey, withCar.car.key)
        }
        AssetKeyCatalog.houseKeys.forEachIndexed { index, houseKey ->
            val value = MoneyMath.of((index + 1) * 2_000)
            val withHouse = estate(
                house = OwnedAsset(
                    key = houseKey,
                    value = value,
                    insurance = AssetInsurance(insured = false, coveragePercent = 75),
                ),
            )
            assertEquals(MoneyMath.MONEY_SCALE, withHouse.house.value.scale())
            assertEquals(value, withHouse.house.value)
            assertEquals(houseKey, withHouse.house.key)
        }
    }

    @Test
    fun `car and house insurance fields are independent`() {
        val input = estate(
            car = OwnedAsset(
                key = AssetKeyCatalog.carKey(3),
                value = MoneyMath.of(20_000),
                insurance = AssetInsurance(insured = true, coveragePercent = 104),
            ),
            house = OwnedAsset(
                key = AssetKeyCatalog.houseKey(3),
                value = MoneyMath.of(10_000),
                insurance = AssetInsurance(insured = false, coveragePercent = 50),
            ),
        )

        assertEquals(AssetInsurance(insured = true, coveragePercent = 104), input.car.insurance)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 50), input.house.insurance)

        val carChanged = input.copy(
            car = input.car.copy(insurance = AssetInsurance(insured = false, coveragePercent = 80)),
        )
        assertEquals(AssetInsurance(insured = false, coveragePercent = 80), carChanged.car.insurance)
        assertEquals(input.house.insurance, carChanged.house.insurance)

        val houseChanged = input.copy(
            house = input.house.copy(insurance = AssetInsurance(insured = true, coveragePercent = 99)),
        )
        assertEquals(input.car.insurance, houseChanged.car.insurance)
        assertEquals(AssetInsurance(insured = true, coveragePercent = 99), houseChanged.house.insurance)
    }

    @Test
    fun `insurance coverage percent is a whole number within allowed range`() {
        listOf(50, 80, 104).forEach { percent ->
            val insurance = AssetInsurance(insured = false, coveragePercent = percent)
            assertEquals(percent, insurance.coveragePercent)
        }
        listOf(49, 105, -1).forEach { percent ->
            assertFailsWith<IllegalArgumentException> {
                AssetInsurance(insured = false, coveragePercent = percent)
            }
        }
    }

    @Test
    fun `estate has no numeric level fields and declares only nested assets and stocks`() {
        val estateFields = Estate::class.java.declaredFields.associate { field -> field.name to field.type }
        assertEquals(
            mapOf<String, Class<*>>(
                "car" to OwnedAsset::class.java,
                "house" to OwnedAsset::class.java,
                "oil" to Double::class.javaPrimitiveType!!,
                "land" to Double::class.javaPrimitiveType!!,
            ),
            estateFields,
        )
        assertEquals(
            emptyList(),
            estateFields.filterValues { type -> type == Int::class.javaPrimitiveType || type == Int::class.java }
                .keys
                .toList(),
        )
        assertEquals(
            mapOf<String, Class<*>>(
                "key" to String::class.java,
                "value" to BigDecimal::class.java,
                "insurance" to AssetInsurance::class.java,
            ),
            OwnedAsset::class.java.declaredFields.associate { field -> field.name to field.type },
        )
        assertEquals(
            mapOf<String, Class<*>>(
                "insured" to Boolean::class.javaPrimitiveType!!,
                "coveragePercent" to Int::class.javaPrimitiveType!!,
            ),
            AssetInsurance::class.java.declaredFields.associate { field -> field.name to field.type },
        )
    }
}
