package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Модель имущества и страховочное состояние уровневого актива
 * (`openspec/changes/add-estate-market/specs/game/estate/spec.md`: «Доменный объект
 * состояния имущества», «Граница денежных и не-денежных величин имущества»,
 * «Страховочное состояние уровневого актива»).
 */
class EstateTest {

    private fun estate(
        carLevel: Int = 3,
        carValue: BigDecimal = MoneyMath.of(20_000),
        houseLevel: Int = 3,
        houseValue: BigDecimal = MoneyMath.of(10_000),
        carInsurance: AssetInsurance = AssetInsurance(insured = false, coveragePercent = 75),
        houseInsurance: AssetInsurance = AssetInsurance(insured = false, coveragePercent = 75),
    ): Estate = Estate(
        carLevel = carLevel,
        carValue = carValue,
        houseLevel = houseLevel,
        houseValue = houseValue,
        oil = 200.0,
        land = 75.0,
        carInsurance = carInsurance,
        houseInsurance = houseInsurance,
    )

    @Test
    fun `accepts car and house levels zero through eleven`() {
        (0..11).forEach { level ->
            val value = MoneyMath.of(level * 100)

            val withCar = estate(carLevel = level, carValue = value)
            assertEquals(level, withCar.carLevel)
            assertEquals(value, withCar.carValue)

            val withHouse = estate(houseLevel = level, houseValue = value)
            assertEquals(level, withHouse.houseLevel)
            assertEquals(value, withHouse.houseValue)
        }
    }

    @Test
    fun `rejects car and house levels outside zero through eleven`() {
        listOf(-1, 12).forEach { level ->
            assertFailsWith<IllegalArgumentException> {
                estate(carLevel = level, carValue = MoneyMath.of(0))
            }
            assertFailsWith<IllegalArgumentException> {
                estate(houseLevel = level, houseValue = MoneyMath.of(0))
            }
        }
    }

    @Test
    fun `level zero requires zero monetary value for car and house`() {
        assertFailsWith<IllegalArgumentException> {
            estate(carLevel = 0, carValue = MoneyMath.of(100))
        }
        assertFailsWith<IllegalArgumentException> {
            estate(houseLevel = 0, houseValue = MoneyMath.of(100))
        }

        val absent = estate(
            carLevel = 0,
            carValue = MoneyMath.of(0),
            houseLevel = 0,
            houseValue = MoneyMath.of(0),
        )

        assertEquals(0, absent.carLevel)
        assertEquals(MoneyMath.of(0), absent.carValue)
        assertEquals(MoneyMath.MONEY_SCALE, absent.carValue.scale())
        assertEquals(0, absent.houseLevel)
        assertEquals(MoneyMath.of(0), absent.houseValue)
        assertEquals(MoneyMath.MONEY_SCALE, absent.houseValue.scale())
    }

    @Test
    fun `level zero is distinct from owning levels one through eleven`() {
        val absent = estate(
            carLevel = 0,
            carValue = MoneyMath.of(0),
            houseLevel = 0,
            houseValue = MoneyMath.of(0),
        )
        val owned = estate(
            carLevel = 1,
            carValue = MoneyMath.of(7_856),
            houseLevel = 1,
            houseValue = MoneyMath.of(158_692),
        )

        assertEquals(0, absent.carLevel)
        assertEquals(1, owned.carLevel)
        assertEquals(0, absent.houseLevel)
        assertEquals(1, owned.houseLevel)
    }

    @Test
    fun `levels one through eleven preserve monetary values with scale two`() {
        (1..11).forEach { level ->
            val value = MoneyMath.of(level * 1_000)

            val withCar = estate(carLevel = level, carValue = value)
            assertEquals(MoneyMath.MONEY_SCALE, withCar.carValue.scale())
            assertEquals(value, withCar.carValue)

            val withHouse = estate(houseLevel = level, houseValue = value)
            assertEquals(MoneyMath.MONEY_SCALE, withHouse.houseValue.scale())
            assertEquals(value, withHouse.houseValue)
        }

        assertFailsWith<IllegalArgumentException> {
            estate(carValue = BigDecimal("20000"))
        }
        assertFailsWith<IllegalArgumentException> {
            estate(houseValue = BigDecimal("10000.000"))
        }
    }

    @Test
    fun `car and house insurance fields are independent`() {
        val input = estate(
            carInsurance = AssetInsurance(insured = true, coveragePercent = 104),
            houseInsurance = AssetInsurance(insured = false, coveragePercent = 50),
        )

        assertEquals(AssetInsurance(insured = true, coveragePercent = 104), input.carInsurance)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 50), input.houseInsurance)

        val carChanged = input.copy(carInsurance = AssetInsurance(insured = false, coveragePercent = 80))
        assertEquals(AssetInsurance(insured = false, coveragePercent = 80), carChanged.carInsurance)
        assertEquals(input.houseInsurance, carChanged.houseInsurance)

        val houseChanged = input.copy(houseInsurance = AssetInsurance(insured = true, coveragePercent = 99))
        assertEquals(input.carInsurance, houseChanged.carInsurance)
        assertEquals(AssetInsurance(insured = true, coveragePercent = 99), houseChanged.houseInsurance)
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
    fun `estate and insurance declare only numeric level and flag fields`() {
        assertEquals(
            mapOf<String, Class<*>>(
                "carLevel" to Int::class.javaPrimitiveType!!,
                "carValue" to BigDecimal::class.java,
                "houseLevel" to Int::class.javaPrimitiveType!!,
                "houseValue" to BigDecimal::class.java,
                "oil" to Double::class.javaPrimitiveType!!,
                "land" to Double::class.javaPrimitiveType!!,
                "carInsurance" to AssetInsurance::class.java,
                "houseInsurance" to AssetInsurance::class.java,
            ),
            Estate::class.java.declaredFields.associate { field -> field.name to field.type },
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
