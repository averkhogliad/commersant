package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal

/**
 * Снимок имущества партии.
 *
 * Уровни авто и дома — целые величины в диапазоне `[0..11]`; уровень `0` означает
 * отсутствие актива и обязан иметь стоимость `0`. Стоимости — денежные `BigDecimal`
 * со scale 2 (`MoneyMath.MONEY_SCALE`). Запасы нефти (`[150..299]`) и земли
 * (`[50..99]`) — не-денежные величины `Double`, в `BigDecimal` не переводятся.
 * Страховочное состояние каждого уровневого актива хранится отдельным значением
 * [AssetInsurance] ([carInsurance], [houseInsurance]) и независимо между активами
 * (`openspec/changes/add-estate-market/specs/game/estate/spec.md`).
 *
 * Имущество — самостоятельное поле сессии [GameSession.estate]; паспорт и финансы игрока
 * остаются в [Player]. Модель не содержит текстов, подписей и ссылок на UI.
 *
 * Источник: `docs/original/2 §3.1.1`, §10; критерии AC-S3..S9; change `add-estate-market`.
 */
data class Estate(
    /** Уровень авто, `[0..11]`; `0` — актива нет. */
    val carLevel: Int,
    /** Стоимость авто по таблице уровней, денежная величина scale 2; при уровне 0 равна 0. */
    val carValue: BigDecimal,
    /** Уровень дома, `[0..11]`; `0` — актива нет. */
    val houseLevel: Int,
    /** Стоимость дома по таблице уровней, денежная величина scale 2; при уровне 0 равна 0. */
    val houseValue: BigDecimal,
    /** Запас нефти, `[150..299]`; не-денежная величина. */
    val oil: Double,
    /** Запас земли, `[50..99]`; не-денежная величина. */
    val land: Double,
    /** Страховочное состояние авто: флаг и процент покрытия. */
    val carInsurance: AssetInsurance,
    /** Страховочное состояние дома: флаг и процент покрытия. */
    val houseInsurance: AssetInsurance,
) {
    init {
        requireLevel(name = "carLevel", level = carLevel)
        requireLevel(name = "houseLevel", level = houseLevel)
        requireMoneyValue(name = "carValue", value = carValue)
        requireMoneyValue(name = "houseValue", value = houseValue)
        requireAbsentAssetZeroValue(asset = "car", level = carLevel, value = carValue)
        requireAbsentAssetZeroValue(asset = "house", level = houseLevel, value = houseValue)
    }
}

private const val MIN_LEVEL: Int = 0
private const val MAX_LEVEL: Int = 11
private const val ABSENT_LEVEL: Int = 0

private fun requireLevel(name: String, level: Int) {
    require(level in MIN_LEVEL..MAX_LEVEL) {
        "$name must be in $MIN_LEVEL..$MAX_LEVEL, was $level"
    }
}

private fun requireMoneyValue(name: String, value: BigDecimal) {
    require(value.scale() == MoneyMath.MONEY_SCALE) {
        "$name must have money scale ${MoneyMath.MONEY_SCALE}, was $value"
    }
}

private fun requireAbsentAssetZeroValue(asset: String, level: Int, value: BigDecimal) {
    require(level != ABSENT_LEVEL || value.compareTo(BigDecimal.ZERO) == 0) {
        "$asset value must be 0 when $asset level is $ABSENT_LEVEL, was $value"
    }
}
