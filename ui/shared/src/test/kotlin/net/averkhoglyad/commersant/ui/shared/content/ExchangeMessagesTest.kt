package net.averkhoglyad.commersant.ui.shared.content

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Тексты окна биржи из контент-слоя общего UI-модуля (spec `add-exchange-ui`, требование
 * «Тексты окна биржи и хром»): точное равенство каждой строки, переиспользование
 * канонических строк имущества и негатив — игровые тексты не определены в GUI-адаптере.
 */
class ExchangeMessagesTest {

    // Строки CS 0000: 31DA/425D «Биржа»; 3374/4358 «Сколько баррелей:»; 32CF/4295 «Сколько акров:»

    @Test
    fun `canonical strings match the corpus and approved content verbatim`() {
        assertEquals("Биржа", ExchangeMessages.TITLE)
        assertEquals("Нефть", ExchangeMessages.ROW_OIL)
        assertEquals("Земля", ExchangeMessages.ROW_LAND)
        assertEquals("Месяц", ExchangeMessages.COLUMN_MONTH)
        assertEquals("Цена", ExchangeMessages.COLUMN_PRICE)
        assertEquals("Сколько баррелей:", ExchangeMessages.ASK_BARRELS)
        assertEquals("Сколько акров:", ExchangeMessages.ASK_ACRES)
    }

    @Test
    fun `every declared content string has the exact expected value`() {
        val expected = mapOf(
            "TITLE" to "Биржа",
            "ROW_OIL" to "Нефть",
            "ROW_LAND" to "Земля",
            "COLUMN_MONTH" to "Месяц",
            "COLUMN_PRICE" to "Цена",
            "ASK_BARRELS" to "Сколько баррелей:",
            "ASK_ACRES" to "Сколько акров:",
        )

        assertEquals(expected, declaredStringConstants())
    }

    @Test
    fun `row labels reuse the canonical content-layer asset names`() {
        assertEquals(StatusPanel.OIL, ExchangeMessages.ROW_OIL)
        assertEquals(StatusPanel.LAND, ExchangeMessages.ROW_LAND)
    }

    @Test
    fun `quantity questions reuse the canonical estate messages`() {
        assertEquals(EstateMessages.ASK_BARRELS, ExchangeMessages.ASK_BARRELS)
        assertEquals(EstateMessages.ASK_ACRES, ExchangeMessages.ASK_ACRES)
    }

    @Test
    fun `month label is the ready record index without calendar calculations`() {
        assertEquals("1", ExchangeMessages.monthLabel(1))
        assertEquals("2", ExchangeMessages.monthLabel(2))
        assertEquals("12", ExchangeMessages.monthLabel(12))
    }

    @Test
    fun `content strings are single line and non blank`() {
        declaredStringConstants().forEach { (name, value) ->
            assertTrue(value.isNotBlank(), "$name must not be blank")
            assertFalse(value.contains('\n'), "$name must be a single line")
            assertFalse(value.contains('\r'), "$name must be a single line")
        }
    }

    @Test
    fun `gui adapter does not define exchange game texts`() {
        val root = repositoryRoot()
        val gameTexts = declaredStringConstants().values.toSet()

        val violations = productionGuiSources(root)
            .flatMap { path ->
                kotlinStringLiterals(Files.readString(path))
                    .filter { literal -> literal in gameTexts }
                    .map { literal -> "${root.relativize(path).toString().replace('\\', '/')}: $literal" }
            }

        assertEquals(emptyList(), violations, "GUI-адаптер не определяет игровые тексты биржи")
    }

    private fun declaredStringConstants(): Map<String, String> =
        ExchangeMessages::class.java.declaredFields
            .filter { field -> field.type == String::class.java }
            .associate { field -> field.name to field.get(null) as String }
}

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

/** Kotlin-исходники производственного GUI-адаптера. */
private fun productionGuiSources(root: Path): List<Path> =
    Files.walk(root.resolve("ui/gui/src/main")).use { paths ->
        paths
            .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
            .toList()
    }

/**
 * Строковые литералы Kotlin-исходника без комментариев: отрицательный тест смотрит на
 * определения в коде, а не на упоминания в KDoc.
 */
private fun kotlinStringLiterals(source: String): List<String> {
    val literals = mutableListOf<String>()
    var index = 0
    while (index < source.length) {
        when {
            source.startsWith("//", index) -> {
                val end = source.indexOf('\n', index)
                index = if (end < 0) source.length else end + 1
            }

            source.startsWith("/*", index) -> {
                var depth = 1
                index += 2
                while (index < source.length && depth > 0) {
                    when {
                        source.startsWith("/*", index) -> {
                            depth++
                            index += 2
                        }

                        source.startsWith("*/", index) -> {
                            depth--
                            index += 2
                        }

                        else -> index++
                    }
                }
            }

            source.startsWith("\"\"\"", index) -> {
                val start = index + 3
                val end = source.indexOf("\"\"\"", start)
                if (end < 0) {
                    literals += source.substring(start)
                    index = source.length
                } else {
                    literals += source.substring(start, end)
                    index = end + 3
                }
            }

            source[index] == '"' -> {
                val value = StringBuilder()
                index++
                while (index < source.length && source[index] != '"') {
                    if (source[index] == '\\' && index + 1 < source.length) {
                        when (val escaped = source[index + 1]) {
                            'n' -> value.append('\n')
                            'r' -> value.append('\r')
                            't' -> value.append('\t')
                            '"' -> value.append('"')
                            '\\' -> value.append('\\')
                            else -> value.append('\\').append(escaped)
                        }
                        index += 2
                    } else {
                        value.append(source[index])
                        index++
                    }
                }
                if (index < source.length) {
                    index++
                }
                literals += value.toString()
            }

            source[index] == '\'' -> {
                index++
                while (index < source.length && source[index] != '\'') {
                    index += if (source[index] == '\\' && index + 1 < source.length) 2 else 1
                }
                if (index < source.length) {
                    index++
                }
            }

            else -> index++
        }
    }
    return literals
}
