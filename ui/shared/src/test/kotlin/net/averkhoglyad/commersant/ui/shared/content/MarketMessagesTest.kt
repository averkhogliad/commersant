package net.averkhoglyad.commersant.ui.shared.content

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Тексты окна рынка из контент-слоя общего UI-модуля (spec `game/market-ui`,
 * требование «Тексты окна рынка»): точное равенство каждой канонической строки корпуса
 * §14.4, вопросы страхования обрезаны без суммы, историческое написание «Страховое
 * агенство» сохранено verbatim и негатив — игровые тексты не определены в адаптерах.
 */
class MarketMessagesTest {

    // Строки CS 0000 §14.4: 284C «Рынок»; 2852 «A. Автомобили ... D. Дома» (40 символов);
    // 28BC «Выбор товара - CR, Выход без покупки - ESC»; 2903 «Страховое агенство» (sic);
    // 2916/2967 вопросы страхования машины/дома (обрезаны без суммы); 293E « [1- да]»;
    // 28E7 «Механик»; 28EF «Эта машина сломана!»

    @Test
    fun `every declared content string has the exact expected value`() {
        val expected = mapOf(
            "TITLE" to "Рынок",
            "MENU" to "A. Автомобили                    D. Дома",
            "HINT" to "Выбор товара - CR, Выход без покупки - ESC",
            "INSURANCE_TITLE" to "Страховое агенство",
            "INSURANCE_CAR_QUESTION" to "Вы не хотели бы застраховать машину",
            "INSURANCE_HOUSE_QUESTION" to "Вы не хотели бы застраховать дом",
            "INSURANCE_ANSWER_SUFFIX" to " [1- да]",
            "MECHANIC" to "Механик",
            "BROKEN_CAR" to "Эта машина сломана!",
            "INSURANCE_FACT_LABEL" to "Страховка:",
            "INSURANCE_INSURED" to "Застрахован",
            "INSURANCE_UNINSURED" to "Не застрахован",
        )

        assertEquals(expected, declaredStringConstants())
    }

    @Test
    fun `title and hint match the corpus verbatim`() {
        assertEquals("Рынок", MarketMessages.TITLE)
        assertEquals("Выбор товара - CR, Выход без покупки - ESC", MarketMessages.HINT)
    }

    @Test
    fun `menu keeps canonical length and internal spacing`() {
        assertEquals("A. Автомобили                    D. Дома", MarketMessages.MENU)
        assertEquals(40, MarketMessages.MENU.length)

        val gap = MarketMessages.MENU
            .substringAfter("A. Автомобили")
            .substringBefore("D. Дома")
        assertEquals(" ".repeat(20), gap)
    }

    @Test
    fun `insurance title keeps the historical spelling verbatim`() {
        assertEquals("Страховое агенство", MarketMessages.INSURANCE_TITLE)
    }

    @Test
    fun `insurance questions are truncated without an amount`() {
        assertEquals("Вы не хотели бы застраховать машину", MarketMessages.INSURANCE_CAR_QUESTION)
        assertEquals("Вы не хотели бы застраховать дом", MarketMessages.INSURANCE_HOUSE_QUESTION)

        listOf(
            MarketMessages.INSURANCE_CAR_QUESTION,
            MarketMessages.INSURANCE_HOUSE_QUESTION,
        ).forEach { question ->
            assertFalse(question.contains(" за "), "вопрос не содержит хвост суммы: $question")
            assertTrue(question.none(Char::isDigit), "вопрос не содержит суммы: $question")
        }

        assertEquals(
            "Вы не хотели бы застраховать машину [1- да]",
            MarketMessages.INSURANCE_CAR_QUESTION + MarketMessages.INSURANCE_ANSWER_SUFFIX,
        )
        assertEquals(
            "Вы не хотели бы застраховать дом [1- да]",
            MarketMessages.INSURANCE_HOUSE_QUESTION + MarketMessages.INSURANCE_ANSWER_SUFFIX,
        )
    }

    @Test
    fun `insurance answer suffix keeps the canonical leading space`() {
        assertEquals(" [1- да]", MarketMessages.INSURANCE_ANSWER_SUFFIX)
        assertTrue(MarketMessages.INSURANCE_ANSWER_SUFFIX.startsWith(" "))
    }

    @Test
    fun `mechanic and broken car strings match the corpus verbatim`() {
        assertEquals("Механик", MarketMessages.MECHANIC)
        assertEquals("Эта машина сломана!", MarketMessages.BROKEN_CAR)
    }

    @Test
    fun `insurance status strings are content-layer convention without amounts`() {
        // Канонической строки состояния страховки в §14.4 нет: конвенция контент-слоя
        // (spec `game/market-ui`, «Детерминированный показ»; постановка R6, A6).
        assertEquals("Страховка:", MarketMessages.INSURANCE_FACT_LABEL)
        assertEquals("Застрахован", MarketMessages.INSURANCE_INSURED)
        assertEquals("Не застрахован", MarketMessages.INSURANCE_UNINSURED)
        assertTrue(
            MarketMessages.INSURANCE_INSURED != MarketMessages.INSURANCE_UNINSURED,
            "insured and uninsured states must be distinguishable",
        )
        listOf(
            MarketMessages.INSURANCE_FACT_LABEL,
            MarketMessages.INSURANCE_INSURED,
            MarketMessages.INSURANCE_UNINSURED,
        ).forEach { text ->
            assertTrue(text.none(Char::isDigit), "insurance status must not include a sum or percent: $text")
            assertFalse(text.contains("преми", ignoreCase = true), "insurance status must not mention premium: $text")
            assertFalse(text.contains("%"), "insurance status must not include coverage percent: $text")
        }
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
    fun `adapters do not define market game texts`() {
        val root = repositoryRoot()
        val gameTexts = declaredStringConstants().values.toSet()

        val violations = productionAdapterSources(root)
            .flatMap { path ->
                kotlinStringLiterals(Files.readString(path))
                    .filter { literal -> literal in gameTexts }
                    .map { literal -> "${root.relativize(path).toString().replace('\\', '/')}: $literal" }
            }

        assertEquals(emptyList(), violations, "UI-адаптеры не определяют игровые тексты рынка")
    }

    private fun declaredStringConstants(): Map<String, String> =
        MarketMessages::class.java.declaredFields
            .filter { field -> field.type == String::class.java }
            .associate { field -> field.name to field.get(null) as String }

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

    /** Kotlin-исходники производственных UI-адаптеров (GUI и TUI). */
    private fun productionAdapterSources(root: Path): List<Path> =
        listOf("ui/gui/src/main", "ui/tui/src/main").flatMap { module ->
            Files.walk(root.resolve(module)).use { paths ->
                paths
                    .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
                    .toList()
            }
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
}
