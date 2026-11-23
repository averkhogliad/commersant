@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Экран меню: ровно два пункта; активация (Enter/клик) транслируется в intents
 * (сценарий «Отображение пунктов меню»).
 */
class MenuScreenTest {

    @Test
    fun `shows exactly the two menu items`() = runDesktopComposeUiTest {
        setContent { MenuScreen(onNewParty = {}, onExit = {}) }

        onAllNodesWithText("Новая партия").assertCountEquals(1)
        onAllNodesWithText("Выход").assertCountEquals(1)
    }

    @Test
    fun `click on item calls the intent`() = runDesktopComposeUiTest {
        var newPartyCalls = 0
        var exitCalls = 0
        setContent {
            MenuScreen(onNewParty = { newPartyCalls += 1 }, onExit = { exitCalls += 1 })
        }

        onNodeWithText("Новая партия").performClick()

        assertEquals(1, newPartyCalls)
        assertEquals(0, exitCalls)
    }

    @Test
    fun `enter key activates the selected item`() = runDesktopComposeUiTest {
        var newPartyCalls = 0
        var exitCalls = 0
        setContent {
            MenuScreen(onNewParty = { newPartyCalls += 1 }, onExit = { exitCalls += 1 })
        }

        // Выбор по умолчанию — первый пункт; Enter активирует его
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, newPartyCalls)
        assertEquals(0, exitCalls)
    }

    @Test
    fun `arrow keys move selection and enter activates it`() = runDesktopComposeUiTest {
        var newPartyCalls = 0
        var exitCalls = 0
        setContent {
            MenuScreen(onNewParty = { newPartyCalls += 1 }, onExit = { exitCalls += 1 })
        }

        onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(0, newPartyCalls)
        assertEquals(1, exitCalls)
    }
}
