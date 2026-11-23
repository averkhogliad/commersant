package net.averkhoglyad.commersant.core.domain.session

/**
 * Глобальные параметры мира, разыгранные на старте партии.
 *
 * Источник: `docs/original/2 §10.2`, §10.5; критерии AC-S3, AC-S6, AC-S7.
 */
data class World(
    /** Доля налога на дом, `[0.07..0.21]`. */
    val houseTaxMultiplier: Double,
    /** Доля налога на землю, `[0.01..0.07]`. */
    val landTaxMultiplier: Double,
    /** Цена земли, `[200..399]`. */
    val landPrice: Double,
    /** Мировая цена нефти, `[20..39]`. */
    val globalOilPrice: Double,
    /** Стартовое отопление, доля от персональной заметности первого игрока. */
    val heatingOilCost: Double,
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
) {
    init {
        require(brokenCarModels.size == BROKEN_CAR_MODELS_COUNT) {
            "brokenCarModels must have $BROKEN_CAR_MODELS_COUNT entries, was ${brokenCarModels.size}"
        }
    }

    companion object {
        /** Число моделей авто в оригинале (`3FF3h`, `i = 0..11`). */
        const val BROKEN_CAR_MODELS_COUNT: Int = 12
    }
}
