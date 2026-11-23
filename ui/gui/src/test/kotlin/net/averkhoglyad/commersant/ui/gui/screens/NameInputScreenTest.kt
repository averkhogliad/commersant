@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import net.averkhoglyad.commersant.ui.shared.startup.NameInputComponent
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Экран «Новая игра»: заголовок, значение по умолчанию, правка отражается в state,
 * пустое подтверждение неактивно и не транслируется
 * (сценарии «Значение по умолчанию видно», «Правка отражается в состоянии»,
 * «Пустое поле неактивно»).
 */
class NameInputScreenTest {

    @Test
    fun `shows title and default value`() = runDesktopComposeUiTest {
        val component = NameInputComponent(onConfirm = {})
        setContent { NameInputScreen(component = component, onBack = {}) }

        onNodeWithText("Новая игра").assertExists()
        onNodeWithText("Игрок").assertExists()
        onNodeWithText("Начать").assertIsEnabled()
    }

    @Test
    fun `editing the field raises the value into state`() = runDesktopComposeUiTest {
        val component = NameInputComponent(onConfirm = {})
        setContent { NameInputScreen(component = component, onBack = {}) }

        onNodeWithText("Игрок").performTextClearance()
        onNode(hasSetTextAction()).performTextInput("Пётр")

        assertEquals("Пётр", component.state.value.value)
    }

    @Test
    fun `empty field disables confirmation and fires no intent`() = runDesktopComposeUiTest {
        val confirmed = mutableListOf<String>()
        val component = NameInputComponent(onConfirm = confirmed::add)
        setContent { NameInputScreen(component = component, onBack = {}) }

        onNodeWithText("Игрок").performTextClearance()
        runOnIdle { }
        onNodeWithText("Начать").assertIsNotEnabled()
        onNodeWithText("Начать").performClick()
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun `enter key confirms the current value`() = runDesktopComposeUiTest {
        val confirmed = mutableListOf<String>()
        val component = NameInputComponent(onConfirm = confirmed::add)
        setContent { NameInputScreen(component = component, onBack = {}) }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(listOf("Игрок"), confirmed)
    }

    @Test
    fun `escape key goes back to menu`() = runDesktopComposeUiTest {
        val component = NameInputComponent(onConfirm = {})
        var backCalls = 0
        setContent { NameInputScreen(component = component, onBack = { backCalls += 1 }) }

        onRoot().performKeyInput { pressKey(Key.Escape) }

        assertEquals(1, backCalls)
    }
}
