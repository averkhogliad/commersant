package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal

/**
 * Внутренние таблицы стоимостей авто и домов по уровням — деталь генерации старта.
 *
 * Таблицы не входят в снимок [GameSession] и не передаются в UI: наружу снимок отдаёт
 * предложения [AssetOffers]. Таблицы заполняются `GenerateCarAndHouseAssets` в пределах
 * порога, остальные уровни остаются нулевыми. Индекс списка `level - 1` соответствует
 * уровню `1..11`. Стоимости — денежные `BigDecimal` со scale 2
 * (`openspec/changes/add-month-events/specs/game/money/spec.md`).
 * Источник: `reverse/STATE_7.48.md` §10; `docs/original/2 §3.1.1`.
 */
internal data class AssetPrices(
    val carByLevel: List<BigDecimal>,
    val houseByLevel: List<BigDecimal>,
) {
    init {
        require(carByLevel.size == LEVELS_COUNT) {
            "carByLevel must have $LEVELS_COUNT entries, was ${carByLevel.size}"
        }
        require(houseByLevel.size == LEVELS_COUNT) {
            "houseByLevel must have $LEVELS_COUNT entries, was ${houseByLevel.size}"
        }
    }

    /** Стоимость авто указанного уровня (1..11). */
    fun carValue(level: Int): BigDecimal = carByLevel[levelIndex(level)]

    /** Стоимость дома указанного уровня (1..11). */
    fun houseValue(level: Int): BigDecimal = houseByLevel[levelIndex(level)]

    private fun levelIndex(level: Int): Int {
        require(level in 1..LEVELS_COUNT) { "level must be in 1..$LEVELS_COUNT, was $level" }
        return level - 1
    }

    companion object {
        /** Число уровней в таблицах оригинала. */
        const val LEVELS_COUNT: Int = 11
    }
}
