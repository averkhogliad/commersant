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
}
