package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal

/**
 * Имущественный актив партии: строковый ключ (или его отсутствие), денежная стоимость
 * и страховочное состояние актива.
 *
 * Инварианты: [key] `null` означает отсутствие актива и требует стоимость `0` со scale
 * [MoneyMath.MONEY_SCALE]; непустой [key] требует непустую строку и положительную
 * денежную стоимость (`> 0`, scale [MoneyMath.MONEY_SCALE]). Пустой строки нет.
 * Страховочное состояние хранится отдельным значением [AssetInsurance] и сохраняется
 * при отсутствии актива. Модель не содержит текстов, наименований, подписей и ссылок
 * на UI.
 *
 * Источник: `openspec/changes/refactor-level-asset-vo/design.md`
 * §«Имущество: `OwnedAsset(key, value, insurance)`»; дельта `game/estate`.
 */
data class OwnedAsset(
    /** Стабильный строковый ключ актива; `null` — актива нет. */
    val key: String?,
    /** Денежная стоимость актива, scale 2; при отсутствии ключа равна 0. */
    val value: BigDecimal,
    /** Страховочное состояние актива: флаг и процент покрытия. */
    val insurance: AssetInsurance,
) {
    init {
        require(value.scale() == MoneyMath.MONEY_SCALE) {
            "value must have money scale ${MoneyMath.MONEY_SCALE}, was $value"
        }
        if (key == null) {
            require(value.compareTo(BigDecimal.ZERO) == 0) {
                "value must be 0 when key is null, was $value"
            }
        } else {
            require(key.isNotEmpty()) { "key must not be empty" }
            require(value.compareTo(BigDecimal.ZERO) > 0) {
                "value must be greater than 0 when key is present, was $value"
            }
        }
    }
}
