package net.averkhoglyad.commersant.core.domain.session

/**
 * Предложения активов в снимке партии: автомобили и дома.
 *
 * Инварианты: ключи уникальны; в [cars] только ключи категории `car.*`, в [houses]
 * — только `property.*`; оба списка следуют возрастанию внутреннего уровня;
 * предложения домов не имеют признака сломанной модели (`brokenModel == false`).
 * Списки содержат только доступные предложения с положительной ценой.
 *
 * Источник: `openspec/changes/refactor-level-asset-vo/design.md`
 * §«Предложения активов в снимке (`AssetOffer`)».
 */
data class AssetOffers(
    /** Доступные предложения автомобилей в порядке возрастания уровня. */
    val cars: List<AssetOffer>,
    /** Доступные предложения домов в порядке возрастания уровня. */
    val houses: List<AssetOffer>,
) {
    init {
        requireCategory(name = "cars", offers = cars, prefix = CAR_KEY_PREFIX)
        requireCategory(name = "houses", offers = houses, prefix = HOUSE_KEY_PREFIX)
        requireUniqueKeys(cars = cars, houses = houses)
        requireOrder(name = "cars", offers = cars, levelOf = AssetKeyCatalog::carLevel)
        requireOrder(name = "houses", offers = houses, levelOf = AssetKeyCatalog::houseLevel)
        require(houses.none { offer -> offer.brokenModel }) {
            "house offers must have brokenModel = false"
        }
    }
}

private const val CAR_KEY_PREFIX: String = "car."
private const val HOUSE_KEY_PREFIX: String = "property."

private fun requireCategory(name: String, offers: List<AssetOffer>, prefix: String) {
    require(offers.all { offer -> offer.key.startsWith(prefix) && offer.key.length > prefix.length }) {
        "$name must contain only keys with '$prefix' category"
    }
}

private fun requireUniqueKeys(cars: List<AssetOffer>, houses: List<AssetOffer>) {
    val keys = cars.map { offer -> offer.key } + houses.map { offer -> offer.key }
    require(keys.size == keys.toSet().size) {
        "offer keys must be unique, was $keys"
    }
}

private fun requireOrder(name: String, offers: List<AssetOffer>, levelOf: (String) -> Int) {
    val levels = offers.map { offer -> levelOf(offer.key) }
    require(levels == levels.sorted()) {
        "$name offers must be ordered by ascending level, was $levels"
    }
}
