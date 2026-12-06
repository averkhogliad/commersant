package net.averkhoglyad.commersant.ui.shared.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Тексты имущества из контент-слоя общего UI-модуля (spec `add-estate-trade-ui`,
 * требование «Тексты имущества и хром»): точные строки корпуса §14.4–§14.6, включая
 * ведущие
 * пробелы единиц.
 */
class EstateMessagesTest {

    // Строки CS 0000: 412D «Ваша Собственность», 32CF/4295 «Сколько акров:»,
    // 3374/4358 «Сколько баррелей:», 324C/42A4 «Простите», 42AD «У вас нет столько земли»,
    // 436A «У вас нет столько нефти», 41C5 « акров», 41E4 « баррелей»

    @Test
    fun `canonical strings match the corpus verbatim`() {
        assertEquals("Ваша Собственность", EstateMessages.PROPERTY_TITLE)
        assertEquals("Сколько акров:", EstateMessages.ASK_ACRES)
        assertEquals("Сколько баррелей:", EstateMessages.ASK_BARRELS)
        assertEquals("Простите", EstateMessages.SORRY)
        assertEquals("У вас нет столько земли", EstateMessages.NO_LAND)
        assertEquals("У вас нет столько нефти", EstateMessages.NO_OIL)
        assertEquals(" акров", EstateMessages.ACRES)
        assertEquals(" баррелей", EstateMessages.BARRELS)
    }

    @Test
    fun `units keep canonical leading space`() {
        assertTrue(EstateMessages.ACRES.startsWith(" "))
        assertTrue(EstateMessages.BARRELS.startsWith(" "))
    }
}
