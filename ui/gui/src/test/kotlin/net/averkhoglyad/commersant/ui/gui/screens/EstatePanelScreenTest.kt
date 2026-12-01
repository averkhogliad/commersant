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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.content.EstateMessages
import net.averkhoglyad.commersant.core.domain.content.StatusPanel
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.ui.shared.startup.BankPanelState
import net.averkhoglyad.commersant.ui.shared.startup.EstateAsset
import net.averkhoglyad.commersant.ui.shared.startup.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.startup.EstateTradeDirection
import net.averkhoglyad.commersant.ui.shared.startup.PartyMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Панель имущества GUI: модальный оверлей поверх доски экрана партии.
 *
 * Проверяются вход (кнопка «Имущество», F4) и выход (Esc, «Закрыть»), канонические
 * тексты контента ядра ([EstateMessages]) и хром адаптера, значения снапшота целыми
 * числами (баланс `50000`, авто `2 / 2500`, дом `3 / 8000`, нефть `200`, земля `75`,
 * цены `250`/`30` — фикстура [TestSessions.startOfDay]), выбор актива и направления,
 * вопрос количества только для запасных активов, активность подтверждения и отсутствие
 * интента при неактивном подтверждении, клавиатурная карта F1/F4/Esc/Enter с приоритетом
 * сообщения и взаимными запретами панелей, Space-пауза вне панели, а также неизменность
 * подписей панели показателей при закрытой панели. Проверки содержимого — по тегам:
 * те же значения есть на доске (design `add-estate-trade-ui` §5, §6, §8). Локаль
 * фиксирована, как в остальных compose-тестах панели.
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
            onAllNodesWithText("1.1.1999, Пятница").assertCountEquals(1)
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
        onAllNodesWithText("1.1.1999, Пятница").assertCountEquals(1)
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
            onNodeWithTag(ESTATE_CAR_VALUE_TAG).assertTextEquals("2 / 2500")
            onNodeWithTag(ESTATE_HOUSE_VALUE_TAG).assertTextEquals("3 / 8000")
            onNodeWithTag(ESTATE_OIL_VALUE_TAG).assertTextEquals("200")
            onNodeWithTag(ESTATE_LAND_VALUE_TAG).assertTextEquals("75")
            onNodeWithTag(ESTATE_LAND_PRICE_VALUE_TAG).assertTextEquals("250")
            onNodeWithTag(ESTATE_OIL_PRICE_VALUE_TAG).assertTextEquals("30")
        }

    // AC4: выбор актива и направления, вопросы количества.

    @Test
    fun `asset selection calls the selection intent`() = runDesktopComposeUiTest {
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

        onNodeWithTag(ESTATE_CAR_OPTION_TAG).performClick()
        onNodeWithTag(ESTATE_HOUSE_OPTION_TAG).performClick()
        onNodeWithTag(ESTATE_OIL_OPTION_TAG).performClick()
        onNodeWithTag(ESTATE_LAND_OPTION_TAG).performClick()

        assertEquals(
            listOf(EstateAsset.CAR, EstateAsset.HOUSE, EstateAsset.OIL, EstateAsset.LAND),
            selections.value,
        )
    }

    @Test
    fun `direction selection calls the direction intent`() = runDesktopComposeUiTest {
        val selections = mutableStateOf(emptyList<EstateTradeDirection>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(),
                onSelectEstateDirection = { selections.value = selections.value + it },
            )
        }

        onNodeWithTag(ESTATE_SELL_OPTION_TAG).performClick()
        onNodeWithTag(ESTATE_BUY_OPTION_TAG).performClick()

        assertEquals(
            listOf(EstateTradeDirection.SELL, EstateTradeDirection.BUY),
            selections.value,
        )
    }

    @Test
    fun `stock assets ask the canonical quantity question and show the field`() =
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

            onNodeWithTag(ESTATE_OIL_OPTION_TAG).performClick()
            onNodeWithTag(ESTATE_QUESTION_TAG).assertTextEquals(EstateMessages.ASK_BARRELS)
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertExists()

            onNodeWithTag(ESTATE_LAND_OPTION_TAG).performClick()
            onNodeWithTag(ESTATE_QUESTION_TAG).assertTextEquals(EstateMessages.ASK_ACRES)
            onNodeWithTag(ESTATE_AMOUNT_FIELD_TAG).assertExists()
        }

    @Test
    fun `level assets have no quantity question and no quantity field`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(EstatePanelState(asset = EstateAsset.CAR))
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = panel.value,
                )
            }

            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()

            runOnIdle { panel.value = EstatePanelState(asset = EstateAsset.HOUSE) }

            onAllNodesWithTag(ESTATE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
        }

    // AC5: пустое и неразобранное количество, неактивное подтверждение.

    @Test
    fun `missing asset disables confirmation and never calls the operation intent`() =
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

            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).performTouchInput { click() }
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(0, confirms.value)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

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
    fun `quantity boundary keeps confirmation enabled exactly for a positive integer`() =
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

            // 100 больше стартового запаса земли (75): UI не проверяет запас, движок — да
            runOnIdle { panel.value = panel.value.copy(amount = "100") }
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(ESTATE_CONFIRM_BUTTON_TAG).performClick()

            assertEquals(1, confirms.value)
        }

    @Test
    fun `zero money values render as whole zeros`() = runDesktopComposeUiTest {
        val start = TestSessions.startOfDay
        val zeroSession = start.copy(
            player = start.player.copy(balance = BigDecimal("0.00")),
            estate = start.estate.copy(
                carValue = BigDecimal("0.00"),
                houseValue = BigDecimal("0.00"),
            ),
            world = start.world.copy(
                landPrice = BigDecimal("0.00"),
                globalOilPrice = BigDecimal("0.00"),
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
        onNodeWithTag(ESTATE_CAR_VALUE_TAG).assertTextEquals("2 / 0")
        onNodeWithTag(ESTATE_HOUSE_VALUE_TAG).assertTextEquals("3 / 0")
        onNodeWithTag(ESTATE_LAND_PRICE_VALUE_TAG).assertTextEquals("0")
        onNodeWithTag(ESTATE_OIL_PRICE_VALUE_TAG).assertTextEquals("0")
        onAllNodesWithText("0.00").assertCountEquals(0)
    }

    @Test
    fun `prices and level values keep a whole-number view`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                estatePanel = EstatePanelState(),
            )
        }

        listOf("50000.00", "2 / 2500.00", "3 / 8000.00", "250.00", "30.00")
            .forEach { onAllNodesWithText(it).assertCountEquals(0) }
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
                    onSelectEstateDirection = { intents.value += 1 },
                    onUpdateEstateAmount = { intents.value += 1 },
                    onConfirmEstateOperation = { intents.value += 1 },
                )
            }

            onNodeWithTag(ESTATE_BALANCE_VALUE_TAG).assertTextEquals("50000")
            onNodeWithTag(ESTATE_CAR_VALUE_TAG).assertTextEquals("2 / 2500")

            val updated = start.copy(
                player = start.player.copy(balance = BigDecimal("77777.00")),
                estate = Estate(
                    carLevel = 4,
                    carValue = BigDecimal("6543.00"),
                    houseLevel = 5,
                    houseValue = BigDecimal("7654.00"),
                    oil = 321.0,
                    land = 42.0,
                ),
                world = start.world.copy(
                    landPrice = BigDecimal("399.00"),
                    globalOilPrice = BigDecimal("39.00"),
                ),
            )
            runOnIdle { session.value = updated }

            onNodeWithTag(ESTATE_BALANCE_VALUE_TAG).assertTextEquals("77777")
            onNodeWithTag(ESTATE_CAR_VALUE_TAG).assertTextEquals("4 / 6543")
            onNodeWithTag(ESTATE_HOUSE_VALUE_TAG).assertTextEquals("5 / 7654")
            onNodeWithTag(ESTATE_OIL_VALUE_TAG).assertTextEquals("321")
            onNodeWithTag(ESTATE_LAND_VALUE_TAG).assertTextEquals("42")
            onNodeWithTag(ESTATE_LAND_PRICE_VALUE_TAG).assertTextEquals("399")
            onNodeWithTag(ESTATE_OIL_PRICE_VALUE_TAG).assertTextEquals("39")
            assertEquals(0, intents.value)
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
