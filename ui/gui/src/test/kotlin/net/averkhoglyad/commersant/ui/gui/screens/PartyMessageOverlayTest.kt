@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import net.averkhoglyad.commersant.core.domain.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.startup.PartyMessage
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Оверлей сообщения партии: модальный слой поверх доски, готовые строки
 * `PartyMessage`, подтверждение по Enter, Space остаётся intent паузы.
 *
 * Строки сообщения — данные теста, как и подписи панели в [PartyScreenTest]:
 * верстка обязана показать их дословно, не собирая игровые тексты сама.
 */
class PartyMessageOverlayTest {

    private val houseMessage = PartyMessage(title = "Счет за дом", line = "Вы должны 200")
    private val landMessage = PartyMessage(title = "Счет за землю", line = "Вы должны 75")
    private val incomeMessage = PartyMessage(title = null, line = "Вы должны 350")

    @Test
    fun `no message keeps board as before and shows no overlay`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = null,
                onConfirmMessage = {},
            )
        }

        onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
    }

    @Test
    fun `message shows title and ready charge line above the board`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = houseMessage,
                onConfirmMessage = {},
            )
        }

        onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
        onNodeWithText("Счет за дом").assertExists()
        onNodeWithText("Вы должны 200").assertExists()
        // Доска остаётся под оверлеем — оверлей не заменяет экран
        onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
    }

    @Test
    fun `message without canonical title shows only the charge line`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = incomeMessage,
                onConfirmMessage = {},
            )
        }

        onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
        onNodeWithText("Вы должны 350").assertExists()
        onAllNodesWithText("Счет за дом").assertCountEquals(0)
        onAllNodesWithText("Счет за землю").assertCountEquals(0)
    }

    @Test
    fun `message with an empty line draws only the canonical title`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = PartyMessage(title = EstateMessages.SORRY, line = ""),
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onAllNodesWithText(EstateMessages.SORRY).assertCountEquals(1)
            // Механически пустая строка не выдаётся за текст: пустого текстового узла нет
            onAllNodesWithText("").assertCountEquals(0)
        }

    @Test
    fun `stock rejection message draws the canonical second line`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = PartyMessage(
                        title = EstateMessages.SORRY,
                        line = EstateMessages.NO_LAND,
                    ),
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onAllNodesWithText(EstateMessages.SORRY).assertCountEquals(1)
            onAllNodesWithText(EstateMessages.NO_LAND).assertCountEquals(1)
        }

    @Test
    fun `enter confirms current message exactly once`() = runDesktopComposeUiTest {
        val confirmations = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = houseMessage,
                onConfirmMessage = { confirmations.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, confirmations.value)
    }

    @Test
    fun `enter without message has no effect`() = runDesktopComposeUiTest {
        val confirmations = mutableStateOf(0)
        val pauses = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
                message = null,
                onConfirmMessage = { confirmations.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(0, confirmations.value)
        assertEquals(0, pauses.value)
    }

    @Test
    fun `space toggles pause and does not confirm the message`() = runDesktopComposeUiTest {
        val confirmations = mutableStateOf(0)
        val pauses = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
                message = houseMessage,
                onConfirmMessage = { confirmations.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, pauses.value)
        assertEquals(0, confirmations.value)
        onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
    }

    @Test
    fun `next message replaces current and last confirmation hides the overlay`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(houseMessage)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {
                        message.value = if (message.value == houseMessage) landMessage else null
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            onNodeWithText("Счет за землю").assertExists()
            onNodeWithText("Вы должны 75").assertExists()
            onAllNodesWithText("Вы должны 200").assertCountEquals(0)

            onRoot().performKeyInput { pressKey(Key.Enter) }

            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithText("Вы должны 75").assertCountEquals(0)
        }
}
