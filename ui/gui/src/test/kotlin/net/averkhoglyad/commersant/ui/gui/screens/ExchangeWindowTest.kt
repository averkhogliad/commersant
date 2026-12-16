@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.ExchangeCurrentPriceState
import net.averkhoglyad.commersant.ui.shared.party.ExchangeHistoryRecordState
import net.averkhoglyad.commersant.ui.shared.party.ExchangeHistoryRowState
import net.averkhoglyad.commersant.ui.shared.party.ExchangePanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import net.averkhoglyad.commersant.ui.shared.party.SecretaryPanelState
import net.averkhoglyad.commersant.ui.shared.party.SecretarySummaryState
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Окно биржи GUI: модальный оверлей поверх доски экрана партии
 * (`game/gui-layout`, добавленные требования «Клавиша и кнопка биржи», «Модал биржи и
 * оверлей сообщения», «Эксклюзивность окон на основном экране»; `game/exchange-ui`,
 * требования «Тексты окна биржи и хром» и «Область применения: только GUI»; design
 * `add-exchange-ui` §«GUI-адаптер»).
 *
 * Проверяются вход (кнопка «Биржа» и F3), выход (Esc, «Закрыть»), модал поверх доски,
 * канонические тексты контент-слоя ([ExchangeMessages]) и подписи рядов/вопросов из
 * состояния, записи среза и информационная строка текущих цен как готовые значения
 * состояния, действия «Купить» у нефти и земли, шаг покупки с полем количества,
 * активность подтверждения, «Отмена», приоритет сообщения (оверлей выше и перехватывает
 * ввод), эксклюзивность F1/F2/F3/F4 и кнопок входа, возврат фокуса корню. Вёрстка
 * ничего не вычисляет и игровых текстов биржи не содержит (негатив — тест
 * `ExchangeMessagesTest` общего UI-модуля). Полный 12-месячный срез (24 строки)
 * проверяется в окне по умолчанию 1280×800: хвост таблицы достигается прокруткой,
 * а элементы шага покупки и «Закрыть» видимы и имеют ненулевую высоту. Локаль
 * фиксирована, как в остальных compose-тестах экрана партии.
 */
class ExchangeWindowTest {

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

    private fun historyRow(label: String, records: List<Pair<String, String>>): ExchangeHistoryRowState =
        ExchangeHistoryRowState(
            label = label,
            records = records.map { (month, price) -> ExchangeHistoryRecordState(month, price) },
        )

    private fun panel(
        purchaseAsset: StockAsset? = null,
        amount: String = "",
    ): ExchangePanelState =
        ExchangePanelState(
            oilHistory = historyRow(
                label = ExchangeMessages.ROW_OIL,
                records = listOf("1" to "25", "2" to "30"),
            ),
            landHistory = historyRow(
                label = ExchangeMessages.ROW_LAND,
                records = listOf("1" to "240", "2" to "250"),
            ),
            currentPrices = ExchangeCurrentPriceState(oil = "30", land = "250"),
            purchaseAsset = purchaseAsset,
            amount = amount,
        )

    private fun twelveMonthRecords(basePrice: Int): List<Pair<String, String>> =
        (0 until 12).map { index -> (index + 1).toString() to (basePrice + index).toString() }

    private fun fullHistoryPanel(
        purchaseAsset: StockAsset? = null,
        amount: String = "",
    ): ExchangePanelState =
        ExchangePanelState(
            oilHistory = historyRow(
                label = ExchangeMessages.ROW_OIL,
                records = twelveMonthRecords(basePrice = 25),
            ),
            landHistory = historyRow(
                label = ExchangeMessages.ROW_LAND,
                records = twelveMonthRecords(basePrice = 240),
            ),
            currentPrices = ExchangeCurrentPriceState(oil = "36", land = "251"),
            purchaseAsset = purchaseAsset,
            amount = amount,
        )

    private fun secretaryPanel(): SecretaryPanelState =
        SecretaryPanelState(
            summary = SecretarySummaryState(
                name = "Игрок",
                balance = "50000",
                houseValue = "8000",
                carValue = "2500",
                oil = "200",
                land = "75",
                date = LocalDate.of(2000, 1, 1),
            ),
            rows = emptyList(),
        )

    // AC1: кнопка биржи и F3 открывают окно; модал поверх экрана.

    @Test
    fun `exchange button is visible and opens the modal over the screen`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<ExchangePanelState?>(null)
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onOpenExchangePanel = {
                        opens.value += 1
                        panelState.value = panel()
                    },
                )
            }

            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertExists()
            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertTextEquals(ExchangeMessages.TITLE)
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)

            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).performClick()

            assertEquals(1, opens.value)
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(EXCHANGE_TITLE_TAG).assertTextEquals(ExchangeMessages.TITLE)
            // Доска остаётся под модалом — окно не заменяет экран
            onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)
        }

    @Test
    fun `f3 opens the exchange modal over the screen`() = runDesktopComposeUiTest {
        val panelState = mutableStateOf<ExchangePanelState?>(null)
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                exchangePanel = panelState.value,
                onOpenExchangePanel = {
                    opens.value += 1
                    panelState.value = panel()
                },
            )
        }

        onRoot().performKeyInput { pressKey(Key.F3) }

        assertEquals(1, opens.value)
        onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
        onNodeWithTag(EXCHANGE_TITLE_TAG).assertTextEquals(ExchangeMessages.TITLE)
        onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)
    }

    @Test
    fun `closed window leaves the board without the exchange overlay`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = null,
                )
            }

            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertExists()
            onNodeWithText("1.1.2000, Суббота").assertExists()
        }

    // AC2a: полный 12-месячный срез в окне по умолчанию (1280×800) — таблица
    // прокручивается, хвост среза, шаг покупки и «Закрыть» имеют ненулевые размеры.

    @Test
    fun `full twelve month history scrolls in the default window and keeps the close button visible`() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val selections = mutableStateOf(emptyList<StockAsset>())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = fullHistoryPanel(),
                    onSelectExchangeAsset = { selections.value = selections.value + it },
                )
            }

            onNodeWithTag(EXCHANGE_TITLE_TAG).assertIsDisplayed()
            onNodeWithTag(EXCHANGE_HISTORY_SCROLL_TAG).assertExists()
            onNodeWithTag(EXCHANGE_CLOSE_BUTTON_TAG)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(1.dp)

            // Все 12 записей каждого ряда присутствуют в срезе с подписями месяцев 1..12
            (0 until 12).forEach { index ->
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.OIL, index))
                    .assertTextEquals((index + 1).toString())
                onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.OIL, index))
                    .assertTextEquals((25 + index).toString())
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.LAND, index))
                    .assertTextEquals((index + 1).toString())
                onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.LAND, index))
                    .assertTextEquals((240 + index).toString())
            }

            // Хвост таблицы имеет ненулевой размер и достигается прокруткой
            val lastLandMonth = onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.LAND, 11))
            lastLandMonth.assertHeightIsAtLeast(1.dp)
            lastLandMonth.performScrollTo()
            lastLandMonth.assertIsDisplayed()
            lastLandMonth.assertTextEquals("12")
            onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.LAND, 11))
                .performScrollTo()
                .assertIsDisplayed()
                .assertTextEquals("251")

            // Действие «Купить» у земли достигается прокруткой и вызывает интент
            onNodeWithTag(exchangeBuyButtonTag(StockAsset.LAND))
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            assertEquals(listOf(StockAsset.LAND), selections.value)
        }

    @Test
    fun `full twelve month history keeps purchase step controls and close reachable in the default window`() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val panelState = mutableStateOf<ExchangePanelState?>(
                fullHistoryPanel(purchaseAsset = StockAsset.OIL, amount = "250"),
            )
            val confirms = mutableStateOf(0)
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onConfirmExchangeOperation = { confirms.value += 1 },
                    onCancelExchangeStep = {
                        cancels.value += 1
                        panelState.value = panelState.value?.copy(purchaseAsset = null, amount = "")
                    },
                    onCloseExchangePanel = { closes.value += 1 },
                )
            }

            // Элементы шага и «Закрыть» видимы и имеют ненулевую высоту при 24 строках
            onNodeWithTag(EXCHANGE_QUESTION_TAG)
                .assertIsDisplayed()
                .assertTextEquals(ExchangeMessages.ASK_BARRELS)
            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(1.dp)
                .assertTextEquals("250")
            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(1.dp)
                .assertIsEnabled()
            onNodeWithTag(EXCHANGE_CANCEL_BUTTON_TAG)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(1.dp)
            onNodeWithTag(EXCHANGE_CLOSE_BUTTON_TAG)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(1.dp)

            // Хвост таблицы остаётся достижим прокруткой и при открытом шаге
            onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.LAND, 11))
                .performScrollTo()
                .assertIsDisplayed()
                .assertTextEquals("12")

            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).performClick()
            assertEquals(1, confirms.value)

            onNodeWithTag(EXCHANGE_CANCEL_BUTTON_TAG).performClick()
            assertEquals(1, cancels.value)

            onNodeWithTag(EXCHANGE_CLOSE_BUTTON_TAG).performClick()
            assertEquals(1, closes.value)
        }

    // AC2: модал рисует готовое состояние окна; игровые тексты — контент-слой и состояние.

    @Test
    fun `window renders canonical title columns history rows and records from the state`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panel(),
                )
            }

            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(EXCHANGE_TITLE_TAG).assertTextEquals(ExchangeMessages.TITLE)
            onNodeWithTag(EXCHANGE_COLUMN_MONTH_TAG)
                .assertTextEquals(ExchangeMessages.COLUMN_MONTH)
            onNodeWithTag(EXCHANGE_COLUMN_PRICE_TAG)
                .assertTextEquals(ExchangeMessages.COLUMN_PRICE)
            onNodeWithTag(exchangeRowLabelTag(StockAsset.OIL))
                .assertTextEquals(ExchangeMessages.ROW_OIL)
            onNodeWithTag(exchangeRowLabelTag(StockAsset.LAND))
                .assertTextEquals(ExchangeMessages.ROW_LAND)

            listOf(
                exchangeRowRecordMonthTag(StockAsset.OIL, 0) to "1",
                exchangeRowRecordPriceTag(StockAsset.OIL, 0) to "25",
                exchangeRowRecordMonthTag(StockAsset.OIL, 1) to "2",
                exchangeRowRecordPriceTag(StockAsset.OIL, 1) to "30",
                exchangeRowRecordMonthTag(StockAsset.LAND, 0) to "1",
                exchangeRowRecordPriceTag(StockAsset.LAND, 0) to "240",
                exchangeRowRecordMonthTag(StockAsset.LAND, 1) to "2",
                exchangeRowRecordPriceTag(StockAsset.LAND, 1) to "250",
            ).forEach { (tag, text) -> onNodeWithTag(tag).assertTextEquals(text) }

            // Заголовок окна и кнопка входа под модалом — один и тот же текст контент-слоя
            onAllNodesWithText(ExchangeMessages.TITLE).assertCountEquals(2)
        }

    @Test
    fun `current price line shows the state prices separately from the history table`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panel(),
                )
            }

            onNodeWithTag(EXCHANGE_CURRENT_PRICES_TAG).assertExists()
            onNodeWithTag(EXCHANGE_CURRENT_OIL_PRICE_TAG).assertTextEquals("30")
            onNodeWithTag(EXCHANGE_CURRENT_LAND_PRICE_TAG).assertTextEquals("250")
            // Информационная строка согласована с последними записями среза состояния
            onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.OIL, 1)).assertTextEquals("30")
            onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.LAND, 1)).assertTextEquals("250")
        }

    @Test
    fun `state update refreshes the window values without extra intents`() =
        runDesktopComposeUiTest {
            val current = mutableStateOf(panel())
            val intents = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { intents.value += 1 },
                    exchangePanel = current.value,
                    onOpenExchangePanel = { intents.value += 1 },
                    onCloseExchangePanel = { intents.value += 1 },
                    onSelectExchangeAsset = { intents.value += 1 },
                    onUpdateExchangeAmount = { intents.value += 1 },
                    onConfirmExchangeOperation = { intents.value += 1 },
                    onCancelExchangeStep = { intents.value += 1 },
                )
            }

            onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.OIL, 1)).assertTextEquals("30")
            onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.LAND, 1)).assertTextEquals("250")
            onNodeWithTag(EXCHANGE_CURRENT_OIL_PRICE_TAG).assertTextEquals("30")
            onNodeWithTag(EXCHANGE_CURRENT_LAND_PRICE_TAG).assertTextEquals("250")

            val updated = ExchangePanelState(
                oilHistory = historyRow(
                    label = ExchangeMessages.ROW_OIL,
                    records = listOf("1" to "25", "2" to "31"),
                ),
                landHistory = historyRow(
                    label = ExchangeMessages.ROW_LAND,
                    records = listOf("1" to "240", "2" to "251"),
                ),
                currentPrices = ExchangeCurrentPriceState(oil = "31", land = "251"),
            )
            runOnIdle { current.value = updated }

            onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.OIL, 1)).assertTextEquals("31")
            onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.LAND, 1)).assertTextEquals("251")
            onNodeWithTag(EXCHANGE_CURRENT_OIL_PRICE_TAG).assertTextEquals("31")
            onNodeWithTag(EXCHANGE_CURRENT_LAND_PRICE_TAG).assertTextEquals("251")
            assertEquals(0, intents.value)
        }

    // AC3: действие «Купить» у нефти и земли открывает единственный шаг покупки.

    @Test
    fun `buy actions are shown for oil and land and call the matching selection intent`() =
        runDesktopComposeUiTest {
            val selections = mutableStateOf(emptyList<StockAsset>())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panel(),
                    onSelectExchangeAsset = { selections.value = selections.value + it },
                )
            }

            onAllNodesWithText(EXCHANGE_BUY_LABEL).assertCountEquals(2)
            onNodeWithTag(exchangeBuyButtonTag(StockAsset.OIL))
                .assertTextEquals(EXCHANGE_BUY_LABEL)
            onNodeWithTag(exchangeBuyButtonTag(StockAsset.LAND))
                .assertTextEquals(EXCHANGE_BUY_LABEL)

            onNodeWithTag(exchangeBuyButtonTag(StockAsset.OIL)).performClick()
            onNodeWithTag(exchangeBuyButtonTag(StockAsset.LAND)).performClick()

            assertEquals(listOf(StockAsset.OIL, StockAsset.LAND), selections.value)
        }

    @Test
    fun `window without a purchase step has no step controls and enter and space do nothing`() =
        runDesktopComposeUiTest {
            val confirms = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    exchangePanel = panel(),
                    onConfirmExchangeOperation = { confirms.value += 1 },
                )
            }

            onAllNodesWithTag(EXCHANGE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_CANCEL_BUTTON_TAG).assertCountEquals(0)

            onRoot().performKeyInput { pressKey(Key.Enter) }
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(0, confirms.value)
            assertEquals(0, pauses.value, "Space without a step is absorbed by the window")
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
        }

    @Test
    fun `buying oil opens the step with the canonical barrel question and an empty field`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<ExchangePanelState?>(panel())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onSelectExchangeAsset = { asset ->
                        panelState.value = panelState.value?.copy(purchaseAsset = asset, amount = "")
                    },
                )
            }

            onAllNodesWithTag(EXCHANGE_STEP_TAG).assertCountEquals(0)

            onNodeWithTag(exchangeBuyButtonTag(StockAsset.OIL)).performClick()

            assertEquals(StockAsset.OIL, panelState.value?.purchaseAsset)
            onNodeWithTag(EXCHANGE_STEP_TAG).assertExists()
            onNodeWithTag(EXCHANGE_QUESTION_TAG).assertTextEquals(ExchangeMessages.ASK_BARRELS)
            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertTextEquals("")
            onNodeWithTag(EXCHANGE_AMOUNT_HINT_TAG).assertExists()
            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(EXCHANGE_CANCEL_BUTTON_TAG).assertExists()
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()

            // Замена шага на землю спрашивает канонический вопрос земли и очищает поле
            runOnIdle { panelState.value = panelState.value?.copy(amount = "25") }
            onNodeWithTag(exchangeBuyButtonTag(StockAsset.LAND)).performClick()

            assertEquals(StockAsset.LAND, panelState.value?.purchaseAsset)
            onNodeWithTag(EXCHANGE_QUESTION_TAG).assertTextEquals(ExchangeMessages.ASK_ACRES)
            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertTextEquals("")
            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        }

    @Test
    fun `amount input calls the update intent and enables confirmation for a positive whole number`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf(panel(purchaseAsset = StockAsset.OIL))
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onUpdateExchangeAmount = { text ->
                        panelState.value = panelState.value.copy(amount = text)
                    },
                    onConfirmExchangeOperation = { confirms.value += 1 },
                )
            }

            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).performTextInput("250")

            assertEquals("250", panelState.value.amount)
            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertTextEquals("250")
            onAllNodesWithTag(EXCHANGE_AMOUNT_HINT_TAG).assertCountEquals(0)
            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsEnabled()

            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).performClick()

            assertEquals(1, confirms.value)
        }

    @Test
    fun `invalid quantities disable confirmation and never call the operation intent`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf(panel(purchaseAsset = StockAsset.OIL))
            val confirms = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onConfirmExchangeOperation = { confirms.value += 1 },
                )
            }

            listOf("", "   ", "abc", "0", "-5", "+5", "1.5", "1,5").forEach { amount ->
                runOnIdle { panelState.value = panelState.value.copy(amount = amount) }

                onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
                onNodeWithTag(EXCHANGE_AMOUNT_HINT_TAG).assertExists()
                onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).performTouchInput { click() }
                onRoot().performKeyInput { pressKey(Key.Enter) }

                assertEquals(0, confirms.value, "quantity «$amount» must not confirm")
            }

            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `confirm click calls the operation intent once closes the step and keeps the window open`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<ExchangePanelState?>(
                panel(purchaseAsset = StockAsset.OIL, amount = "250"),
            )
            val confirms = mutableStateOf(0)
            val cancels = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onConfirmExchangeOperation = {
                        confirms.value += 1
                        panelState.value = panelState.value?.copy(purchaseAsset = null, amount = "")
                    },
                    onCancelExchangeStep = { cancels.value += 1 },
                )
            }

            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).performClick()

            assertEquals(1, confirms.value)
            assertEquals(0, cancels.value)
            onAllNodesWithTag(EXCHANGE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            // Окно не открывает сообщение само: результат идёт через компонент
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `confirm enter calls the operation intent exactly once`() = runDesktopComposeUiTest {
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                exchangePanel = panel(purchaseAsset = StockAsset.OIL, amount = "250"),
                onConfirmExchangeOperation = { confirms.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, confirms.value)
    }

    @Test
    fun `cancel closes the step clear the amount and keeps the window open`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<ExchangePanelState?>(
                panel(purchaseAsset = StockAsset.OIL, amount = "100"),
            )
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onCancelExchangeStep = {
                        cancels.value += 1
                        panelState.value = panelState.value?.copy(purchaseAsset = null, amount = "")
                    },
                    onCloseExchangePanel = { closes.value += 1 },
                )
            }

            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertTextEquals("100")
            onNodeWithTag(EXCHANGE_CANCEL_BUTTON_TAG).performClick()

            assertEquals(1, cancels.value)
            assertEquals(0, closes.value)
            onAllNodesWithTag(EXCHANGE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_QUESTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertCountEquals(0)
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(exchangeBuyButtonTag(StockAsset.OIL)).assertExists()
            onNodeWithTag(exchangeBuyButtonTag(StockAsset.LAND)).assertExists()
        }

    // AC4: выход, фокус и Space внутри окна.

    @Test
    fun `close button calls the close intent`() = runDesktopComposeUiTest {
        val closes = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                exchangePanel = panel(),
                onCloseExchangePanel = { closes.value += 1 },
            )
        }

        onNodeWithTag(EXCHANGE_CLOSE_BUTTON_TAG).performClick()

        assertEquals(1, closes.value)
    }

    @Test
    fun `escape cancels the purchase step first and then closes the window`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<ExchangePanelState?>(
                panel(purchaseAsset = StockAsset.OIL, amount = "100"),
            )
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onCancelExchangeStep = {
                        cancels.value += 1
                        panelState.value = panelState.value?.copy(purchaseAsset = null, amount = "")
                    },
                    onCloseExchangePanel = {
                        closes.value += 1
                        panelState.value = null
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, cancels.value)
            assertEquals(0, closes.value)
            onAllNodesWithTag(EXCHANGE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()
        }

    @Test
    fun `a purchase step takes focus and closing it or the window returns focus to the screen`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<ExchangePanelState?>(panel())
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    exchangePanel = panelState.value,
                    onOpenExchangePanel = { panelState.value = panel() },
                    onSelectExchangeAsset = { asset ->
                        panelState.value = panelState.value?.copy(purchaseAsset = asset, amount = "")
                    },
                    onCancelExchangeStep = {
                        cancels.value += 1
                        panelState.value = panelState.value?.copy(purchaseAsset = null, amount = "")
                    },
                    onCloseExchangePanel = {
                        closes.value += 1
                        panelState.value = null
                    },
                )
            }

            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            onNodeWithTag(exchangeBuyButtonTag(StockAsset.OIL)).performClick()

            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertIsFocused()
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsNotFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, cancels.value)
            onAllNodesWithTag(EXCHANGE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            // Повторное открытие после закрытия снова работает
            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).performClick()

            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
        }

    @Test
    fun `space with an open purchase step stays out of the pause intent`() =
        runDesktopComposeUiTest {
            val pauses = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    exchangePanel = panel(purchaseAsset = StockAsset.OIL, amount = "1"),
                )
            }

            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertIsFocused()
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsNotFocused()
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(0, pauses.value)
            onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertIsFocused()
        }

    // AC5: сообщение выше окна и перехватывает ввод.

    @Test
    fun `message overlay stays above the exchange window and intercepts input`() =
        runDesktopComposeUiTest {
            val messageConfirms = mutableStateOf(0)
            val exchangeConfirms = mutableStateOf(0)
            val exchangeCancels = mutableStateOf(0)
            val exchangeCloses = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            val bankOpens = mutableStateOf(0)
            val estateOpens = mutableStateOf(0)
            val secretaryOpens = mutableStateOf(0)
            val exchangeOpens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    message = message,
                    onConfirmMessage = { messageConfirms.value += 1 },
                    onOpenBankPanel = { bankOpens.value += 1 },
                    onOpenEstatePanel = { estateOpens.value += 1 },
                    onOpenSecretaryPanel = { secretaryOpens.value += 1 },
                    onOpenExchangePanel = { exchangeOpens.value += 1 },
                    exchangePanel = panel(purchaseAsset = StockAsset.OIL, amount = "250"),
                    onConfirmExchangeOperation = { exchangeConfirms.value += 1 },
                    onCancelExchangeStep = { exchangeCancels.value += 1 },
                    onCloseExchangePanel = { exchangeCloses.value += 1 },
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            // Доска остаётся под обоими слоями
            onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, messageConfirms.value)
            assertEquals(0, exchangeConfirms.value, "Enter confirms the message, not the purchase step")

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(0, exchangeCancels.value, "the message intercepts Escape")
            assertEquals(0, exchangeCloses.value)

            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(1, pauses.value, "Space keeps the pause intent")

            listOf(Key.F1, Key.F2, Key.F3, Key.F4, Key.F9).forEach { key ->
                onRoot().performKeyInput { pressKey(key) }
            }

            assertEquals(0, bankOpens.value)
            assertEquals(0, estateOpens.value)
            assertEquals(0, secretaryOpens.value)
            assertEquals(0, exchangeOpens.value)
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(EXCHANGE_TITLE_TAG).assertTextEquals(ExchangeMessages.TITLE)
        }

    // AC6: эксклюзивность окон и панелей (F1/F2/F3/F4/F9 и кнопки входа).

    @Test
    fun `exchange entry is disabled and f3 is a no-op while a message is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message,
                    onOpenExchangePanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F3) }

            assertEquals(0, opens.value)
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `exchange entry is disabled and f3 is a no-op while the bank panel is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(),
                    onOpenExchangePanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F3) }

            assertEquals(0, opens.value)
            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `exchange entry is disabled and f3 is a no-op while the estate panel is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                    onOpenExchangePanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F3) }

            assertEquals(0, opens.value)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `exchange entry is disabled and f3 is a no-op while the secretary window is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    secretaryPanel = secretaryPanel(),
                    onOpenExchangePanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F3) }

            assertEquals(0, opens.value)
            onNodeWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `open exchange window blocks other entries and f1 f2 f3 f4 f9 do not open another surface`() =
        runDesktopComposeUiTest {
            val bankOpens = mutableStateOf(0)
            val estateOpens = mutableStateOf(0)
            val secretaryOpens = mutableStateOf(0)
            val exchangeOpens = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    onOpenBankPanel = { bankOpens.value += 1 },
                    onOpenEstatePanel = { estateOpens.value += 1 },
                    onOpenSecretaryPanel = { secretaryOpens.value += 1 },
                    onOpenExchangePanel = { exchangeOpens.value += 1 },
                    exchangePanel = panel(),
                )
            }

            onNodeWithTag(BANK_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertIsNotEnabled()

            listOf(Key.F1, Key.F2, Key.F3, Key.F4, Key.F9).forEach { key ->
                onRoot().performKeyInput { pressKey(key) }
            }
            // Space без шага поглощается окном и не переключает паузу
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(0, bankOpens.value)
            assertEquals(0, estateOpens.value)
            assertEquals(0, secretaryOpens.value)
            assertEquals(0, exchangeOpens.value)
            assertEquals(0, pauses.value)
            onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(BANK_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }
}
