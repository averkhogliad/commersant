package net.averkhoglyad.commersant.ui.gui.theme

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Переключение пары Modern: требование «Тема оформления GUI» (`polish-gui-visual-style`). */
class CommersantThemeKindTest {

    @Test
    fun `toggle switches modern dark and modern light`() {
        assertEquals(CommersantThemeKind.MODERN_LIGHT, CommersantThemeKind.MODERN_DARK.toggled())
        assertEquals(CommersantThemeKind.MODERN_DARK, CommersantThemeKind.MODERN_LIGHT.toggled())
    }

    @Test
    fun `light flag distinguishes the modern pair`() {
        assertFalse(CommersantThemeKind.MODERN_DARK.isLight)
        assertTrue(CommersantThemeKind.MODERN_LIGHT.isLight)
    }
}
