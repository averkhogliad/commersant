package net.averkhoglyad.commersant.ui.shared.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Тексты окна Секретаря из контент-слоя общего UI-модуля (spec `game/secretary-ui`,
 * требования «Сводка как в оригинале» и «Таблица журнала обязательств»): точное
 * равенство каждой строки, канонические подписи панели показателей, обозначения сроков
 * и пустое состояние. Строки сводки — константы без вычислений сумм и дат.
 */
class SecretaryMessagesTest {

    // Строки CS: 05D0:0BD1 «Секретарь»; 0000:1C3E «Секретарь»; 0000:50DD «Секретарь».

    @Test
    fun `every declared content string has the exact expected value`() {
        val expected = mapOf(
            "TITLE" to "Секретарь",
            "SUBTITLE" to "Сводка и обязательства",
            "SUMMARY_NAME" to "Имя",
            "SUMMARY_BALANCE" to "У Вас на счету:",
            "SUMMARY_HOUSE" to "Дом",
            "SUMMARY_CAR" to "Машина",
            "SUMMARY_OIL" to "Нефть",
            "SUMMARY_LAND" to "Земля",
            "SUMMARY_DATE" to "Сегодня :",
            "COLUMN_KIND" to "Обязательство",
            "COLUMN_DEADLINE" to "Срок",
            "COLUMN_AMOUNT" to "Сумма",
            "KIND_LOAN" to "Погашение кредита",
            "KIND_DEPOSIT" to "Выплата вклада",
            "KIND_BIRTHDAY" to "День рождения",
            "KIND_HEATING" to "Отопление",
            "DEADLINE_WITHIN_YEAR" to "в течение года",
            "DEADLINE_TODAY" to "сегодня",
            "DEADLINE_MONTHLY" to "ежемесячно",
            "EMPTY_STATE" to "обязательств нет",
        )

        val actual = declaredStringConstants()

        assertEquals(expected, actual)
    }

    @Test
    fun `title matches the corpus verbatim`() {
        assertEquals("Секретарь", SecretaryMessages.TITLE)
    }

    @Test
    fun `summary labels reuse the canonical status panel strings`() {
        assertEquals(StatusPanel.ON_ACCOUNT, SecretaryMessages.SUMMARY_BALANCE)
        assertEquals(StatusPanel.HOUSE, SecretaryMessages.SUMMARY_HOUSE)
        assertEquals(StatusPanel.CAR, SecretaryMessages.SUMMARY_CAR)
        assertEquals(StatusPanel.OIL, SecretaryMessages.SUMMARY_OIL)
        assertEquals(StatusPanel.LAND, SecretaryMessages.SUMMARY_LAND)
        assertEquals(StatusPanel.TODAY, SecretaryMessages.SUMMARY_DATE)
    }

    @Test
    fun `loan and deposit row labels reuse the canonical payout labels`() {
        assertEquals(MonthMessages.LOAN_REPAYMENT_TITLE, SecretaryMessages.KIND_LOAN)
        assertEquals(MonthMessages.DEPOSIT_PAYOUT_TITLE, SecretaryMessages.KIND_DEPOSIT)
    }

    @Test
    fun `summary labels contain no computed amounts or dates`() {
        val labels = listOf(
            SecretaryMessages.SUMMARY_NAME,
            SecretaryMessages.SUMMARY_BALANCE,
            SecretaryMessages.SUMMARY_HOUSE,
            SecretaryMessages.SUMMARY_CAR,
            SecretaryMessages.SUMMARY_OIL,
            SecretaryMessages.SUMMARY_LAND,
            SecretaryMessages.SUMMARY_DATE,
        )

        labels.forEach { label ->
            assertTrue(label.none(Char::isDigit), "summary label must not contain a value: $label")
        }
    }

    @Test
    fun `deadline in months substitutes the ready month count verbatim`() {
        assertEquals("через 1 мес.", SecretaryMessages.deadlineInMonths(1))
        assertEquals("через 3 мес.", SecretaryMessages.deadlineInMonths(3))
        assertEquals("через 12 мес.", SecretaryMessages.deadlineInMonths(12))
    }

    @Test
    fun `deadline notations are exact`() {
        assertEquals("в течение года", SecretaryMessages.DEADLINE_WITHIN_YEAR)
        assertEquals("сегодня", SecretaryMessages.DEADLINE_TODAY)
        assertEquals("ежемесячно", SecretaryMessages.DEADLINE_MONTHLY)
    }

    @Test
    fun `empty state is exactly the approved wording`() {
        assertEquals("обязательств нет", SecretaryMessages.EMPTY_STATE)
    }

    @Test
    fun `content strings are single line and non blank`() {
        declaredStringConstants().forEach { (name, value) ->
            assertTrue(value.isNotBlank(), "$name must not be blank")
            assertFalse(value.contains('\n'), "$name must be a single line")
            assertFalse(value.contains('\r'), "$name must be a single line")
        }
    }

    private fun declaredStringConstants(): Map<String, String> =
        SecretaryMessages::class.java.declaredFields
            .filter { field -> field.type == String::class.java }
            .associate { field -> field.name to field.get(null) as String }
}
