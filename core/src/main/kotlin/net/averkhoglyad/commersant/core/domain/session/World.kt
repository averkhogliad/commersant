package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal

/**
 * Глобальные параметры мира, разыгранные на старте партии.
 *
 * Денежные величины (цены и отопление) — [BigDecimal] со scale 2; доли и ставки остаются
 * не-денежными (`openspec/changes/add-month-events/specs/game/money/spec.md`).
 *
 * Помесячные ряды цен [landPriceHistory] / [oilPriceHistory] — полные неизменяемые
 * истории: последняя запись каждого ряда всегда равна текущей цене ([landPrice] /
 * [globalOilPrice]). Инвариант проверяется в `init`, поэтому рассинхрон текущей цены и
 * последней записи конструктивно невозможен; изменение цены выполняется только
 * функциями [withNewMonthPrices] (новая запись месяца) и [withPriceRevision] (замена
 * последней записи) — единая точка изменения цены
 * (`openspec/changes/add-price-history/specs/game/world/spec.md`, design §«Поля истории
 * в `World`»).
 *
 * Источник: `docs/original/2 §10.2`, §10.5; критерии AC-S3, AC-S6, AC-S7;
 * change `add-price-history`.
 */
data class World(
    /** Доля налога на дом, `[0.07..0.21]`. */
    val houseTaxMultiplier: Double,
    /** Доля налога на землю, `[0.01..0.07]`. */
    val landTaxMultiplier: Double,
    /** Цена земли, `[200..399]`. */
    val landPrice: BigDecimal,
    /** Мировая цена нефти, `[20..39]`. */
    val globalOilPrice: BigDecimal,
    /** Стартовое отопление, доля от персональной заметности первого игрока. */
    val heatingOilCost: BigDecimal,
    /** Доходный налог, `[1..3]`. */
    val incomeTaxRate: Double,
    /** Кредитная ставка, `[8..17]`. */
    val creditInterest: Int,
    /** Долговая ставка, `[8..17]`. */
    val debtInterest: Int,
    /** Процент покрытия при аварии авто, `[50..99]`. */
    val carPayoutRoll: Int,
    /** Процент покрытия при пожаре дома, `[50..99]`. */
    val insurancePercent: Int,
    /** Флаги «сломанная модель» для 12 моделей; на старте все `false`. */
    val brokenCarModels: List<Boolean>,
    /**
     * Полный помесячный ряд цен земли ([MoneyMath.MONEY_SCALE]); последняя запись равна
     * [landPrice]. По умолчанию — одна стартовая запись, равная текущей цене.
     */
    val landPriceHistory: List<BigDecimal> = listOf(landPrice),
    /**
     * Полный помесячный ряд мировых цен нефти ([MoneyMath.MONEY_SCALE]); последняя
     * запись равна [globalOilPrice]. По умолчанию — одна стартовая запись, равная
     * текущей цене.
     */
    val oilPriceHistory: List<BigDecimal> = listOf(globalOilPrice),
) {
    init {
        require(brokenCarModels.size == BROKEN_CAR_MODELS_COUNT) {
            "brokenCarModels must have $BROKEN_CAR_MODELS_COUNT entries, was ${brokenCarModels.size}"
        }
        requirePriceHistory(name = "landPriceHistory", history = landPriceHistory, currentPrice = landPrice)
        requirePriceHistory(name = "oilPriceHistory", history = oilPriceHistory, currentPrice = globalOilPrice)
    }

    /**
     * Новая цена земли и нефти с дописыванием по одной записи в каждый ряд — закрытие
     * месяца и старт первой записи. Число записей каждого ряда растёт на одну.
     */
    fun withNewMonthPrices(landPrice: BigDecimal, oilPrice: BigDecimal): World {
        val newLandPrice = MoneyMath.of(landPrice)
        val newOilPrice = MoneyMath.of(oilPrice)
        return copy(
            landPrice = newLandPrice,
            globalOilPrice = newOilPrice,
            landPriceHistory = landPriceHistory + newLandPrice,
            oilPriceHistory = oilPriceHistory + newOilPrice,
        )
    }

    /**
     * Новая цена земли и нефти с заменой последней записи каждого ряда — корректировка
     * текущего месяца без перехода месяца. Число записей каждого ряда не меняется.
     */
    fun withPriceRevision(landPrice: BigDecimal, oilPrice: BigDecimal): World {
        val newLandPrice = MoneyMath.of(landPrice)
        val newOilPrice = MoneyMath.of(oilPrice)
        return copy(
            landPrice = newLandPrice,
            globalOilPrice = newOilPrice,
            landPriceHistory = landPriceHistory.dropLast(1) + newLandPrice,
            oilPriceHistory = oilPriceHistory.dropLast(1) + newOilPrice,
        )
    }

    /** Инвариант ряда цен: непустота, денежный масштаб записей, последняя запись = текущей цене. */
    private fun requirePriceHistory(name: String, history: List<BigDecimal>, currentPrice: BigDecimal) {
        require(history.isNotEmpty()) {
            "$name must not be empty"
        }
        require(history.all { it.scale() == MoneyMath.MONEY_SCALE }) {
            "$name entries must have scale ${MoneyMath.MONEY_SCALE}, was $history"
        }
        require(history.last().compareTo(currentPrice) == 0) {
            "$name last entry ${history.last()} must equal current price $currentPrice"
        }
    }

    companion object {
        /** Число моделей авто в оригинале (`3FF3h`, `i = 0..11`). */
        const val BROKEN_CAR_MODELS_COUNT: Int = 12
    }
}
