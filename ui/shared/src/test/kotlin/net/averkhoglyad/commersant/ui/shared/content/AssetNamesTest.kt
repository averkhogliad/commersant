package net.averkhoglyad.commersant.ui.shared.content

import java.lang.reflect.Modifier
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Контент-слой наименований активов (spec `game/asset-names`): полный набор
 * ключей обеих категорий, строковые операции без числового уровня, `null` для
 * чужой категории и неизвестного ключа, запасной вариант `displayName`,
 * дословные марки автомобилей по корпусу §3 (длина 12 символов, хвостовые
 * пробелы и «Мерседесс» *(sic)*), полные наименования домов по корпусу §14.6
 * (`0000:418B`), готовые строки без шаблонной сборки и произвольное полное
 * название дома отображается целиком.
 */
class AssetNamesTest {

    private val carKeys = listOf(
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

    private val propertyKeys = listOf(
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

    /** Дословные марки §3 (`DS:16F8..DS:1793`): хвостовые пробелы до 12 символов значимы. */
    private val canonicalCarNames = listOf(
        "car.luaz-969" to "ЛуАЗ-969    ",
        "car.moskvich-412" to "Москвич-412 ",
        "car.moskvich-2141" to "Москвич-2141",
        "car.vaz-2106" to "ВАЗ-2106    ",
        "car.vaz-2109" to "ВАЗ-2109    ",
        "car.gaz-24" to "ГАЗ-24      ",
        "car.gaz-3102" to "ГАЗ-3102    ",
        "car.audi" to "Ауди        ",
        "car.mercedes" to "Мерседесс   ",
        "car.ford" to "Форд        ",
        "car.rolls-royce" to "Роллс-Ройс  ",
    )

    /** Число комнат корпусного оригинала (§14.6) для каждого ключа дома. */
    private val canonicalPropertyRooms = mapOf(
        "property.01" to 1,
        "property.02" to 2,
        "property.03" to 3,
        "property.04" to 4,
        "property.05" to 5,
        "property.06" to 6,
        "property.07" to 7,
        "property.08" to 8,
        "property.09" to 9,
        "property.10" to 10,
        "property.11" to 11,
    )

    /**
     * Готовые полные наименования домов по корпусу §14.6 (`0000:418B`):
     * число комнат + `-комнатный`, без хвостовых пробелов фрагмента.
     */
    private val canonicalPropertyNames = listOf(
        "property.01" to "1-комнатный",
        "property.02" to "2-комнатный",
        "property.03" to "3-комнатный",
        "property.04" to "4-комнатный",
        "property.05" to "5-комнатный",
        "property.06" to "6-комнатный",
        "property.07" to "7-комнатный",
        "property.08" to "8-комнатный",
        "property.09" to "9-комнатный",
        "property.10" to "10-комнатный",
        "property.11" to "11-комнатный",
    )

    /** Число хвостовых пробелов корпуса §3 для каждой марки. */
    private val canonicalCarTrailingSpaces = mapOf(
        "car.luaz-969" to 4,
        "car.moskvich-412" to 1,
        "car.moskvich-2141" to 0,
        "car.vaz-2106" to 4,
        "car.vaz-2109" to 4,
        "car.gaz-24" to 6,
        "car.gaz-3102" to 4,
        "car.audi" to 8,
        "car.mercedes" to 3,
        "car.ford" to 8,
        "car.rolls-royce" to 2,
    )

    @Test
    fun `car keys match the complete declared set`() {
        val table = declaredTable("carNames")

        assertEquals(11, table.size)
        assertEquals(carKeys.toSet(), table.keys)
    }

    @Test
    fun `property keys match the complete declared set`() {
        val table = declaredTable("propertyNames")

        assertEquals(11, table.size)
        assertEquals(propertyKeys.toSet(), table.keys)
    }

    @Test
    fun `asset keys are neutral strings without a level namespace`() {
        assertTrue(carKeys.all { key -> key.startsWith("car.") })
        assertTrue(propertyKeys.all { key -> key.startsWith("property.") })
        (carKeys + propertyKeys).forEach { key ->
            assertFalse(key.contains("level", ignoreCase = true), "ключ не упоминает уровень: $key")
        }
    }

    @Test
    fun `every known key resolves in its own category only`() {
        carKeys.forEach { key ->
            val name = AssetNames.carName(key)
            assertNotNull(name, "ключ автомобиля должен иметь наименование: $key")
            assertTrue(name.isNotBlank(), "наименование автомобиля не пустое: $key")
            assertNull(AssetNames.propertyName(key), "ключ автомобиля не относится к домам: $key")
            assertEquals(name, AssetNames.displayName(key))
        }
        propertyKeys.forEach { key ->
            val name = AssetNames.propertyName(key)
            assertNotNull(name, "ключ дома должен иметь наименование: $key")
            assertTrue(name.isNotBlank(), "наименование дома не пустое: $key")
            assertNull(AssetNames.carName(key), "ключ дома не относится к автомобилям: $key")
            assertEquals(name, AssetNames.displayName(key))
        }
    }

    @Test
    fun `known keys resolve to canonical names`() {
        assertEquals("ЛуАЗ-969    ", AssetNames.carName("car.luaz-969"))
        assertEquals("3-комнатный", AssetNames.propertyName("property.03"))
        assertEquals("ЛуАЗ-969    ", AssetNames.displayName("car.luaz-969"))
        assertEquals("3-комнатный", AssetNames.displayName("property.03"))
    }

    @Test
    fun `all canonical car names match the corpus table verbatim`() {
        assertEquals(carKeys, canonicalCarNames.map { (key, _) -> key })
        canonicalCarNames.forEach { (key, expected) ->
            assertEquals(expected, AssetNames.carName(key), "марка автомобиля $key по корпусу §3")
            assertEquals(expected, AssetNames.displayName(key), "отображение марки автомобиля $key")
        }
    }

    @Test
    fun `every canonical car name is exactly 12 characters long`() {
        carKeys.forEach { key ->
            val name = requireNotNull(AssetNames.carName(key)) { "нет марки для $key" }
            assertEquals(12, name.length, "длина марки $key — 12 символов")
        }
    }

    @Test
    fun `canonical car names preserve corpus trailing spaces`() {
        carKeys.forEach { key ->
            val name = requireNotNull(AssetNames.carName(key)) { "нет марки для $key" }
            val expectedSpaces = requireNotNull(canonicalCarTrailingSpaces[key]) {
                "не задано число хвостовых пробелов для $key"
            }
            val actualSpaces = name.length - name.trimEnd().length
            assertEquals(expectedSpaces, actualSpaces, "хвостовые пробелы марки $key сохранены")
            assertEquals(name.trimEnd(), name.dropLast(actualSpaces), "марка $key без trim и нормализации")
        }
    }

    @Test
    fun `mercedes keeps the historical spelling with trailing spaces`() {
        val name = requireNotNull(AssetNames.carName("car.mercedes")) { "нет марки car.mercedes" }

        assertEquals("Мерседесс   ", name)
        assertTrue(name.startsWith("Мерседесс"), "историческое написание «Мерседесс» *(sic)* сохранено")
        assertEquals("Мерседесс", name.trimEnd())
        assertEquals(12, name.length)
        assertEquals(3, name.length - name.trimEnd().length)
    }

    @Test
    fun `all canonical property names match the corpus table verbatim`() {
        assertEquals(propertyKeys, canonicalPropertyNames.map { (key, _) -> key })
        canonicalPropertyNames.forEach { (key, expected) ->
            assertEquals(expected, AssetNames.propertyName(key), "полное наименование дома $key по корпусу §14.6")
            assertEquals(expected, AssetNames.displayName(key), "отображение наименования дома $key")
        }
    }

    @Test
    fun `corpus property names compose room number with the household suffix`() {
        val householdSuffix = "-комнатный"

        assertEquals(propertyKeys.toSet(), canonicalPropertyRooms.keys)
        propertyKeys.forEach { key ->
            val rooms = requireNotNull(canonicalPropertyRooms[key]) { "не задано число комнат для $key" }
            val expected = "$rooms$householdSuffix"
            val actual = requireNotNull(AssetNames.propertyName(key)) { "нет наименования дома для $key" }

            assertEquals(
                expected,
                actual,
                "корпусная композиция $key: число комнат $rooms + $householdSuffix (§14.6, 0000:418B)",
            )
            assertFalse(actual.contains("комн."), "рыночный фрагмент §14.4 не входит в полное наименование")
            assertEquals(actual.trim(), actual, "хвостовые пробелы фрагмента §14.6 не входят в наименование")
        }
    }

    @Test
    fun `arbitrary full property name is displayed verbatim without template`() {
        val arbitraryKey = "property.mansion"
        val arbitraryName = "Особняк на набережной"
        val table = mutableTable("propertyNames")
        try {
            table[arbitraryKey] = arbitraryName

            assertEquals(arbitraryName, AssetNames.propertyName(arbitraryKey))
            assertEquals(arbitraryName, AssetNames.displayName(arbitraryKey))
            val displayed = requireNotNull(AssetNames.propertyName(arbitraryKey))
            assertFalse(displayed.any(Char::isDigit), "число комнат к произвольному названию не добавляется")
            assertFalse(displayed.contains("-комнатный"), "шаблон наименования дома не применяется")
        } finally {
            table.remove(arbitraryKey)
        }

        assertEquals("1-комнатный", AssetNames.propertyName("property.01"))
    }

    @Test
    fun `foreign category and unknown keys return null`() {
        assertNull(AssetNames.carName("property.01"))
        assertNull(AssetNames.propertyName("car.audi"))
        assertNull(AssetNames.carName("car.unknown"))
        assertNull(AssetNames.propertyName("property.99"))
        assertNull(AssetNames.carName(""))
        assertNull(AssetNames.propertyName(""))
        assertNull(AssetNames.carName("car."))
        assertNull(AssetNames.propertyName("property.00"))
        assertNull(AssetNames.propertyName("property.12"))
        assertNull(AssetNames.carName("car.audi "))
        assertNull(AssetNames.propertyName("property.3"))
    }

    @Test
    fun `display name falls back to the key itself for unknown and empty keys`() {
        assertEquals("car.unknown", AssetNames.displayName("car.unknown"))
        assertEquals("property.99", AssetNames.displayName("property.99"))
        assertEquals("unknown.key", AssetNames.displayName("unknown.key"))
        assertEquals("", AssetNames.displayName(""))
        assertEquals(" ", AssetNames.displayName(" "))
        assertFalse(AssetNames.displayName("car.unknown").any(Char::isDigit))
    }

    @Test
    fun `operations accept only string keys and expose no numeric level api`() {
        val publicMethods = AssetNames::class.java.declaredMethods
            .filter { method -> Modifier.isPublic(method.modifiers) && !method.isSynthetic }

        assertEquals(
            setOf("carName", "propertyName", "displayName"),
            publicMethods.map { method -> method.name }.toSet(),
        )
        publicMethods.forEach { method ->
            assertEquals(
                listOf(String::class.java),
                method.parameterTypes.toList(),
                "${method.name} принимает только строковый ключ",
            )
            assertEquals(String::class.java, method.returnType, "${method.name} возвращает строку")
            assertFalse(method.name.contains("level", ignoreCase = true))
        }

        val tableFields = AssetNames::class.java.declaredFields
            .filterNot { field -> field.name == "INSTANCE" || field.isSynthetic }

        assertEquals(setOf("carNames", "propertyNames"), tableFields.map { field -> field.name }.toSet())
        tableFields.forEach { field ->
            assertFalse(field.name.contains("level", ignoreCase = true))
            assertTrue(Map::class.java.isAssignableFrom(field.type), "поле ${field.name} — таблица ключей")
            field.isAccessible = true
            val table = field.get(AssetNames) as Map<*, *>
            table.keys.forEach { key -> assertTrue(key is String, "ключ таблицы — строка: $key") }
            table.values.forEach { value -> assertTrue(value is String, "значение таблицы — строка: $value") }
        }
    }

    @Test
    fun `KDoc records the corpus provenance for cars and houses`() {
        val header = assetNamesSource().substringBefore("object AssetNames")

        listOf(
            "docs/original/9_content_catalog.md",
            "§3",
            "DS:16F8..DS:1793",
            "§14.4",
            "0000:28B3",
            "§14.6",
            "0000:418B",
            "хвостовые пробелы",
            "Мерседесс",
            "*(sic)*",
        ).forEach { token ->
            assertTrue(header.contains(token), "KDoc AssetNames фиксирует провенанс корпуса: $token")
        }
    }

    @Test
    fun `AssetNames has no numeric level operations or house name templates`() {
        val code = stripKotlinComments(assetNamesSource())

        assertFalse(Regex("""\bInt\b""").containsMatchIn(code), "в AssetNames нет числовых типов Int")
        assertFalse(Regex("""\btoInt(OrNull)?\b""").containsMatchIn(code), "в AssetNames нет преобразования к Int")
        assertFalse(
            Regex("""\blevel\b""", RegexOption.IGNORE_CASE).containsMatchIn(code),
            "в AssetNames нет операций с уровнем",
        )
        assertFalse(code.contains("String.format"), "в AssetNames нет форматирования шаблона наименования")
        assertFalse(code.contains("joinToString"), "в AssetNames нет сборки наименования из частей")
        assertFalse(code.contains("$"), "в AssetNames нет строковой интерполяции")
        assertFalse(code.contains("+"), "в AssetNames нет конкатенации строк")
    }

    @Test
    fun `asset names and house fragments are defined only in AssetNames across production sources`() {
        val root = repositoryRoot()
        val assetNames = root.resolve(ASSET_NAMES_PATH).toAbsolutePath().normalize()
        val forbiddenNames = canonicalCarNames.map { (_, name) -> name.trimEnd() }
        val forbiddenFragments = listOf("-комнатный", "-комн. -")

        val violations = productionSources(root)
            .filter { path -> path.toAbsolutePath().normalize() != assetNames }
            .flatMap { path ->
                val code = stripKotlinComments(Files.readString(path))
                val relative = root.relativize(path).toString().replace('\\', '/')
                (forbiddenNames + forbiddenFragments)
                    .filter { token -> code.contains(token) }
                    .map { token -> "$relative: $token" }
            }

        assertEquals(emptyList(), violations, "наименования и фрагменты активов определены только в AssetNames")
    }

    @Test
    fun `asset key literals are defined only in AssetNames and the internal core catalog`() {
        val root = repositoryRoot()
        val assetNames = root.resolve(ASSET_NAMES_PATH).toAbsolutePath().normalize()
        val coreCatalog = root.resolve(CORE_KEY_CATALOG_PATH).toAbsolutePath().normalize()
        val keys = declaredTable("carNames").keys + declaredTable("propertyNames").keys

        val violations = productionSources(root)
            .filter { path ->
                val normalized = path.toAbsolutePath().normalize()
                normalized != assetNames && normalized != coreCatalog
            }
            .flatMap { path ->
                val code = stripKotlinComments(Files.readString(path))
                val relative = root.relativize(path).toString().replace('\\', '/')
                keys
                    .filter { key -> code.contains("\"$key\"") }
                    .map { key -> "$relative: $key" }
            }

        assertEquals(
            emptyList(),
            violations,
            "строковые ключи объявлены только в AssetNames и внутреннем каталоге ядра",
        )
    }

    @Test
    fun `every engine offer key resolves in AssetNames and every AssetNames key is offered by the engine`() {
        val session = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        )
        val engineCarKeys = session.assetOffers.cars.map { offer -> offer.key }
        val engineHouseKeys = session.assetOffers.houses.map { offer -> offer.key }
        val engineKeys = (engineCarKeys + engineHouseKeys).toSet()

        assertEquals(carKeys, engineCarKeys, "предложения авто покрывают все автомобильные ключи AssetNames")
        assertEquals(propertyKeys, engineHouseKeys, "предложения домов покрывают все ключи домов AssetNames")
        assertEquals(
            (carKeys + propertyKeys).toSet(),
            engineKeys,
            "набор ключей предложений движка совпадает с набором ключей AssetNames",
        )
        engineCarKeys.forEach { key ->
            val name = assertNotNull(AssetNames.carName(key), "ключ предложения авто есть в AssetNames: $key")
            assertTrue(name.isNotBlank(), "наименование авто не пустое: $key")
            assertEquals(AssetNames.displayName(key), name, "displayName для авто: $key")
        }
        engineHouseKeys.forEach { key ->
            val name = assertNotNull(AssetNames.propertyName(key), "ключ предложения дома есть в AssetNames: $key")
            assertTrue(name.isNotBlank(), "наименование дома не пустое: $key")
            assertEquals(AssetNames.displayName(key), name, "displayName для дома: $key")
        }
    }

    @Test
    fun `core does not contain asset names and does not depend on the content layer`() {
        val root = repositoryRoot()
        val sourceViolations = productionSources(root, listOf("core/src/main"))
            .flatMap { path ->
                val code = stripKotlinComments(Files.readString(path))
                val relative = root.relativize(path).toString().replace('\\', '/')
                listOf("ui.shared.content", "AssetNames")
                    .filter { token -> code.contains(token) }
                    .map { token -> "$relative: $token" }
            }
        val coreBuild = stripKotlinComments(Files.readString(root.resolve("core/build.gradle.kts")))

        assertEquals(emptyList(), sourceViolations, "ядро не зависит от контент-слоя общего UI-модуля")
        assertFalse(coreBuild.contains("ui:shared"), "core не зависит от :ui:shared")
        assertFalse(coreBuild.contains("ui.shared"), "core не зависит от ui.shared")
    }

    private fun assetNamesSource(): String =
        Files.readString(repositoryRoot().resolve(ASSET_NAMES_PATH))

    /**
     * Корень репозитория ищется по `settings.gradle.kts` среди рабочего каталога и его
     * предков: рабочий каталог Gradle-теста — каталог модуля `ui/shared`, а не корень.
     */
    private fun repositoryRoot(): Path {
        var directory: Path? = Paths.get("").toAbsolutePath()
        while (directory != null) {
            if (Files.isRegularFile(directory.resolve("settings.gradle.kts"))) {
                return directory
            }
            directory = directory.parent
        }
        error("settings.gradle.kts не найден среди рабочего каталога и его предков")
    }

    /** Kotlin-исходники производственного кода перечисленных модулей. */
    private fun productionSources(
        root: Path,
        modules: List<String> = PRODUCTION_SOURCE_ROOTS,
    ): List<Path> =
        modules.flatMap { module ->
            Files.walk(root.resolve(module)).use { paths ->
                paths
                    .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
                    .toList()
            }
        }

    /** Исходник без комментариев: отрицательный поиск смотрит на код, а не на KDoc. */
    private fun stripKotlinComments(source: String): String =
        source
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""//.*"""), "")

    private fun declaredTable(fieldName: String): Map<String, String> {
        val field = AssetNames::class.java.getDeclaredField(fieldName)
        field.isAccessible = true
        val table = field.get(AssetNames) as Map<*, *>
        return table.entries.associate { (key, value) -> key as String to value as String }
    }

    @Suppress("UNCHECKED_CAST")
    private fun mutableTable(fieldName: String): MutableMap<Any?, Any?> {
        val field = AssetNames::class.java.getDeclaredField(fieldName)
        field.isAccessible = true
        return field.get(AssetNames) as MutableMap<Any?, Any?>
    }

    private companion object {
        const val ASSET_NAMES_PATH =
            "ui/shared/src/main/kotlin/net/averkhoglyad/commersant/ui/shared/content/AssetNames.kt"

        const val CORE_KEY_CATALOG_PATH =
            "core/src/main/kotlin/net/averkhoglyad/commersant/core/domain/session/AssetKeyCatalog.kt"

        val PRODUCTION_SOURCE_ROOTS = listOf(
            "core/src/main",
            "ui/shared/src/main",
            "ui/gui/src/main",
            "ui/tui/src/main",
            "app/desktop/src/main",
            "app/tui/src/main",
        )
    }
}
