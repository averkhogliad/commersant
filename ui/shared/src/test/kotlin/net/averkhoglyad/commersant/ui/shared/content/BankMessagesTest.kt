package net.averkhoglyad.commersant.ui.shared.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Тексты банка из контент-слоя общего UI-модуля (spec `polish-estate-bank-panels`,
 * требование «Тексты банка и хром»): точная строка режима §14.3 и неизменность прежних
 * констант.
 */
class BankMessagesTest {

    // Строка режима CS 0000: 1E6B «Вы хотите» + 1E75 «взять [1] или дать [0]
    // деньги под проценты?», склеенные через пробел.

    @Test
    fun `mode prompt matches the corpus verbatim`() {
        assertEquals(
            "Вы хотите взять [1] или дать [0] деньги под проценты?",
            BankMessages.MODE_PROMPT,
        )
    }

    @Test
    fun `mode prompt keeps placeholders and boundaries`() {
        assertTrue(BankMessages.MODE_PROMPT.isNotEmpty())
        assertEquals(BankMessages.MODE_PROMPT.trim(), BankMessages.MODE_PROMPT)
        assertTrue(BankMessages.MODE_PROMPT.contains("[1]"))
        assertTrue(BankMessages.MODE_PROMPT.contains("[0]"))
        assertTrue(BankMessages.MODE_PROMPT.endsWith("?"))
    }

    @Test
    fun `existing constants stay unchanged`() {
        assertEquals("Банк Ivanov & Co.", BankMessages.BANK_TITLE)
        assertEquals("Какую сумму вы хотели бы взять:", BankMessages.ASK_LOAN_AMOUNT)
        assertEquals("Какую сумму вы хотели бы дать:", BankMessages.ASK_DEPOSIT_AMOUNT)
        assertEquals("Извините", BankMessages.SORRY)
        assertEquals("Это многовато!", BankMessages.TOO_MUCH)
    }

    // Вопрос срока CS 0000: 1D2D «На какой срок [1-11 месяцев]:» — срок прежде суммы
    // в диалогах кредита и вклада (дельта `add-bank-term`, `game/bank-ui`).

    @Test
    fun `term prompt matches the corpus verbatim`() {
        assertEquals("На какой срок [1-11 месяцев]:", BankMessages.ASK_TERM)
    }

    @Test
    fun `term prompt keeps the range placeholder and the trailing colon`() {
        assertTrue(BankMessages.ASK_TERM.isNotEmpty())
        assertEquals(BankMessages.ASK_TERM.trim(), BankMessages.ASK_TERM)
        assertTrue(BankMessages.ASK_TERM.contains("[1-11 месяцев]"))
        assertTrue(BankMessages.ASK_TERM.endsWith(":"))
    }
}
