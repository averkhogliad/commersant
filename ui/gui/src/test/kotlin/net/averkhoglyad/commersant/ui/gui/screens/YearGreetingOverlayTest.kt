@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import net.averkhoglyad.commersant.ui.shared.content.YearGreeting
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import net.averkhoglyad.commersant.ui.shared.party.YearGreetingBanner
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Годовое поздравление в общем оверлее сообщений: две строки баннера из данных
 * сообщения дословно, без денежных строк и числа года; подтверждение — общая
 * механика (Enter, NumPadEnter, клик), Space остаётся intent паузы, доска под
 * оверлеем остаётся.
 *
 * Строки баннера берутся из контент-слоя общего UI-модуля, как и сообщение в `PartyComponent`:
 * верстка обязана показать их дословно, не собирая игровые тексты сама.
 */
class YearGreetingOverlayTest {

    private val greetingMessage = PartyMessage(
        title = null,
        line = "",
        yearGreeting = YearGreetingBanner(
            prefix = YearGreeting.BANNER_PREFIX,
            suffix = YearGreeting.BANNER_SUFFIX,
        ),
    )

    private val houseMessage = PartyMessage(
        title = MonthMessages.HOUSE_TITLE,
        line = MonthMessages.chargeLine(BigDecimal("200.00")),
    )

    @Test
    fun `year greeting shows exactly two canonical banner lines above the board`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = greetingMessage,
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithTag(YEAR_GREETING_BANNER_TAG, useUnmergedTree = true)
                .onChildren()
                .assertCountEquals(2)
            onAllNodesWithText(YearGreeting.BANNER_PREFIX, useUnmergedTree = true)
                .assertCountEquals(1)
            onAllNodesWithText(YearGreeting.BANNER_SUFFIX, useUnmergedTree = true)
                .assertCountEquals(1)
            // Доска остаётся под оверлеем — оверлей не заменяет экран
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
        }

    @Test
    fun `year greeting has no charge title, charge line or amounts`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = greetingMessage,
                    onConfirmMessage = {},
                )
            }

            // В оверлее ровно две строки баннера: ни заголовка начисления, ни суммы, ни года.
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertTextEquals(
                YearGreeting.BANNER_PREFIX,
                YearGreeting.BANNER_SUFFIX,
            )
            onAllNodesWithText(MonthMessages.HOUSE_TITLE).assertCountEquals(0)
            onAllNodesWithText(MonthMessages.LAND_TITLE).assertCountEquals(0)
        }

    @Test
    fun `enter confirms year greeting exactly once`() = runDesktopComposeUiTest {
        val confirmations = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = true,
                onTogglePause = {},
                message = greetingMessage,
                onConfirmMessage = { confirmations.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, confirmations.value)
    }

    @Test
    fun `numpad enter confirms year greeting exactly once`() = runDesktopComposeUiTest {
        val confirmations = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = true,
                onTogglePause = {},
                message = greetingMessage,
                onConfirmMessage = { confirmations.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.NumPadEnter) }

        assertEquals(1, confirmations.value)
    }

    @Test
    fun `click on year greeting overlay confirms exactly once`() = runDesktopComposeUiTest {
        val confirmations = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = true,
                onTogglePause = {},
                message = greetingMessage,
                onConfirmMessage = { confirmations.value += 1 },
            )
        }

        onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).performClick()

        assertEquals(1, confirmations.value)
    }

    @Test
    fun `space toggles pause and does not confirm year greeting`() = runDesktopComposeUiTest {
        val confirmations = mutableStateOf(0)
        val pauses = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = true,
                onTogglePause = { pauses.value += 1 },
                message = greetingMessage,
                onConfirmMessage = { confirmations.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, pauses.value)
        assertEquals(0, confirmations.value)
        onNodeWithTag(YEAR_GREETING_BANNER_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `confirmation opens next queued message and last confirmation hides the overlay`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(greetingMessage)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {
                        message.value = if (message.value == greetingMessage) houseMessage else null
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            onAllNodesWithTag(YEAR_GREETING_BANNER_TAG, useUnmergedTree = true)
                .assertCountEquals(0)
            onNodeWithText(MonthMessages.HOUSE_TITLE).assertExists()
            onNodeWithText(MonthMessages.chargeLine(BigDecimal("200.00"))).assertExists()

            onRoot().performKeyInput { pressKey(Key.Enter) }

            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithText(MonthMessages.HOUSE_TITLE).assertCountEquals(0)
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
        }
}
