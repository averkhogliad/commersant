package net.averkhoglyad.commersant.core.domain.money

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Точная денежная арифметика домена.
 *
 * Денежные величины хранятся как [BigDecimal] с фиксированным масштабом [MONEY_SCALE]
 * и округлением [ROUNDING]; `Double` и `Float` в денежном API не используются.
 * Источник: `openspec/changes/add-month-events/specs/game/money/spec.md`.
 */
object MoneyMath {

    /** Число знаков после запятой у денежной величины. */
    const val MONEY_SCALE: Int = 2

    /** Режим округления денежных величин. */
    val ROUNDING: RoundingMode = RoundingMode.HALF_UP

    /** Минимально допустимая денежная величина (цена), `0.01`. */
    val MIN_PRICE: BigDecimal = BigDecimal.valueOf(1L, MONEY_SCALE)

    /** Нормализует величину к [MONEY_SCALE] знакам с округлением [ROUNDING]. */
    fun normalize(value: BigDecimal): BigDecimal = value.setScale(MONEY_SCALE, ROUNDING)

    /** Денежная величина из [BigDecimal]; результат нормализуется. */
    fun of(value: BigDecimal): BigDecimal = normalize(value)

    /** Денежная величина из целого числа единиц; результат нормализуется. */
    fun of(value: Int): BigDecimal = of(value.toLong())

    /** Денежная величина из целого числа единиц; результат нормализуется. */
    fun of(value: Long): BigDecimal = normalize(BigDecimal.valueOf(value))

    /** Денежная величина из суммы в копейках; результат уже имеет [MONEY_SCALE]. */
    fun ofCents(cents: Long): BigDecimal = BigDecimal.valueOf(cents, MONEY_SCALE)

    /** Денежная величина из суммы в копейках; результат уже имеет [MONEY_SCALE]. */
    fun ofCents(cents: Int): BigDecimal = ofCents(cents.toLong())

    /**
     * Денежная величина [amount], умноженная на не-денежный коэффициент [factor].
     * Результат округляется [ROUNDING] до [MONEY_SCALE]; отрицательные значения допустимы.
     */
    fun multiplyBy(amount: BigDecimal, factor: BigDecimal): BigDecimal = normalize(amount * factor)

    /** Цена не ниже [MIN_PRICE]: меньшие значения поднимаются до минимума. */
    fun min(value: BigDecimal): BigDecimal = normalize(value.max(MIN_PRICE))
}
