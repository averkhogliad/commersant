@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.content.BankMessages
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.shared.startup.BankOperationKind
import net.averkhoglyad.commersant.ui.shared.startup.BankPanelState
import net.averkhoglyad.commersant.ui.shared.startup.PartyMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Банковская панель GUI: модальный оверлей поверх доски экрана партии.
 *
 * Проверяются вход (кнопка «Банк», F1) и выход (Esc, «Закрыть»), канонические тексты
 * контента ядра ([BankMessages]) и хром адаптера, значения снапшота целыми гроблями,
 * переключатель операции, поле суммы, активность подтверждения и отсутствие интента
 * при неактивном подтверждении, клавиатурная карта с приоритетом сообщения и
 * сохранение Space-паузы вне панели. Существующий [BankPanelTest] проверяет суммы
 * панели показателей и здесь не дублируется; значения фикстуры [TestSessions] —
 * `50000`/`1200`/`3000`. Локаль фиксирована, как в остальных тестах панели.
 */
class BankPanelScreenTest {

    private lateinit var defaultLocale: Locale

    @BeforeEach
    fun fixLocale() {
        defaultLocale = Locale.getDefault()
        Locale.setDefault(Locale("ru", "RU"))
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    private val message = PartyMessage(title = "Счет за дом", line = "Вы должны 200")

    @Test
    fun `closed panel keeps the board and shows the bank entry button`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {})
        }

        onAllNodesWithTag(BANK_PANEL_OVERLAY_TAG).assertCountEquals(0)
        onNodeWithTag(BANK_ENTRY_BUTTON_TAG).assertExists()
        onNodeWithText("У Вас на счету:").assertExists()
    }

    @Test
    fun `bank button calls the open intent`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                onOpenBankPanel = { opens.value += 1 },
            )
        }

        onNodeWithTag(BANK_ENTRY_BUTTON_TAG).performClick()

        assertEquals(1, opens.value)
        onAllNodesWithTag(BANK_PANEL_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `f1 calls the open intent`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                onOpenBankPanel = { opens.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.F1) }

        assertEquals(1, opens.value)
    }

    @Test
    fun `panel shows canonical title and snapshot values as whole grobels`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(),
                )
            }

            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithText(BankMessages.BANK_TITLE).assertExists()
            onNodeWithTag(BANK_BALANCE_VALUE_TAG).assertTextEquals("50000")
            onNodeWithTag(BANK_DEPOSITS_VALUE_TAG).assertTextEquals("1200")
            onNodeWithTag(BANK_LOANS_VALUE_TAG).assertTextEquals("3000")

            // Дробных видов сумм на верстке нет
            listOf("50000.00", "1200.00", "3000.00")
                .forEach { onAllNodesWithText(it).assertCountEquals(0) }
        }

    @Test
    fun `deposit operation asks the canonical deposit question`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(operation = BankOperationKind.DEPOSIT),
            )
        }

        onNodeWithText(BankMessages.ASK_DEPOSIT_AMOUNT).assertExists()
        onAllNodesWithText(BankMessages.ASK_LOAN_AMOUNT).assertCountEquals(0)
    }

    @Test
    fun `loan operation asks the canonical loan question`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(operation = BankOperationKind.LOAN),
            )
        }

        onNodeWithText(BankMessages.ASK_LOAN_AMOUNT).assertExists()
        onAllNodesWithText(BankMessages.ASK_DEPOSIT_AMOUNT).assertCountEquals(0)
    }

    @Test
    fun `operation switch calls the selection intent`() = runDesktopComposeUiTest {
        val selections = mutableStateOf(emptyList<BankOperationKind>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(),
                onSelectBankOperation = { selections.value = selections.value + it },
            )
        }

        onNodeWithTag(BANK_LOAN_OPTION_TAG).performClick()
        onNodeWithTag(BANK_DEPOSIT_OPTION_TAG).performClick()

        assertEquals(
            listOf(BankOperationKind.LOAN, BankOperationKind.DEPOSIT),
            selections.value,
        )
    }

    @Test
    fun `empty amount disables confirmation and never calls the intent`() =
        runDesktopComposeUiTest {
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(amount = ""),
                    onConfirmBankOperation = { confirms.value += 1 },
                )
            }

            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(BANK_AMOUNT_HINT_TAG).assertExists()
            onNodeWithText("Введите сумму").assertExists()

            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performTouchInput { click() }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(0, confirms.value)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `non numeric amount disables confirmation and keeps the hint`() =
        runDesktopComposeUiTest {
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(amount = "abc"),
                    onConfirmBankOperation = { confirms.value += 1 },
                )
            }

            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(BANK_AMOUNT_HINT_TAG).assertExists()

            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performTouchInput { click() }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(0, confirms.value)
        }

    @Test
    fun `zero amount disables confirmation`() = runDesktopComposeUiTest {
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(amount = "0"),
                onConfirmBankOperation = { confirms.value += 1 },
            )
        }

        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(0, confirms.value)
    }

    @Test
    fun `negative amount disables confirmation`() = runDesktopComposeUiTest {
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(amount = "-5"),
                onConfirmBankOperation = { confirms.value += 1 },
            )
        }

        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(0, confirms.value)
    }

    @Test
    fun `amount input calls the update intent`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(BankPanelState())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = panel.value,
                onUpdateBankAmount = { panel.value = panel.value.copy(amount = it) },
            )
        }

        onNodeWithTag(BANK_AMOUNT_FIELD_TAG).performTextInput("400")

        assertEquals("400", panel.value.amount)
        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsEnabled()
    }

    @Test
    fun `confirm click calls the operation intent exactly once`() = runDesktopComposeUiTest {
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(amount = "400"),
                onConfirmBankOperation = { confirms.value += 1 },
            )
        }

        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsEnabled()
        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performClick()

        assertEquals(1, confirms.value)
    }

    @Test
    fun `confirm enter calls the operation intent exactly once`() = runDesktopComposeUiTest {
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(amount = "400"),
                onConfirmBankOperation = { confirms.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, confirms.value)
    }

    @Test
    fun `balance boundary keeps confirmation enabled because the ui checks no balance`() =
        runDesktopComposeUiTest {
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(amount = "50000"),
                    onConfirmBankOperation = { confirms.value += 1 },
                )
            }

            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performClick()

            assertEquals(1, confirms.value)
        }

    @Test
    fun `esc calls the close intent`() = runDesktopComposeUiTest {
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(),
                onCloseBankPanel = { closes.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Escape) }

        assertEquals(1, closes.value)
    }

    @Test
    fun `close button calls the close intent`() = runDesktopComposeUiTest {
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(),
                onCloseBankPanel = { closes.value += 1 },
            )
        }

        onNodeWithTag(BANK_CLOSE_BUTTON_TAG).performClick()

        assertEquals(1, closes.value)
    }

    @Test
    fun `esc with an open message does not close the panel`() = runDesktopComposeUiTest {
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = message,
                bankPanel = BankPanelState(),
                onCloseBankPanel = { closes.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Escape) }

        assertEquals(0, closes.value)
        onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
    }

    @Test
    fun `enter with an open message confirms the message not the operation`() =
        runDesktopComposeUiTest {
            val messageConfirmations = mutableStateOf(0)
            val operationConfirmations = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message,
                    onConfirmMessage = { messageConfirmations.value += 1 },
                    bankPanel = BankPanelState(amount = "400"),
                    onConfirmBankOperation = { operationConfirmations.value += 1 },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, messageConfirmations.value)
            assertEquals(0, operationConfirmations.value)
        }

    @Test
    fun `space inside the open panel does not pause`() = runDesktopComposeUiTest {
        val pauses = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
                bankPanel = BankPanelState(),
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(0, pauses.value)
        onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
    }

    @Test
    fun `space without the panel and message still pauses`() = runDesktopComposeUiTest {
        val pauses = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, pauses.value)
    }

    @Test
    fun `enter without the message and panel is a no-op`() = runDesktopComposeUiTest {
        val messageConfirmations = mutableStateOf(0)
        val operationConfirmations = mutableStateOf(0)
        val pauses = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
                message = null,
                onConfirmMessage = { messageConfirmations.value += 1 },
                bankPanel = null,
                onConfirmBankOperation = { operationConfirmations.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(0, messageConfirmations.value)
        assertEquals(0, operationConfirmations.value)
        assertEquals(0, pauses.value)
    }

    @Test
    fun `panel and message render together with the message on top`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message,
                    bankPanel = BankPanelState(),
                )
            }

            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithText("Счет за дом").assertExists()
            onNodeWithText("Вы должны 200").assertExists()
            // Панель остаётся отрисованной под сообщением
            onNodeWithText(BankMessages.BANK_TITLE).assertExists()
        }

    @Test
    fun `snapshot update refreshes the panel values without extra intents`() =
        runDesktopComposeUiTest {
            val session = mutableStateOf(TestSessions.startOfDay)
            val intents = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = session.value,
                    paused = false,
                    onTogglePause = { intents.value += 1 },
                    bankPanel = BankPanelState(),
                    onOpenBankPanel = { intents.value += 1 },
                    onCloseBankPanel = { intents.value += 1 },
                    onSelectBankOperation = { intents.value += 1 },
                    onUpdateBankAmount = { intents.value += 1 },
                    onConfirmBankOperation = { intents.value += 1 },
                )
            }

            onNodeWithTag(BANK_BALANCE_VALUE_TAG).assertTextEquals("50000")
            onNodeWithTag(BANK_DEPOSITS_VALUE_TAG).assertTextEquals("1200")
            onNodeWithTag(BANK_LOANS_VALUE_TAG).assertTextEquals("3000")

            val updated = TestSessions.startOfDay.copy(
                player = TestSessions.startOfDay.player.copy(balance = BigDecimal("77777.00")),
                bank = TestSessions.startOfDay.bank.copy(
                    depositsTotal = BigDecimal("1357.00"),
                    loansTotal = BigDecimal("9753.00"),
                ),
            )
            runOnIdle { session.value = updated }

            onNodeWithTag(BANK_BALANCE_VALUE_TAG).assertTextEquals("77777")
            onNodeWithTag(BANK_DEPOSITS_VALUE_TAG).assertTextEquals("1357")
            onNodeWithTag(BANK_LOANS_VALUE_TAG).assertTextEquals("9753")
            onAllNodesWithText("50000").assertCountEquals(0)
            onAllNodesWithText("1200").assertCountEquals(0)
            onAllNodesWithText("3000").assertCountEquals(0)
            assertEquals(0, intents.value)
        }

    @Test
    fun `zero snapshot values render as whole zeros`() = runDesktopComposeUiTest {
        val zeroSession: GameSession = TestSessions.startOfDay.copy(
            player = TestSessions.startOfDay.player.copy(balance = BigDecimal("0.00")),
            bank = TestSessions.startOfDay.bank.copy(
                depositsTotal = BigDecimal("0.00"),
                loansTotal = BigDecimal("0.00"),
            ),
        )
        setContent {
            PartyScreen(
                session = zeroSession,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(),
            )
        }

        onNodeWithTag(BANK_BALANCE_VALUE_TAG).assertTextEquals("0")
        onNodeWithTag(BANK_DEPOSITS_VALUE_TAG).assertTextEquals("0")
        onNodeWithTag(BANK_LOANS_VALUE_TAG).assertTextEquals("0")
        onAllNodesWithText("0.00").assertCountEquals(0)
    }
}
