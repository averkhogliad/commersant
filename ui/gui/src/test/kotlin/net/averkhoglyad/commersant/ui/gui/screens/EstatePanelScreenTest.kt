@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.EstateAsset
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Панель имущества GUI: модальный оверлей поверх доски экрана партии.
 *
 * Проверяются вход (кнопка «Имущество», F4) и выход (Esc, «Закрыть»), канонические
 * тексты контент-слоя общего UI-модуля ([EstateMessages]) и хром адаптера, значения снапшота целыми
 * числами (баланс `50000`, авто `Москвич-412 / 2500`, дом `3-комнатный / 8000`,
 * нефть `200`, земля `75`, цены `250`/`30` — фикстура [TestSessions.startOfDay]),
 * отсутствие актива без имени со стоимостью `0`, список имущества с действием
 * «Продать» в каждой строке, область шага продажи: подтверждение авто и дома без поля,
 * канонический вопрос и поле только для нефти и земли, «Подтвердить»/«Отмена» только
 * внутри шага, «Закрыть» всегда; отсутствие покупки, отмена шага, неразобранное
 * количество, границы, клавиатурная карта F1/F4/Esc/Enter с приоритетом сообщения и
 * взаимными запретами панелей, Space-пауза вне панели, а также неизменность подписей
 * панели показателей при закрытой панели. Проверки содержимого — по тегам: те же
 * значения есть на доске (design `add-estate-trade-ui` §5, §6, §8; design
 * `polish-estate-bank-panels` §4, §7). Локаль фиксирована, как в остальных
 * compose-тестах панели.
 */
class EstatePanelScreenTest {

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

    private fun assetText(key: String, value: String): String =
        AssetNames.displayName(key) + " / " + value

    // AC1: вход по кнопке и F4.

    @Test
    fun `estate button calls the open intent`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                onOpenEstatePanel = { opens.value += 1 },
            )
        }

        onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).performClick()

        assertEquals(1, opens.value)
        onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `f4 calls the open intent`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                onOpenEstatePanel = { opens.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.F4) }

        assertEquals(1, opens.value)
    }

    @Test
    fun `entry is disabled and f4 is a no-op while a message is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message,
                    onOpenEstatePanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F4) }

            assertEquals(0, opens.value)
            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `entry is disabled and f4 is a no-op while the bank panel is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(),
                    onOpenEstatePanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F4) }

            assertEquals(0, opens.value)
            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `bank entry is disabled and f1 is a no-op while the estate panel is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                    onOpenBankPanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(BANK_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F1) }

            assertEquals(0, opens.value)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
        }

    // AC2: слой поверх доски.

    @Test
    fun `closed panel and no message leave the board without overlays`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {})
            }

            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)
        }

    @Test
    fun `open panel is a layer above the unchanged board`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(),
            )
        }

        onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(1)
        // Доска остаётся под панелью — панель не заменяет экран
        onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)
    }

    // AC3: содержимое из снапшота, проверки по тегам.

    @Test
    fun `panel shows the canonical title and snapshot values as whole numbers`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                )
            }

            onNodeWithTag(ESTATE_TITLE_TAG).assertTextEquals(EstateMessages.PROPERTY_TITLE)
            onNodeWithTag(ESTATE_BALANCE_VALUE_TAG).assertTextEquals("50000")
            onNodeWithTag(ESTATE_CAR_VALUE_TAG)
                .assertTextEquals(assetText("car.moskvich-412", "2500"))
            onNodeWithTag(ESTATE_HOUSE_VALUE_TAG)
                .assertTextEquals(assetText("property.03", "8000"))
            onNodeWithTag(ESTATE_OIL_VALUE_TAG).assertTextEquals("200 баррелей")
            onNodeWithTag(ESTATE_LAND_VALUE_TAG).assertTextEquals("75 акров")
            onNodeWithTag(ESTATE_LAND_PRICE_VALUE_TAG).assertTextEquals("250")
            onNodeWithTag(ESTATE_OIL_PRICE_VALUE_TAG).assertTextEquals("30")
        }

    // AC1: начальное состояние — список с действиями продажи и без шага.

    @Test
    fun `initial panel shows a sell action in every asset row and no purchase action`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                )
            }

            val sellTags = listOf(
                ESTATE_CAR_SELL_TAG,
                ESTATE_HOUSE_SELL_TAG,
                ESTATE_OIL_SELL_TAG,
                ESTATE_LAND_SELL_TAG,
            )
            sellTags.forEach { tag ->
                onNodeWithTag(tag).assertExists()
                onNodeWithTag(tag).assertTextEquals(ESTATE_SELL_LABEL)
            }
            onAllNodesWithText(ESTATE_SELL_LABEL).assertCountEquals(4)
            onAllNodesWithText("Купить").assertCountEquals(0)

            // Шаг закрыт: области шага, вопроса, поля, подтверждения и отмены нет
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_HINT_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CANCEL_BUTTON_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_CLOSE_BUTTON_TAG).assertExists()
        }

    // AC2: каждая строка вызывает выбор своего актива ровно один раз.

    @Test
    fun `each asset row opens its own sale step exactly once`() = runDesktopComposeUiTest {
        val selections = mutableStateOf(emptyList<EstateAsset>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(),
                onSelectEstateAsset = { selections.value = selections.value + it },
            )
        }

        onNodeWithTag(ESTATE_CAR_SELL_TAG).performClick()
        onNodeWithTag(ESTATE_HOUSE_SELL_TAG).performClick()
        onNodeWithTag(ESTATE_OIL_SELL_TAG).performClick()
        onNodeWithTag(ESTATE_LAND_SELL_TAG).performClick()

        assertEquals(
            listOf(EstateAsset.CAR, EstateAsset.HOUSE, EstateAsset.OIL, EstateAsset.LAND),
            selections.value,
        )
    }

    @Test
    fun `initial panel has no step controls and enter does not trade`() =
        runDesktopComposeUiTest {
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                    onConfirmEstateOperation = { confirms.value += 1 },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(0, confirms.value)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CANCEL_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(1)
        }

    // AC3: уровневый шаг — подтверждение без количества.

    @Test
    fun `selling a level asset opens a confirmation without quantity`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onSelectEstateAsset = { panel.value = panel.value.copy(asset = it) },
                )
            }

            onNodeWithTag(ESTATE_CAR_SELL_TAG).performClick()

            onNodeWithTag(ESTATE_STEP_TAG).assertExists()
            onNodeWithTag(ESTATE_CONFIRM_PROMPT_TAG).assertTextEquals(
                "$ESTATE_SELL_LABEL: ${StatusPanel.CAR}?",
            )
            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(ESTATE_CANCEL_BUTTON_TAG).assertExists()

            runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.HOUSE) }

            onNodeWithTag(ESTATE_CONFIRM_PROMPT_TAG).assertTextEquals(
                "$ESTATE_SELL_LABEL: ${StatusPanel.HOUSE}?",
            )
            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
        }

    @Test
    fun `cancel of a level step hides the step and keeps the panel open`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.CAR))
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onCancelEstateStep = {
                        cancels.value += 1
                        panel.value = EstatePanelState()
                    },
                    onCloseEstatePanel = { closes.value += 1 },
                )
            }

            onNodeWithTag(ESTATE_CONFIRM_PROMPT_TAG).assertExists()
            onNodeWithTag(ESTATE_CANCEL_BUTTON_TAG).performClick()

            assertEquals(1, cancels.value)
            assertEquals(0, closes.value)
            assertEquals(EstatePanelState(), panel.value)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CONFIRM_PROMPT_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()

            // «Закрыть» доступна в любом состоянии и закрывает панель
            onNodeWithTag(ESTATE_CLOSE_BUTTON_TAG).performClick()

            assertEquals(1, closes.value)
            assertEquals(1, cancels.value)
        }

    // AC4: запасной шаг — канонический вопрос и поле после «Продать».

    @Test
    fun `selling oil and land asks the canonical quantity questions`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onSelectEstateAsset = { panel.value = panel.value.copy(asset = it) },
                )
            }

            // До нажатия «Продать» вопроса и поля нет
            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)

            onNodeWithTag(ESTATE_OIL_SELL_TAG).performClick()

            onNodeWithTag(ESTATE_STEP_TAG).assertExists()
            onNodeWithTag(ESTATE_QUESTION_TAG).assertTextEquals(EstateMessages.ASK_BARRELS)
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertExists()
            onNodeWithTag(ESTATE_AMOUNT_HINT_TAG).assertExists()
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(ESTATE_CANCEL_BUTTON_TAG).assertExists()

            runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.LAND) }

            onNodeWithTag(ESTATE_QUESTION_TAG).assertTextEquals(EstateMessages.ASK_ACRES)
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertExists()
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        }

    // AC5: отмена и подтверждение через состояние, переданное в панель.

    @Test
    fun `cancel of a stock step clears the amount and hides the field`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.OIL, amount = "100"))
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onCancelEstateStep = {
                        cancels.value += 1
                        panel.value = EstatePanelState()
                    },
                    onCloseEstatePanel = { closes.value += 1 },
                )
            }

            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertTextEquals("100")
            onNodeWithTag(ESTATE_CANCEL_BUTTON_TAG).performClick()

            assertEquals(1, cancels.value)
            assertEquals(0, closes.value)
            assertEquals(EstatePanelState(), panel.value)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
        }

    @Test
    fun `confirm closes the step, calls the operation once and leaves the panel open`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.OIL, amount = "100"))
            val confirms = mutableStateOf(0)
            val cancels = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onConfirmEstateOperation = {
                        confirms.value += 1
                        panel.value = EstatePanelState()
                    },
                    onCancelEstateStep = { cancels.value += 1 },
                )
            }

            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).performClick()

            assertEquals(1, confirms.value)
            assertEquals(0, cancels.value)
            assertEquals(EstatePanelState(), panel.value)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
            // Панель не открывает сообщение сама: результат идёт через компонент
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    // AC5: пустое и неразобранное количество, неактивное подтверждение.

    @Test
    fun `unparsed quantities disable confirmation and keep the hint`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.OIL))
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onConfirmEstateOperation = { confirms.value += 1 },
                )
            }

            listOf("", "abc", "0", "-5", "1.5").forEach { amount ->
                runOnIdle { panel.value = panel.value.copy(amount = amount) }

                onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
                onNodeWithTag(ESTATE_AMOUNT_HINT_TAG).assertTextEquals("Введите количество")
                onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).performTouchInput { click() }
                onRoot().performKeyInput { pressKey(Key.Enter) }

                assertEquals(0, confirms.value, "количество «$amount» не подтверждается")
            }

            // Отдельного error-экрана нет: панель остаётся единственным модальным слоем
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(1)
        }

    // AC6: ввод и подтверждение.

    @Test
    fun `quantity input calls the update intent`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.OIL))
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = panel.value,
                onUpdateEstateAmount = { panel.value = panel.value.copy(amount = it) },
            )
        }

        onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).performTextInput("100")

        assertEquals("100", panel.value.amount)
        onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
    }

    @Test
    fun `confirm click calls the operation intent exactly once`() = runDesktopComposeUiTest {
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(asset = EstateAsset.OIL, amount = "100"),
                onConfirmEstateOperation = { confirms.value += 1 },
            )
        }

        onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
        onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).performClick()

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
                estatePanel = EstatePanelState(asset = EstateAsset.OIL, amount = "100"),
                onConfirmEstateOperation = { confirms.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, confirms.value)
    }

    // AC7: выход и взаимные запреты.

    @Test
    fun `esc calls the close intent`() = runDesktopComposeUiTest {
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(),
                onCloseEstatePanel = { closes.value += 1 },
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
                estatePanel = EstatePanelState(),
                onCloseEstatePanel = { closes.value += 1 },
            )
        }

        onNodeWithTag(ESTATE_CLOSE_BUTTON_TAG).performClick()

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
                estatePanel = EstatePanelState(),
                onCloseEstatePanel = { closes.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Escape) }

        assertEquals(0, closes.value)
        onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
    }

    @Test
    fun `f4 is a no-op with an open message`() = runDesktopComposeUiTest {
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = message,
                onOpenEstatePanel = { opens.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.F4) }

        assertEquals(0, opens.value)
    }

    // AC8: приоритет сообщения и Space.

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
                    estatePanel = EstatePanelState(asset = EstateAsset.OIL, amount = "100"),
                    onConfirmEstateOperation = { operationConfirmations.value += 1 },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, messageConfirmations.value)
            assertEquals(0, operationConfirmations.value)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
        }

    @Test
    fun `space inside the estate panel does not pause`() = runDesktopComposeUiTest {
        val pauses = mutableStateOf(0)
        val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.OIL))
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
                estatePanel = panel.value,
            )
        }

        // Запасной актив: Space принадлежит полю количества
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        assertEquals(0, pauses.value)

        // Уровневый актив: поля нет, Space поглощается панелью
        runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.CAR) }
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        assertEquals(0, pauses.value)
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
    fun `panel and message render together with the message on top`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message,
                    estatePanel = EstatePanelState(),
                )
            }

            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onAllNodesWithText("Счет за дом").assertCountEquals(1)
            onAllNodesWithText("Вы должны 200").assertCountEquals(1)
            // Панель остаётся отрисованной под сообщением
            onNodeWithTag(ESTATE_TITLE_TAG).assertTextEquals(EstateMessages.PROPERTY_TITLE)
        }

    // AC9: границы количества и целый вид значений.

    @Test
    fun `quantity one enables confirmation while zero negative and fractional do not`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.LAND))
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onConfirmEstateOperation = { confirms.value += 1 },
                )
            }

            listOf("0", "-5", "1.5").forEach { amount ->
                runOnIdle { panel.value = panel.value.copy(amount = amount) }
                onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            }

            runOnIdle { panel.value = panel.value.copy(amount = "1") }
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()

            // 100 больше стартового запаса земли (75): UI не проверяет запас, движок — да
            runOnIdle { panel.value = panel.value.copy(amount = "100") }
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).performClick()

            assertEquals(1, confirms.value)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `absent asset is rendered by the existing row without name and with zero value and keeps the sell action`() =
        runDesktopComposeUiTest {
            val start = TestSessions.startOfDay
            val absent = start.copy(
                estate = start.estate.copy(
                    car = start.estate.car.copy(key = null, value = BigDecimal("0.00")),
                    house = start.estate.house.copy(key = null, value = BigDecimal("0.00")),
                ),
            )
            setContent {
                PartyScreen(
                    session = absent,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                )
            }

            // Актива нет: существующая строка показывает стоимость «0» без наименования
            onNodeWithTag(ESTATE_CAR_VALUE_TAG).assertTextEquals("0")
            onNodeWithTag(ESTATE_HOUSE_VALUE_TAG).assertTextEquals("0")
            onAllNodesWithText(AssetNames.displayName("car.moskvich-412")).assertCountEquals(0)
            onAllNodesWithText(AssetNames.displayName("property.03")).assertCountEquals(0)

            // Действие «Продать» остаётся в каждой строке, покупки нет
            val sellTags = listOf(
                ESTATE_CAR_SELL_TAG,
                ESTATE_HOUSE_SELL_TAG,
                ESTATE_OIL_SELL_TAG,
                ESTATE_LAND_SELL_TAG,
            )
            sellTags.forEach { tag ->
                onNodeWithTag(tag).assertExists()
                onNodeWithTag(tag).assertTextEquals(ESTATE_SELL_LABEL)
            }
            onAllNodesWithText(ESTATE_SELL_LABEL).assertCountEquals(4)
            onAllNodesWithText("Купить").assertCountEquals(0)

            // Новых элементов и шага продажи нет
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CONFIRM_PROMPT_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_HINT_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_CANCEL_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `zero money and stocks render zeros and keep rows and actions`() =
        runDesktopComposeUiTest {
            val start = TestSessions.startOfDay
            val zeroSession = start.copy(
                player = start.player.copy(balance = BigDecimal("0.00")),
                estate = start.estate.copy(
                    car = start.estate.car.copy(key = null, value = BigDecimal("0.00")),
                    house = start.estate.house.copy(key = null, value = BigDecimal("0.00")),
                    oil = 0.0,
                    land = 0.0,
                ),
                world = start.world.withPriceRevision(
                    landPrice = BigDecimal("0.00"),
                    oilPrice = BigDecimal("0.00"),
                ),
            )
            setContent {
                PartyScreen(
                    session = zeroSession,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                )
            }

            onNodeWithTag(ESTATE_BALANCE_VALUE_TAG).assertTextEquals("0")
            onNodeWithTag(ESTATE_CAR_VALUE_TAG).assertTextEquals("0")
            onNodeWithTag(ESTATE_HOUSE_VALUE_TAG).assertTextEquals("0")
            onNodeWithTag(ESTATE_OIL_VALUE_TAG).assertTextEquals("0 баррелей")
            onNodeWithTag(ESTATE_LAND_VALUE_TAG).assertTextEquals("0 акров")
            onNodeWithTag(ESTATE_LAND_PRICE_VALUE_TAG).assertTextEquals("0")
            onNodeWithTag(ESTATE_OIL_PRICE_VALUE_TAG).assertTextEquals("0")
            onAllNodesWithText("0.00").assertCountEquals(0)

            // Строки и действия не исчезают при нулевых запасах и деньгах
            onAllNodesWithText(ESTATE_SELL_LABEL).assertCountEquals(4)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `prices and asset values keep a whole-number view`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(),
            )
        }

        listOf(
            "50000.00",
            assetText("car.moskvich-412", "2500.00"),
            assetText("property.03", "8000.00"),
            "250.00",
            "30.00",
        ).forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `the quantity field shows the entered text verbatim`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(asset = EstateAsset.OIL, amount = "1.5"),
            )
        }

        onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertTextEquals("1.5")
        onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
    }

    // AC10: обновление снапшота без intents.

    @Test
    fun `snapshot update refreshes the panel values without extra intents`() =
        runDesktopComposeUiTest {
            val start = TestSessions.startOfDay
            val session = mutableStateOf(start)
            val intents = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = session.value,
                    paused = false,
                    onTogglePause = { intents.value += 1 },
                    estatePanel = EstatePanelState(),
                    onOpenEstatePanel = { intents.value += 1 },
                    onCloseEstatePanel = { intents.value += 1 },
                    onSelectEstateAsset = { intents.value += 1 },
                    onUpdateEstateAmount = { intents.value += 1 },
                    onConfirmEstateOperation = { intents.value += 1 },
                    onCancelEstateStep = { intents.value += 1 },
                )
            }

            onNodeWithTag(ESTATE_BALANCE_VALUE_TAG).assertTextEquals("50000")
            onNodeWithTag(ESTATE_CAR_VALUE_TAG)
                .assertTextEquals(assetText("car.moskvich-412", "2500"))

            val updated = start.copy(
                player = start.player.copy(balance = BigDecimal("77777.00")),
                estate = start.estate.copy(
                    car = start.estate.car.copy(key = "car.vaz-2106", value = BigDecimal("6543.00")),
                    house = start.estate.house.copy(key = "property.05", value = BigDecimal("7654.00")),
                    oil = 321.0,
                    land = 42.0,
                ),
                world = start.world.withPriceRevision(
                    landPrice = BigDecimal("399.00"),
                    oilPrice = BigDecimal("39.00"),
                ),
            )
            runOnIdle { session.value = updated }

            onNodeWithTag(ESTATE_BALANCE_VALUE_TAG).assertTextEquals("77777")
            onNodeWithTag(ESTATE_CAR_VALUE_TAG)
                .assertTextEquals(assetText("car.vaz-2106", "6543"))
            onNodeWithTag(ESTATE_HOUSE_VALUE_TAG)
                .assertTextEquals(assetText("property.05", "7654"))
            onNodeWithTag(ESTATE_OIL_VALUE_TAG).assertTextEquals("321 баррелей")
            onNodeWithTag(ESTATE_LAND_VALUE_TAG).assertTextEquals("42 акров")
            onNodeWithTag(ESTATE_LAND_PRICE_VALUE_TAG).assertTextEquals("399")
            onNodeWithTag(ESTATE_OIL_PRICE_VALUE_TAG).assertTextEquals("39")
            assertEquals(0, intents.value)
        }

    // Клавиатура и фокус панели: выбор актива буквами, шаг, Space и возврат фокуса.

    @Test
    fun `asset letters open the matching step while enter and space do nothing without a step`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState())
            val selections = mutableStateOf(emptyList<EstateAsset>())
            val confirms = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    estatePanel = panel.value,
                    onSelectEstateAsset = {
                        selections.value = selections.value + it
                        panel.value = panel.value.copy(asset = it, amount = "")
                    },
                    onConfirmEstateOperation = { confirms.value += 1 },
                    onCloseEstatePanel = { closes.value += 1 },
                )
            }

            listOf(
                Key.A to EstateAsset.CAR,
                Key.D to EstateAsset.HOUSE,
                Key.Z to EstateAsset.LAND,
                Key.N to EstateAsset.OIL,
            ).forEach { (key, asset) ->
                runOnIdle { panel.value = EstatePanelState() }
                onRoot().performKeyInput { pressKey(key) }
                assertEquals(asset, panel.value.asset, "клавиша $key открывает шаг $asset")
                onNodeWithTag(ESTATE_STEP_TAG).assertExists()
                onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
            }
            assertEquals(
                listOf(EstateAsset.CAR, EstateAsset.HOUSE, EstateAsset.LAND, EstateAsset.OIL),
                selections.value,
            )

            runOnIdle { panel.value = EstatePanelState() }
            onRoot().performKeyInput { pressKey(Key.Enter) }
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(0, confirms.value)
            assertEquals(0, pauses.value)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
        }

    @Test
    fun `enter confirms an open step only when confirmation is available`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.CAR))
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onConfirmEstateOperation = {
                        confirms.value += 1
                        panel.value = panel.value.copy(asset = null, amount = "")
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, confirms.value)
            assertEquals(null, panel.value.asset)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()

            // Запасной актив без количества: подтверждение недоступно, Enter — no-op.
            runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.OIL) }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, confirms.value)

            runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.OIL, amount = "100") }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(2, confirms.value)
        }

    @Test
    fun `esc cancels the step and letters keep the open asset`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.OIL, amount = "100"))
        val selections = mutableStateOf(emptyList<EstateAsset>())
        val cancels = mutableStateOf(0)
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = panel.value,
                onSelectEstateAsset = {
                    selections.value = selections.value + it
                    panel.value = panel.value.copy(asset = it, amount = "")
                },
                onUpdateEstateAmount = { panel.value = panel.value.copy(amount = it) },
                onCancelEstateStep = {
                    cancels.value += 1
                    panel.value = EstatePanelState()
                },
                onCloseEstatePanel = { closes.value += 1 },
            )
        }

        listOf(Key.A, Key.D, Key.Z, Key.N).forEach { key ->
            onRoot().performKeyInput { pressKey(key) }
        }

        assertEquals(EstateAsset.OIL, panel.value.asset)
        assertEquals(emptyList<EstateAsset>(), selections.value)

        onRoot().performKeyInput { pressKey(Key.Escape) }

        assertEquals(1, cancels.value)
        assertEquals(0, closes.value)
        assertEquals(EstatePanelState(), panel.value)
        onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
        onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()

        // Без шага Esc закрывает панель.
        onRoot().performKeyInput { pressKey(Key.Escape) }

        assertEquals(1, closes.value)

        // Уровневый шаг: буквы тоже не переключают актив.
        runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.CAR) }
        onRoot().performKeyInput { pressKey(Key.N) }

        assertEquals(EstateAsset.CAR, panel.value.asset)
        assertEquals(emptyList<EstateAsset>(), selections.value)
    }

    @Test
    fun `space with an open stock step stays out of the pause intent`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.OIL, amount = "1"))
            val pauses = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    estatePanel = panel.value,
                )
            }

            // Запасной шаг: фокус в поле количества, Space не ставит паузу и не меняет
            // актив — клавиша адресована полю, а не корню экрана.
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertIsFocused()
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsNotFocused()
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(0, pauses.value)
            assertEquals(EstateAsset.OIL, panel.value.asset)
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertIsFocused()

            // Уровневый шаг поля не имеет: Space поглощается панелью, фокус у корня.
            runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.CAR) }
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(0, pauses.value)
            assertEquals(EstateAsset.CAR, panel.value.asset)
        }

    @Test
    fun `a stock step takes focus and closing it returns focus to the screen`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf<EstatePanelState?>(EstatePanelState())
            val confirms = mutableStateOf(0)
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                    onSelectEstateAsset = { panel.value = EstatePanelState(asset = it) },
                    onUpdateEstateAmount = { panel.value = panel.value?.copy(amount = it) },
                    onConfirmEstateOperation = {
                        confirms.value += 1
                        panel.value = panel.value?.copy(asset = null, amount = "")
                    },
                    onCancelEstateStep = {
                        cancels.value += 1
                        panel.value = panel.value?.copy(asset = null, amount = "")
                    },
                    onCloseEstatePanel = {
                        closes.value += 1
                        panel.value = null
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.N) }

            assertEquals(EstateAsset.OIL, panel.value?.asset)
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, cancels.value)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            // Повторное нажатие после отмены снова открывает шаг и забирает фокус в поле.
            onRoot().performKeyInput { pressKey(Key.N) }

            assertEquals(EstateAsset.OIL, panel.value?.asset)
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertIsFocused()

            runOnIdle { panel.value = panel.value?.copy(amount = "100") }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, confirms.value)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()
        }

    // AC13: закрытая панель не добавляет узлов подписям панели показателей.

    @Test
    fun `closed panel keeps sixteen status panel labels by a single node`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {})
            }

            val labels = listOf(
                StatusPanel.TODAY,
                StatusPanel.ON_ACCOUNT,
                StatusPanel.OWED_TO_YOU,
                StatusPanel.YOU_OWE,
                StatusPanel.HOUSE_PAYMENT,
                StatusPanel.LAND_PAYMENT,
                StatusPanel.CREDIT_INTEREST,
                StatusPanel.DEBT_INTEREST,
                StatusPanel.INCOME_TAX,
                StatusPanel.NOTABILITY,
                StatusPanel.CAR,
                StatusPanel.HOUSE,
                StatusPanel.OIL,
                StatusPanel.LAND,
                StatusPanel.LAND_PRICE,
                StatusPanel.OIL_PRICE,
            )
            assertEquals(16, labels.distinct().size)
            labels.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        }
}
