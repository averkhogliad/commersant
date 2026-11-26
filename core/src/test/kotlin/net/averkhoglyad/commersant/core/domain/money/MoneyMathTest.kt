package net.averkhoglyad.commersant.core.domain.money

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoneyMathTest {

    @Test
    fun `normalize brings a decimal to two places`() {
        val normalized = MoneyMath.normalize(BigDecimal("0.1"))

        assertEquals(BigDecimal("0.10"), normalized)
        assertEquals(MoneyMath.MONEY_SCALE, normalized.scale())
    }

    @Test
    fun `decimal addition has no binary artifact`() {
        val sum = MoneyMath.normalize(BigDecimal("0.10").add(BigDecimal("0.20")))

        assertEquals(BigDecimal("0.30"), sum)
        assertEquals("0.30", sum.toPlainString())
    }

    @Test
    fun `normalize rounds half up`() {
        assertEquals(BigDecimal("1.01"), MoneyMath.normalize(BigDecimal("1.005")))
        assertEquals(BigDecimal("1.00"), MoneyMath.normalize(BigDecimal("0.995")))
    }

    @Test
    fun `of normalizes whole and decimal values`() {
        assertEquals(BigDecimal("100.00"), MoneyMath.of(100))
        assertEquals(BigDecimal("42.00"), MoneyMath.of(42L))
        assertEquals(BigDecimal("-7.00"), MoneyMath.of(-7))
        assertEquals(BigDecimal("1.01"), MoneyMath.of(BigDecimal("1.005")))
    }

    @Test
    fun `ofCents converts cents to money`() {
        val cent = MoneyMath.ofCents(1)
        val thousand = MoneyMath.ofCents(100_000)

        assertEquals(BigDecimal("0.01"), cent)
        assertEquals(BigDecimal("1000.00"), thousand)
        assertEquals(MoneyMath.MONEY_SCALE, cent.scale())
        assertEquals(MoneyMath.MONEY_SCALE, thousand.scale())
    }

    @Test
    fun `ofCents supports zero and negative amounts`() {
        assertEquals(BigDecimal("0.00"), MoneyMath.ofCents(0))
        assertEquals(BigDecimal("-1.25"), MoneyMath.ofCents(-125))
    }

    @Test
    fun `multiplyBy rounds half up to money scale`() {
        assertEquals(BigDecimal("262.50"), MoneyMath.multiplyBy(BigDecimal("250.00"), BigDecimal("1.05")))
        assertEquals(BigDecimal("0.03"), MoneyMath.multiplyBy(BigDecimal("10.00"), BigDecimal("0.0025")))
    }

    @Test
    fun `multiplyBy supports negative values`() {
        val negative = MoneyMath.multiplyBy(BigDecimal("-10.00"), BigDecimal("0.0025"))

        assertEquals(BigDecimal("-0.03"), negative)
        assertEquals(MoneyMath.MONEY_SCALE, negative.scale())
    }

    @Test
    fun `min does not let price fall below one cent`() {
        assertEquals(BigDecimal("0.01"), MoneyMath.min(BigDecimal("0.00")))
        assertEquals(BigDecimal("0.01"), MoneyMath.min(BigDecimal("-5.00")))
        assertEquals(BigDecimal("0.01"), MoneyMath.min(BigDecimal("0.01")))
        assertEquals(BigDecimal("250.00"), MoneyMath.min(BigDecimal("250.00")))
    }

    @Test
    fun `money API declares no double or float`() {
        val floatingTypes = setOf(
            Double::class.javaPrimitiveType,
            Double::class.javaObjectType,
            Float::class.javaPrimitiveType,
            Float::class.javaObjectType,
        )
        val offenders = MoneyMath::class.java.declaredMethods.flatMap { method ->
            (listOf(method.returnType) + method.parameterTypes)
                .filter { it in floatingTypes }
                .map { "${method.name}: $it" }
        }

        assertTrue(offenders.isEmpty(), "floating point types in money API: $offenders")
    }
}
