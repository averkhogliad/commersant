@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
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
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.shared.content.BankMessages
import net.averkhoglyad.commersant.ui.shared.party.BankOperationKind
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Банковская панель GUI: модальный оверлей поверх доски экрана партии.
 *
 * Проверяются вход (кнопка «Банк», F1) и выход (Esc, «Закрыть»), канонические тексты
 * контент-слоя общего UI-модуля ([BankMessages]) и хром адаптера, значения снапшота целыми гроблями,
 * начальное состояние без шага суммы, выбор операции «Взять»/«Дать», шаг суммы с
 * каноническим вопросом и полем, «Подтвердить»/«Отмена» только внутри шага, скрытие
 * шага после отмены и подтверждения при открытой панели, активность подтверждения на
 * пустых, нечисловых и граничных суммах, клавиатурная карта с приоритетом сообщения и
 * сохранение Space-паузы вне панели (design `polish-estate-bank-panels` §4, §7).
 * Существующий [BankPanelTest] проверяет суммы панели показателей и здесь не
 * дублируется; значения фикстуры [TestSessions] — `50000`/`1200`/`3000`. Локаль
 * фиксирована, как в остальных тестах панели.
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

    // AC1: начальное состояние — заголовок, значения снапшота, строка режима и операции.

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
    fun `initial panel shows the canonical mode prompt and the two operation buttons`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(),
                )
            }

            onNodeWithTag(BANK_MODE_PROMPT_TAG).assertTextEquals(BankMessages.MODE_PROMPT)
            onNodeWithTag(BANK_LOAN_OPTION_TAG).assertTextEquals("Взять")
            onNodeWithTag(BANK_DEPOSIT_OPTION_TAG).assertTextEquals("Дать")
            onNodeWithTag(BANK_CLOSE_BUTTON_TAG).assertTextEquals("Закрыть")

            // Подписей прежних переключателей на кнопках нет
            onAllNodesWithText("Вклад").assertCountEquals(0)
            onAllNodesWithText("Заём").assertCountEquals(0)
        }

    @Test
    fun `initial panel has no amount step and enter does not confirm`() =
        runDesktopComposeUiTest {
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(),
                    onConfirmBankOperation = { confirms.value += 1 },
                )
            }

            onAllNodesWithTag(BANK_AMOUNT_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_AMOUNT_HINT_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_CONFIRM_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_CANCEL_BUTTON_TAG).assertCountEquals(0)

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(0, confirms.value)
            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
        }

    // AC2: выбор операции открывает шаг своей операции и передаёт интент.

    @Test
    fun `operation buttons call the selection intent with loan and deposit`() =
        runDesktopComposeUiTest {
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
    fun `selecting an operation opens its step with the canonical question`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(BankPanelState())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = panel.value,
                    onSelectBankOperation = {
                        panel.value = panel.value.copy(operation = it, amount = "")
                    },
                )
            }

            // До выбора вопроса и поля нет
            onAllNodesWithTag(BANK_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_AMOUNT_FIELD_TAG).assertCountEquals(0)

            onNodeWithTag(BANK_LOAN_OPTION_TAG).performClick()

            assertEquals(BankPanelState(operation = BankOperationKind.LOAN), panel.value)
            onNodeWithTag(BANK_QUESTION_TAG).assertTextEquals(BankMessages.ASK_LOAN_AMOUNT)
            onNodeWithTag(BANK_AMOUNT_FIELD_TAG).assertExists()

            onNodeWithTag(BANK_DEPOSIT_OPTION_TAG).performClick()

            assertEquals(BankPanelState(operation = BankOperationKind.DEPOSIT), panel.value)
            onNodeWithTag(BANK_QUESTION_TAG).assertTextEquals(BankMessages.ASK_DEPOSIT_AMOUNT)
            onNodeWithTag(BANK_AMOUNT_FIELD_TAG).assertExists()
        }

    @Test
    fun `deposit step asks the canonical term and deposit questions`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(operation = BankOperationKind.DEPOSIT),
            )
        }

        // Срок спрашивается прежде суммы, как в диалогах оригинала (§14.3);
        // срок выбирается степпером — невалидный ввод невозможен.
        onNodeWithTag(BANK_TERM_QUESTION_TAG).assertTextEquals(BankMessages.ASK_TERM)
        onNodeWithTag(BANK_TERM_VALUE_TAG).assertTextEquals("—")
        onNodeWithTag(BANK_TERM_STEP_DOWN_TAG).assertIsNotEnabled()
        onNodeWithTag(BANK_TERM_STEP_UP_TAG).assertIsEnabled()
        onNodeWithTag(BANK_QUESTION_TAG).assertTextEquals(BankMessages.ASK_DEPOSIT_AMOUNT)
        onNodeWithTag(BANK_AMOUNT_FIELD_TAG).assertExists()
        onNodeWithTag(BANK_AMOUNT_HINT_TAG).assertTextEquals("Введите целое число")
        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        onNodeWithTag(BANK_CANCEL_BUTTON_TAG).assertExists()
        onAllNodesWithText(BankMessages.ASK_LOAN_AMOUNT).assertCountEquals(0)
    }

    @Test
    fun `loan step asks the canonical term and loan questions`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(operation = BankOperationKind.LOAN),
            )
        }

        onNodeWithTag(BANK_TERM_QUESTION_TAG).assertTextEquals(BankMessages.ASK_TERM)
        onNodeWithTag(BANK_TERM_VALUE_TAG).assertTextEquals("—")
        onNodeWithTag(BANK_TERM_STEP_DOWN_TAG).assertIsNotEnabled()
        onNodeWithTag(BANK_QUESTION_TAG).assertTextEquals(BankMessages.ASK_LOAN_AMOUNT)
        onNodeWithTag(BANK_AMOUNT_FIELD_TAG).assertExists()
        onNodeWithTag(BANK_AMOUNT_HINT_TAG).assertTextEquals("Введите целое число")
        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        onNodeWithTag(BANK_CANCEL_BUTTON_TAG).assertExists()
        onAllNodesWithText(BankMessages.ASK_DEPOSIT_AMOUNT).assertCountEquals(0)
    }

    // AC3: отмена и подтверждение скрывают шаг, панель остаётся открытой.

    @Test
    fun `cancel hides the step and keeps the panel open`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(
            BankPanelState(operation = BankOperationKind.DEPOSIT, amount = "400"),
        )
        val cancels = mutableStateOf(0)
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = panel.value,
                onCancelBankStep = {
                    cancels.value += 1
                    panel.value = BankPanelState()
                },
                onCloseBankPanel = { closes.value += 1 },
            )
        }

        onNodeWithTag(BANK_AMOUNT_FIELD_TAG).assertTextEquals("400")
        onNodeWithTag(BANK_CANCEL_BUTTON_TAG).performClick()

        assertEquals(1, cancels.value)
        assertEquals(0, closes.value)
        assertEquals(BankPanelState(), panel.value)
        onAllNodesWithTag(BANK_AMOUNT_STEP_TAG).assertCountEquals(0)
        onAllNodesWithTag(BANK_QUESTION_TAG).assertCountEquals(0)
        onAllNodesWithTag(BANK_AMOUNT_FIELD_TAG).assertCountEquals(0)
        onAllNodesWithTag(BANK_AMOUNT_HINT_TAG).assertCountEquals(0)
        onAllNodesWithTag(BANK_CONFIRM_BUTTON_TAG).assertCountEquals(0)
        onAllNodesWithTag(BANK_CANCEL_BUTTON_TAG).assertCountEquals(0)
        onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
        onNodeWithTag(BANK_LOAN_OPTION_TAG).assertExists()
        onNodeWithTag(BANK_DEPOSIT_OPTION_TAG).assertExists()

        // «Закрыть» доступна в любом состоянии
        onNodeWithTag(BANK_CLOSE_BUTTON_TAG).performClick()

        assertEquals(1, closes.value)
        assertEquals(1, cancels.value)
    }

    @Test
    fun `confirm closes the step calls the operation once and leaves the panel open`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(
                BankPanelState(operation = BankOperationKind.DEPOSIT, amount = "400", term = 3),
            )
            val confirms = mutableStateOf(0)
            val cancels = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = panel.value,
                    onConfirmBankOperation = {
                        confirms.value += 1
                        panel.value = BankPanelState()
                    },
                    onCancelBankStep = { cancels.value += 1 },
                )
            }

            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performClick()

            assertEquals(1, confirms.value)
            assertEquals(0, cancels.value)
            assertEquals(BankPanelState(), panel.value)
            onAllNodesWithTag(BANK_AMOUNT_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_CONFIRM_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(BANK_CANCEL_BUTTON_TAG).assertCountEquals(0)
            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
            // Панель не открывает сообщение сама: результат идёт через компонент
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    // AC4/AC5: пустые, нечисловые, нулевые и граничные суммы.

    @Test
    fun `empty and unparsed amounts disable confirmation and never call the intent`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(BankPanelState(operation = BankOperationKind.DEPOSIT))
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = panel.value,
                    onConfirmBankOperation = { confirms.value += 1 },
                )
            }

            listOf("", "abc").forEach { amount ->
                runOnIdle { panel.value = panel.value.copy(amount = amount) }

                onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
                onNodeWithTag(BANK_AMOUNT_HINT_TAG).assertTextEquals("Введите целое число")
                onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performTouchInput { click() }
                onRoot().performKeyInput { pressKey(Key.Enter) }

                assertEquals(0, confirms.value, "сумма «$amount» не подтверждается")
            }

            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
        }

    @Test
    fun `zero negative and sub-cent amounts disable confirmation`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(
            BankPanelState(operation = BankOperationKind.DEPOSIT, term = 3),
        )
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = panel.value,
                onConfirmBankOperation = { confirms.value += 1 },
            )
        }

        // Срок выбран: блокирует только сумма — нулевая, отрицательная или дробная.
        listOf("0", "-5", "0.001", "0.01", "400,50").forEach { amount ->
            runOnIdle { panel.value = panel.value.copy(amount = amount) }

            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(BANK_AMOUNT_HINT_TAG).assertTextEquals("Введите целое число")
            onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performTouchInput { click() }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(0, confirms.value, "сумма «$amount» не подтверждается")
        }
    }

    @Test
    fun `whole positive amounts enable confirmation and the ui checks no balance`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(BankPanelState(operation = BankOperationKind.DEPOSIT))
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = panel.value,
                    onConfirmBankOperation = { confirms.value += 1 },
                )
            }

            // 1 — минимальная целая; 400 — обычная; 50001 сверх баланса проходит
            // проверку UI: бизнес-правила баланса остаются движку.
            listOf("1", "400", "50001").forEachIndexed { index, amount ->
                runOnIdle {
                    panel.value = BankPanelState(
                        BankOperationKind.DEPOSIT,
                        amount = amount,
                        term = 3,
                    )
                }

                onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsEnabled()
                onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).performClick()

                assertEquals(index + 1, confirms.value, "сумма «$amount» подтверждается")
            }
        }

    // AC4: ввод и подтверждение шага.

    @Test
    fun `amount input calls the update intent`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(
            BankPanelState(operation = BankOperationKind.DEPOSIT, term = 3),
        )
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
                bankPanel = BankPanelState(
                    operation = BankOperationKind.DEPOSIT,
                    amount = "400",
                    term = 3,
                ),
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
                bankPanel = BankPanelState(
                    operation = BankOperationKind.DEPOSIT,
                    amount = "400",
                    term = 3,
                ),
                onConfirmBankOperation = { confirms.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, confirms.value)
    }

    // AC3/AC7: выход, приоритет сообщения и Space.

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
                    bankPanel = BankPanelState(
                        operation = BankOperationKind.DEPOSIT,
                        amount = "400",
                    ),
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
                    onCancelBankStep = { intents.value += 1 },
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

    // Клавиатура и фокус панели: выбор операции цифрами, шаг суммы и возврат фокуса.

    @Test
    fun `digit keys open the matching operation step`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(BankPanelState())
        val selections = mutableStateOf(emptyList<BankOperationKind>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = panel.value,
                onSelectBankOperation = {
                    selections.value = selections.value + it
                    panel.value = panel.value.copy(operation = it, amount = "")
                },
            )
        }

        onRoot().performKeyInput { pressKey(Key.One) }

        assertEquals(BankOperationKind.LOAN, panel.value.operation)
        onNodeWithTag(BANK_AMOUNT_FIELD_TAG).assertExists()

        runOnIdle { panel.value = BankPanelState() }
        onRoot().performKeyInput { pressKey(Key.Zero) }

        assertEquals(BankOperationKind.DEPOSIT, panel.value.operation)

        // Цифровая клавиатура выбирает те же операции.
        runOnIdle { panel.value = BankPanelState() }
        onRoot().performKeyInput { pressKey(Key.NumPad1) }

        assertEquals(BankOperationKind.LOAN, panel.value.operation)

        runOnIdle { panel.value = BankPanelState() }
        onRoot().performKeyInput { pressKey(Key.NumPad0) }

        assertEquals(BankOperationKind.DEPOSIT, panel.value.operation)
        assertEquals(
            listOf(
                BankOperationKind.LOAN,
                BankOperationKind.DEPOSIT,
                BankOperationKind.LOAN,
                BankOperationKind.DEPOSIT,
            ),
            selections.value,
        )
    }

    @Test
    fun `esc cancels the amount step while digits and space stay in the field`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(
                BankPanelState(operation = BankOperationKind.LOAN, amount = "1"),
            )
            val selections = mutableStateOf(emptyList<BankOperationKind>())
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    bankPanel = panel.value,
                    onSelectBankOperation = {
                        selections.value = selections.value + it
                        panel.value = panel.value.copy(operation = it, amount = "", term = null)
                    },
                    onUpdateBankAmount = { panel.value = panel.value.copy(amount = it) },
                    onStepBankTerm = { delta ->
                        val p = panel.value
                        panel.value = when {
                            p.term == null && delta > 0 -> p.copy(term = 1)
                            p.term == null -> p
                            else -> p.copy(term = ((p.term ?: 1) + delta).coerceIn(1, 11))
                        }
                    },
                    onCancelBankStep = {
                        cancels.value += 1
                        panel.value = BankPanelState()
                    },
                    onCloseBankPanel = { closes.value += 1 },
                )
            }

            // Фокус при открытии шага — в кнопке «−» контрола срока.
            onNodeWithTag(BANK_TERM_VALUE_TAG).assertIsFocused()

            // Открытый шаг: цифры и Space не перехватываются картой экрана — операция
            // и поля шага остаются сфокусированному вводу (текст суммы не меняется).
            onRoot().performKeyInput { pressKey(Key.Zero) }
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(BankOperationKind.LOAN, panel.value.operation)
            assertEquals(emptyList<BankOperationKind>(), selections.value)
            assertEquals(0, pauses.value)
            assertEquals("1", panel.value.amount)
            assertNull(panel.value.term)
            onNodeWithTag(BANK_TERM_VALUE_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, cancels.value)
            assertEquals(0, closes.value)
            assertEquals(BankPanelState(), panel.value)
            onAllNodesWithTag(BANK_AMOUNT_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()

            // Без шага Esc закрывает панель.
            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
        }

    @Test
    fun `an amount step takes focus and closing it returns focus to the screen`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf<BankPanelState?>(BankPanelState())
            val confirms = mutableStateOf(0)
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = panel.value,
                    onSelectBankOperation = {
                        panel.value = BankPanelState(operation = it)
                    },
                    onUpdateBankAmount = { panel.value = panel.value?.copy(amount = it) },
                    onStepBankTerm = { delta ->
                        panel.value = panel.value?.let { p ->
                            when {
                                p.term == null && delta > 0 -> p.copy(term = 1)
                                p.term == null -> p
                                else -> p.copy(term = ((p.term ?: 1) + delta).coerceIn(1, 11))
                            }
                        }
                    },
                    onConfirmBankOperation = {
                        confirms.value += 1
                        panel.value = panel.value?.copy(operation = null, amount = "", term = null)
                    },
                    onCancelBankStep = {
                        cancels.value += 1
                        panel.value = panel.value?.copy(operation = null, amount = "", term = null)
                    },
                    onCloseBankPanel = {
                        closes.value += 1
                        panel.value = null
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.One) }

            assertEquals(BankOperationKind.LOAN, panel.value?.operation)
            onNodeWithTag(BANK_TERM_VALUE_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, cancels.value)
            onAllNodesWithTag(BANK_AMOUNT_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            // Повторное нажатие после отмены снова открывает шаг и забирает фокус в контрол срока.
            onRoot().performKeyInput { pressKey(Key.One) }

            assertEquals(BankOperationKind.LOAN, panel.value?.operation)
            onNodeWithTag(BANK_TERM_VALUE_TAG).assertIsFocused()

            // Сумма клавиатурой, выбор срока — стрелкой ↑ («—» → 1), затем Enter.
            runOnIdle { panel.value = panel.value?.copy(amount = "400") }
            onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, confirms.value)
            onAllNodesWithTag(BANK_AMOUNT_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
            onAllNodesWithTag(BANK_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()
        }

    // Срок операции: контрол, стрелки и карточка условий сделки.

    @Test
    fun `term stepper selects the range and clamps at its bounds`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(
            BankPanelState(operation = BankOperationKind.DEPOSIT, amount = "400"),
        )
        val steps = mutableStateOf(emptyList<Int>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = panel.value,
                onStepBankTerm = { delta ->
                    val p = panel.value
                    val stepped = when {
                        p.term == null && delta > 0 -> 1
                        p.term == null -> null
                        else -> ((p.term ?: 1) + delta).coerceIn(1, 11)
                    }
                    steps.value = steps.value + delta
                    panel.value = p.copy(term = stepped)
                },
            )
        }

        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsNotEnabled()

        // «+» без выбранного срока выбирает минимальный, подтверждение оживает.
        onNodeWithTag(BANK_TERM_STEP_UP_TAG).performClick()
        onNodeWithTag(BANK_TERM_VALUE_TAG).assertTextEquals("1")
        onNodeWithTag(BANK_CONFIRM_BUTTON_TAG).assertIsEnabled()

        // Подъём до 11; выше — кнопка «+» отключена, шаги дальше не приходят.
        repeat(10) { onNodeWithTag(BANK_TERM_STEP_UP_TAG).performClick() }
        onNodeWithTag(BANK_TERM_VALUE_TAG).assertTextEquals("11")
        onNodeWithTag(BANK_TERM_STEP_UP_TAG).assertIsNotEnabled()
        onNodeWithTag(BANK_TERM_STEP_DOWN_TAG).assertIsEnabled()

        // Спуск до 1; ниже — кнопка «−» отключена.
        repeat(10) { onNodeWithTag(BANK_TERM_STEP_DOWN_TAG).performClick() }
        onNodeWithTag(BANK_TERM_VALUE_TAG).assertTextEquals("1")
        onNodeWithTag(BANK_TERM_STEP_DOWN_TAG).assertIsNotEnabled()

        assertEquals(List(11) { 1 } + List(10) { -1 }, steps.value)
    }

    @Test
    fun `arrow keys step the term with an open step and are ignored without one`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(BankPanelState())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = panel.value,
                    onSelectBankOperation = {
                        panel.value = panel.value.copy(operation = it, amount = "", term = null)
                    },
                    onStepBankTerm = { delta ->
                        val p = panel.value
                        val stepped = when {
                            p.term == null && delta > 0 -> 1
                            p.term == null -> null
                            else -> ((p.term ?: 1) + delta).coerceIn(1, 11)
                        }
                        panel.value = p.copy(term = stepped)
                    },
                )
            }

            // Без открытого шага стрелка не шагает срок и не поглощается.
            onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            assertNull(panel.value.term)

            // С открытым шагом ↑ выбирает минимальный и шагает вверх, ↓ — вниз.
            onRoot().performKeyInput { pressKey(Key.One) }
            onRoot().performKeyInput { pressKey(Key.DirectionUp) }

            assertEquals(1, panel.value.term)
            onNodeWithTag(BANK_TERM_VALUE_TAG).assertTextEquals("1")

            onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            onRoot().performKeyInput { pressKey(Key.DirectionUp) }

            assertEquals(3, panel.value.term)

            onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            onRoot().performKeyInput { pressKey(Key.DirectionDown) }

            assertEquals(1, panel.value.term, "граница зажимается на минимуме")
        }

    @Test
    fun `deal terms card shows the world rates from the snapshot`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(),
            )
        }

        // Мировые ставки фикстуры: creditInterest = 12, debtInterest = 9.
        onNodeWithTag(BANK_CREDIT_RATE_VALUE_TAG).assertTextEquals("12 %")
        onNodeWithTag(BANK_DEBT_RATE_VALUE_TAG).assertTextEquals("9 %")
    }
}
