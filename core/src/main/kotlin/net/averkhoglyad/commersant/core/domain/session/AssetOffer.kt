package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal

/**
 * Предложение актива в снимке партии: строковый ключ, денежная цена и признак
 * сломанной модели автомобиля.
 *
 * Инварианты: ключ не пустой; цена — денежная величина `BigDecimal` со scale
 * [MoneyMath.MONEY_SCALE] строго больше нуля; [brokenModel] имеет смысл только для
 * автомобилей, в домах всегда `false`. Числовой уровень в предложение не входит.
 *
 * Источник: `openspec/changes/refactor-level-asset-vo/design.md`
 * §«Предложения активов в снимке (`AssetOffer`)»; `docs/adr/008_money_bigdecimal.md`.
 */
data class AssetOffer(
    /** Стабильный строковый ключ актива категории `car.*` или `property.*`. */
    val key: String,
    /** Денежная цена предложения, scale 2, строго больше нуля. */
    val price: BigDecimal,
    /** Признак сломанной модели автомобиля; для дома всегда `false`. */
    val brokenModel: Boolean = false,
) {
    init {
        require(key.isNotEmpty()) { "key must not be empty" }
        require(price.scale() == MoneyMath.MONEY_SCALE) {
            "price must have money scale ${MoneyMath.MONEY_SCALE}, was $price"
        }
        require(price.compareTo(BigDecimal.ZERO) > 0) {
            "price must be greater than 0, was $price"
        }
    }
}
