package net.averkhoglyad.commersant.core.domain.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Внутренний каталог строковых ключей активов по уровням `1..11`.
 *
 * Источник: `openspec/changes/refactor-level-asset-vo/tasks.md` 1.1;
 * `openspec/changes/extract-asset-names/specs/game/asset-names/spec.md`
 * «Стабильные строковые ключи наименований».
 */
class AssetKeyCatalogTest {

    private val expectedCarKeys = listOf(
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

    private val expectedHouseKeys = listOf(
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

    @Test
    fun `car keys match exact asset-names set in level order`() {
        assertEquals(AssetKeyCatalog.LEVELS_COUNT, expectedCarKeys.size)
        assertEquals(expectedCarKeys, AssetKeyCatalog.carKeys)
    }

    @Test
    fun `house keys match exact property keys in level order`() {
        assertEquals(AssetKeyCatalog.LEVELS_COUNT, expectedHouseKeys.size)
        assertEquals(expectedHouseKeys, AssetKeyCatalog.houseKeys)
    }

    @Test
    fun `forward lookup maps every level to exact key`() {
        (1..AssetKeyCatalog.LEVELS_COUNT).forEach { level ->
            assertEquals(expectedCarKeys[level - 1], AssetKeyCatalog.carKey(level), "car level $level")
            assertEquals(expectedHouseKeys[level - 1], AssetKeyCatalog.houseKey(level), "house level $level")
        }
    }

    @Test
    fun `reverse lookup restores every level for both categories`() {
        (1..AssetKeyCatalog.LEVELS_COUNT).forEach { level ->
            val carKey = AssetKeyCatalog.carKey(level)
            val houseKey = AssetKeyCatalog.houseKey(level)

            assertEquals(level, AssetKeyCatalog.carLevel(carKey), "car key $carKey")
            assertEquals(level, AssetKeyCatalog.houseLevel(houseKey), "house key $houseKey")
        }
    }

    @Test
    fun `rejects levels outside one through eleven`() {
        listOf(Int.MIN_VALUE, -1, 0, 12, 13, Int.MAX_VALUE).forEach { level ->
            assertFailsWith<IllegalArgumentException>("car level $level") {
                AssetKeyCatalog.carKey(level)
            }
            assertFailsWith<IllegalArgumentException>("house level $level") {
                AssetKeyCatalog.houseKey(level)
            }
        }
    }

    @Test
    fun `rejects unknown and cross-category keys in reverse lookup`() {
        listOf("", "car.", "car.unknown", "property.01").forEach { key ->
            assertFailsWith<IllegalArgumentException>("car key '$key'") {
                AssetKeyCatalog.carLevel(key)
            }
        }
        listOf("", "property.", "property.12", "car.audi").forEach { key ->
            assertFailsWith<IllegalArgumentException>("house key '$key'") {
                AssetKeyCatalog.houseLevel(key)
            }
        }
    }
}
