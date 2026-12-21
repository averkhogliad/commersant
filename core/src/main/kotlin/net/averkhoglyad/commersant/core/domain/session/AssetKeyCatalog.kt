package net.averkhoglyad.commersant.core.domain.session

/**
 * Внутренний каталог стабильных строковых ключей активов по уровням `1..11`.
 *
 * Каталог — деталь движка: он не входит в снимок партии [GameSession], не передаётся
 * в UI и используется только для построения предложений, индексации
 * [World.brokenCarModels] и обратного разрешения ключа во внутренний уровень.
 * Строки ключей дословно совпадают с контент-слоем `AssetNames`
 * (`openspec/changes/extract-asset-names/specs/game/asset-names/spec.md`).
 * Ядро не зависит от UI-модуля с контент-слоем, поэтому строки объявлены здесь как
 * явный контракт.
 *
 * Автомобили перечислены в порядке уровней `1..11` по корпусу §3; дома — ключи
 * `property.01`..`property.11`.
 */
internal object AssetKeyCatalog {

    /** Число уровней в каталоге. */
    const val LEVELS_COUNT: Int = 11

    /** Ключи автомобилей в порядке уровней `1..11`. */
    val carKeys: List<String> = listOf(
        "car.luaz-969",
        "car.moskvich-412",
        "car.moskvich-2141",
        "car.vaz-2106",
        "car.vaz-2109",
        "car.gaz-24",
        "car.gaz-3102",
        "car.audi",
        "car.mercedes",
        "car.ford",
        "car.rolls-royce",
    )

    /** Ключи домов в порядке уровней `1..11`. */
    val houseKeys: List<String> = listOf(
        "property.01",
        "property.02",
        "property.03",
        "property.04",
        "property.05",
        "property.06",
        "property.07",
        "property.08",
        "property.09",
        "property.10",
        "property.11",
    )

    /** Ключ автомобиля для внутреннего уровня [level] (`1..11`). */
    fun carKey(level: Int): String = keyFor("car", level, carKeys)

    /** Ключ дома для внутреннего уровня [level] (`1..11`). */
    fun houseKey(level: Int): String = keyFor("house", level, houseKeys)

    /** Внутренний уровень автомобиля по ключу [key] (`1..11`). */
    fun carLevel(key: String): Int = levelFor("car", key, carKeys)

    /** Внутренний уровень дома по ключу [key] (`1..11`). */
    fun houseLevel(key: String): Int = levelFor("house", key, houseKeys)

    private fun keyFor(asset: String, level: Int, keys: List<String>): String {
        require(level in 1..LEVELS_COUNT) {
            "$asset level must be in 1..$LEVELS_COUNT, was $level"
        }
        return keys[level - 1]
    }

    private fun levelFor(asset: String, key: String, keys: List<String>): Int {
        val index = keys.indexOf(key)
        require(index >= 0) {
            "$asset key is unknown: '$key'"
        }
        return index + 1
    }
}
