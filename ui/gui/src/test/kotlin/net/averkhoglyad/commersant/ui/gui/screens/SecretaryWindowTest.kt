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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.time.LocalDate
import net.averkhoglyad.commersant.ui.shared.content.SecretaryMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import net.averkhoglyad.commersant.ui.shared.party.SecretaryDeadline
import net.averkhoglyad.commersant.ui.shared.party.SecretaryPanelState
import net.averkhoglyad.commersant.ui.shared.party.SecretaryRowKind
import net.averkhoglyad.commersant.ui.shared.party.SecretaryRowState
import net.averkhoglyad.commersant.ui.shared.party.SecretarySummaryState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Окно Секретаря GUI: модальный оверлей поверх доски экрана партии
 * (`game/secretary-ui` R8–R10; `game/gui-layout` R11–R13; design `add-secretary-ui`
 * §«Компонент и GUI-хром»).
 *
 * Проверяются вход (кнопка «Секретарь», F9) и выход (Esc, «Закрыть»), занятый экран
 * (сообщение, банковская панель, панель имущества) не открывает окно, модал рисуется
 * поверх экрана, оверлей сообщения остаётся выше и перехватывает ввод, F1/F4 и
 * символы при открытом окне панели не открывают, Space транслируется в intent паузы,
 * фокус после закрытия возвращается корню. Содержимое проверяется по тегам: тексты —
 * константы контент-слоя [SecretaryMessages], значения — готовые строки состояния,
 * вёрстка ничего не вычисляет.
 */
class SecretaryWindowTest {

    private val message = PartyMessage(title = "Счет за дом", line = "Вы должны 200")

    private val summary = SecretarySummaryState(
        name = "Игрок",
        balance = "50000",
        houseValue = "8000",
        carValue = "2500",
        oil = "200",
        land = "75",
        date = LocalDate.of(2000, 1, 1),
    )

    private fun panel(rows: List<SecretaryRowState> = journalRows()): SecretaryPanelState =
        SecretaryPanelState(summary = summary, rows = rows)

    private fun journalRows(): List<SecretaryRowState> =
        listOf(
            SecretaryRowState(
                kind = SecretaryRowKind.LOAN,
                title = SecretaryMessages.KIND_LOAN,
                deadline = SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(3)),
                amount = "500",
            ),
            SecretaryRowState(
                kind = SecretaryRowKind.DEPOSIT,
                title = SecretaryMessages.KIND_DEPOSIT,
                deadline = SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(2)),
                amount = "200",
            ),
            SecretaryRowState(
                kind = SecretaryRowKind.BIRTHDAY,
                title = SecretaryMessages.KIND_BIRTHDAY,
                deadline = SecretaryDeadline.Birthday(
                    label = SecretaryMessages.DEADLINE_WITHIN_YEAR,
                    date = LocalDate.of(2000, 6, 15),
                ),
                amount = null,
            ),
            SecretaryRowState(
                kind = SecretaryRowKind.HEATING,
                title = SecretaryMessages.KIND_HEATING,
                deadline = SecretaryDeadline.Monthly,
                amount = "5",
            ),
        )

    // AC1: вход по кнопке и F9.

    @Test
    fun `secretary entry button is visible and calls the open intent`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                onOpenSecretaryPanel = { opens.value += 1 },
            )
        }

        onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertExists()
        onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertIsEnabled()
        onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).performClick()

        assertEquals(1, opens.value)
        onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `f9 calls the open intent`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                onOpenSecretaryPanel = { opens.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.F9) }

        assertEquals(1, opens.value)
    }

    // AC1: занятый экран не открывает окно, открытая поверхность сохраняется.

    @Test
    fun `f9 is a no-op while a message is open`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = message,
                onOpenSecretaryPanel = { opens.value += 1 },
            )
        }

        onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertIsNotEnabled()
        onRoot().performKeyInput { pressKey(Key.F9) }

        assertEquals(0, opens.value)
        onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
        onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `f9 is a no-op while the bank panel is open`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                bankPanel = BankPanelState(),
                onOpenSecretaryPanel = { opens.value += 1 },
            )
        }

        onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertIsNotEnabled()
        onRoot().performKeyInput { pressKey(Key.F9) }

        assertEquals(0, opens.value)
        onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
        onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `f9 is a no-op while the estate panel is open`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(),
                onOpenSecretaryPanel = { opens.value += 1 },
            )
        }

        onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertIsNotEnabled()
        onRoot().performKeyInput { pressKey(Key.F9) }

        assertEquals(0, opens.value)
        onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
        onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
    }

    // R12: модал поверх экрана; содержимое — контент-слой и готовые значения состояния.

    @Test
    fun `window renders over the board with the summary the journal and the close button`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    secretaryPanel = panel(),
                )
            }

            onNodeWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithText(StatusPanel.LAND_PRICE).assertExists()

            onNodeWithTag(SECRETARY_TITLE_TAG).assertTextEquals(SecretaryMessages.TITLE)
            onNodeWithTag(SECRETARY_SUBTITLE_TAG).assertTextEquals(SecretaryMessages.SUBTITLE)
            onNodeWithTag(SECRETARY_SUMMARY_NAME_TAG).assertTextEquals("Игрок")
            onNodeWithTag(SECRETARY_SUMMARY_BALANCE_TAG).assertTextEquals("50000")
            onNodeWithTag(SECRETARY_SUMMARY_HOUSE_TAG).assertTextEquals("8000")
            onNodeWithTag(SECRETARY_SUMMARY_CAR_TAG).assertTextEquals("2500")
            onNodeWithTag(SECRETARY_SUMMARY_OIL_TAG).assertTextEquals("200")
            onNodeWithTag(SECRETARY_SUMMARY_LAND_TAG).assertTextEquals("75")
            onNodeWithTag(SECRETARY_SUMMARY_DATE_TAG).assertTextEquals("1.1.2000")

            onNodeWithTag(secretaryRowKindTag(0)).assertTextEquals(SecretaryMessages.KIND_LOAN)
            onNodeWithTag(secretaryRowDeadlineTag(0))
                .assertTextEquals(SecretaryMessages.deadlineInMonths(3))
            onNodeWithTag(secretaryRowAmountTag(0)).assertTextEquals("500")
            onNodeWithTag(secretaryRowKindTag(1)).assertTextEquals(SecretaryMessages.KIND_DEPOSIT)
            onNodeWithTag(secretaryRowDeadlineTag(1))
                .assertTextEquals(SecretaryMessages.deadlineInMonths(2))
            onNodeWithTag(secretaryRowAmountTag(1)).assertTextEquals("200")
            onNodeWithTag(secretaryRowKindTag(2)).assertTextEquals(SecretaryMessages.KIND_BIRTHDAY)
            onNodeWithTag(secretaryRowDeadlineTag(2))
                .assertTextEquals("${SecretaryMessages.DEADLINE_WITHIN_YEAR}, 15.6.2000")
            onNodeWithTag(secretaryRowKindTag(3)).assertTextEquals(SecretaryMessages.KIND_HEATING)
            onNodeWithTag(secretaryRowDeadlineTag(3)).assertTextEquals(SecretaryMessages.DEADLINE_MONTHLY)
            onNodeWithTag(secretaryRowAmountTag(3)).assertTextEquals("5")

            onNodeWithTag(SECRETARY_CLOSE_BUTTON_TAG).assertExists()
        }

    @Test
    fun `empty journal shows the explicit empty state`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                secretaryPanel = panel(rows = emptyList()),
            )
        }

        onNodeWithTag(SECRETARY_EMPTY_STATE_TAG).assertTextEquals(SecretaryMessages.EMPTY_STATE)
        onAllNodesWithTag(secretaryRowKindTag(0)).assertCountEquals(0)
        onAllNodesWithTag(secretaryRowAmountTag(0)).assertCountEquals(0)
    }

    @Test
    fun `message overlay stays above the window and intercepts input`() =
        runDesktopComposeUiTest {
            val messageConfirms = mutableStateOf(0)
            val closes = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    message = message,
                    onConfirmMessage = { messageConfirms.value += 1 },
                    secretaryPanel = panel(),
                    onOpenSecretaryPanel = { opens.value += 1 },
                    onCloseSecretaryPanel = { closes.value += 1 },
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertExists()

            onRoot().performKeyInput { pressKey(Key.Enter) }
            assertEquals(1, messageConfirms.value)
            assertEquals(0, closes.value)

            onRoot().performKeyInput { pressKey(Key.Escape) }
            assertEquals(0, closes.value, "the message intercepts Escape")

            onRoot().performKeyInput { pressKey(Key.Spacebar) }
            assertEquals(1, pauses.value, "Space keeps the pause intent")

            onRoot().performKeyInput { pressKey(Key.F9) }
            assertEquals(0, opens.value, "F9 must not touch the window while the message is open")
        }

    // AC3: выход, фокус и Space внутри окна.

    @Test
    fun `escape closes the window and returns focus to the screen root`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<SecretaryPanelState?>(panel())
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    secretaryPanel = panelState.value,
                    onCloseSecretaryPanel = {
                        closes.value += 1
                        panelState.value = null
                    },
                )
            }

            onNodeWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertExists()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
            onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            // Повторное нажатие после закрытия снова открывает окно.
            runOnIdle { panelState.value = panel() }
            onNodeWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertExists()
        }

    @Test
    fun `close button calls the close intent`() = runDesktopComposeUiTest {
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                secretaryPanel = panel(),
                onCloseSecretaryPanel = { closes.value += 1 },
            )
        }

        onNodeWithTag(SECRETARY_CLOSE_BUTTON_TAG).performClick()

        assertEquals(1, closes.value)
    }

    @Test
    fun `space inside the window calls the pause intent`() = runDesktopComposeUiTest {
        val pauses = mutableStateOf(0)
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
                secretaryPanel = panel(),
                onCloseSecretaryPanel = { closes.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, pauses.value)
        assertEquals(0, closes.value)
    }

    @Test
    fun `f1 f4 and symbols do not open panels or act while the window is open`() =
        runDesktopComposeUiTest {
            val bankOpens = mutableStateOf(0)
            val estateOpens = mutableStateOf(0)
            val estateSelections = mutableStateOf(0)
            val closes = mutableStateOf(0)
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = null,
                    onOpenBankPanel = { bankOpens.value += 1 },
                    estatePanel = null,
                    onOpenEstatePanel = { estateOpens.value += 1 },
                    onSelectEstateAsset = { estateSelections.value += 1 },
                    secretaryPanel = panel(),
                    onOpenSecretaryPanel = { opens.value += 1 },
                    onCloseSecretaryPanel = { closes.value += 1 },
                )
            }

            // Кнопки входа под модалом недоступны.
            onNodeWithTag(BANK_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertIsNotEnabled()

            onRoot().performKeyInput { pressKey(Key.F1) }
            onRoot().performKeyInput { pressKey(Key.F4) }
            onRoot().performKeyInput { pressKey(Key.A) }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(0, bankOpens.value)
            assertEquals(0, estateOpens.value)
            assertEquals(0, estateSelections.value)
            assertEquals(0, opens.value)
            assertEquals(0, closes.value)
            onNodeWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertExists()
        }
}
