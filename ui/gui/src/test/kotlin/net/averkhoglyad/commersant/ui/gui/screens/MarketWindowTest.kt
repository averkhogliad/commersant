@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.MarketLevelState
import net.averkhoglyad.commersant.ui.shared.party.MarketPanelState
import net.averkhoglyad.commersant.ui.shared.party.MarketSectionState
import net.averkhoglyad.commersant.ui.shared.party.MarketSectionsState
import net.averkhoglyad.commersant.ui.shared.party.MarketStep
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Окно рынка GUI: модальный оверлей поверх доски экрана партии и монтаж на основной
 * экран (`game/gui-layout`, ADDED «Окно рынка на основном экране», сценарии «Кнопка
 * рынка видна», «Модал рынка поверх экрана», «Сообщение поверх окна»; `game/market-ui`,
 * требования «Тексты окна рынка», «Клавиши окна рынка», «Область применения: только GUI»,
 * сценарии «TUI не содержит окна», «Панель имущества без изменений»; `game/estate-trade-ui`,
 * сценарий «Покупка остаётся поверхностью рынка»; design `add-market-purchase-ui`
 * §«Состав и сборка окна»).
 *
 * Проверяются кнопка «Рынок» рядом с кнопками панелей и клавиша F2, модал поверх доски,
 * канонические тексты контент-слоя ([MarketMessages]) и готовое состояние окна
 * ([MarketPanelState]) без вычислений верстки, шаги подтверждения и страховки,
 * клавиатурная карта F2/Enter/«1»/Esc/Space, приоритет сообщения (оверлей выше и
 * перехватывает ввод, включая «1» и Enter на страховочном шаге), эксклюзивность
 * F1/F2/F3/F4/F9, неизменность F4-панели и отсутствие окна рынка в TUI. Локаль
 * фиксирована, как в остальных compose-тестах экрана партии.
 */
class MarketWindowTest {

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

    private fun levelPrice(level: Int, zero: Set<Int>): String =
        if (level in zero) MarketPanelState.UNAVAILABLE_PRICE else (level * 100).toString()

    private fun section(
        asset: LevelAsset,
        currentLevel: Int,
        currentValue: String,
        zero: Set<Int> = emptySet(),
        broken: Set<Int> = emptySet(),
        insured: Boolean = false,
    ): MarketSectionState =
        MarketSectionState(
            asset = asset,
            currentLevel = currentLevel,
            currentValue = currentValue,
            levels = (1..11).map { level ->
                val price = levelPrice(level, zero)
                MarketLevelState(
                    level = level,
                    price = price,
                    selectable = price != MarketPanelState.UNAVAILABLE_PRICE,
                    brokenModel = level in broken,
                )
            },
            insured = insured,
        )

    private fun marketPanel(
        step: MarketStep = MarketStep.Sections,
        carLevel: Int = 2,
        carValue: String = "2500",
        carZero: Set<Int> = emptySet(),
        carBroken: Set<Int> = emptySet(),
        carInsured: Boolean = false,
        houseLevel: Int = 3,
        houseValue: String = "8000",
        houseZero: Set<Int> = emptySet(),
        houseInsured: Boolean = false,
    ): MarketPanelState =
        MarketPanelState(
            sections = MarketSectionsState(
                car = section(
                    asset = LevelAsset.CAR,
                    currentLevel = carLevel,
                    currentValue = carValue,
                    zero = carZero,
                    broken = carBroken,
                    insured = carInsured,
                ),
                house = section(
                    asset = LevelAsset.HOUSE,
                    currentLevel = houseLevel,
                    currentValue = houseValue,
                    zero = houseZero,
                    insured = houseInsured,
                ),
            ),
            step = step,
        )

    // AC: «Кнопка рынка видна» и «Модал рынка поверх экрана».

    @Test
    fun `market button is visible next to panel buttons and opens the modal over the screen`() =
        runDesktopComposeUiTest {
            val panelState = mutableStateOf<MarketPanelState?>(null)
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = panelState.value,
                    onOpenMarketPanel = {
                        opens.value += 1
                        panelState.value = marketPanel()
                    },
                )
            }

            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertExists()
            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertIsEnabled()
            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertTextEquals(MarketMessages.TITLE)
            onNodeWithTag(BANK_ENTRY_BUTTON_TAG).assertExists()
            onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).assertExists()
            // Кнопка рынка стоит в одной строке шапки с кнопками банка и имущества.
            val marketTop = onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).getBoundsInRoot().top.value
            val bankTop = onNodeWithTag(BANK_ENTRY_BUTTON_TAG).getBoundsInRoot().top.value
            val estateTop = onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).getBoundsInRoot().top.value
            assertEquals(bankTop, marketTop, 0.5f, "кнопка рынка рядом с кнопкой банка")
            assertEquals(estateTop, marketTop, 0.5f, "кнопка рынка рядом с кнопкой имущества")
            onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)

            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).performClick()

            assertEquals(1, opens.value)
            onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(MARKET_TITLE_TAG).assertTextEquals(MarketMessages.TITLE)
            onNodeWithTag(MARKET_HINT_TAG).assertTextEquals(MarketMessages.HINT)
            // Доска остаётся под модалом — окно не заменяет экран
            onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)
        }

    @Test
    fun `f2 opens the market modal over the screen`() = runDesktopComposeUiTest {
        val panelState = mutableStateOf<MarketPanelState?>(null)
        val opens = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                marketPanel = panelState.value,
                onOpenMarketPanel = {
                    opens.value += 1
                    panelState.value = marketPanel()
                },
            )
        }

        onRoot().performKeyInput { pressKey(Key.F2) }

        assertEquals(1, opens.value)
        onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
        onNodeWithTag(MARKET_TITLE_TAG).assertTextEquals(MarketMessages.TITLE)
        onNodeWithTag(MARKET_HINT_TAG).assertTextEquals(MarketMessages.HINT)
        onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)
    }

    @Test
    fun `closed market window leaves the board without the market overlay`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = null,
                )
            }

            onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertExists()
            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertTextEquals(MarketMessages.TITLE)
            onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)
        }

    // AC: хром рисует канонические тексты и готовое состояние окна из снимка.

    @Test
    fun `window renders canonical title hint menu and snapshot sections with levels`() =
        runDesktopComposeUiTest {
            val selections = mutableStateOf(emptyList<Pair<LevelAsset, Int>>())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = marketPanel(
                        carZero = setOf(5),
                        carBroken = setOf(3),
                        carInsured = true,
                        houseInsured = false,
                    ),
                    onSelectMarketLevel = { asset, level ->
                        selections.value = selections.value + (asset to level)
                    },
                )
            }

            onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(MARKET_TITLE_TAG).assertTextEquals(MarketMessages.TITLE)
            onNodeWithTag(MARKET_HINT_TAG).assertTextEquals(MarketMessages.HINT)
            onNodeWithTag(MARKET_MENU_TAG).assertTextEquals(MarketMessages.MENU)
            onNodeWithTag(MARKET_SECTIONS_TAG).assertExists()
            onNodeWithTag(marketSectionTag(LevelAsset.CAR)).assertExists()
            onNodeWithTag(marketSectionTag(LevelAsset.HOUSE)).assertExists()
            onNodeWithTag(marketSectionCurrentLevelTag(LevelAsset.CAR))
                .assertTextEquals("2")
            onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.CAR))
                .assertTextEquals("2500")
            onNodeWithTag(marketSectionCurrentLevelTag(LevelAsset.HOUSE))
                .assertTextEquals("3")
            onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.HOUSE))
                .assertTextEquals("8000")
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.CAR))
                .assertTextEquals(MarketMessages.INSURANCE_INSURED)
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.CAR))
                .assertTextEquals("Застрахован")
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                .assertTextEquals(MarketMessages.INSURANCE_UNINSURED)
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                .assertTextEquals("Не застрахован")
            onAllNodesWithText(MarketMessages.INSURANCE_FACT_LABEL).assertCountEquals(2)

            // Раздел авто: уровни 1..11, числовые подписи и цены из состояния.
            (1..11).forEach { level ->
                onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, level)).assertExists()
                onNodeWithTag(marketLevelLabelTag(LevelAsset.CAR, level), useUnmergedTree = true)
                    .assertTextEquals(level.toString())
                onNodeWithTag(marketLevelPriceTag(LevelAsset.CAR, level), useUnmergedTree = true)
                    .assertTextEquals(levelPrice(level, setOf(5)))
            }
            // Нулевая цена — прочерк, строка приглушена и шаг не открывает.
            val zeroRow = onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, 5))
            zeroRow.assertIsNotEnabled()
            onNodeWithTag(marketLevelPriceTag(LevelAsset.CAR, 5), useUnmergedTree = true)
                .assertTextEquals(MarketPanelState.UNAVAILABLE_PRICE)
            zeroRow.performTouchInput { click() }
            // Сломанная модель помечена канонической строкой и остаётся выбираемой.
            onNodeWithTag(marketLevelBrokenTag(LevelAsset.CAR, 3), useUnmergedTree = true)
                .assertTextEquals(MarketMessages.BROKEN_CAR)
            onAllNodesWithTag(marketLevelBrokenTag(LevelAsset.CAR, 4), useUnmergedTree = true)
                .assertCountEquals(0)
            onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, 3)).assertIsEnabled().performClick()
            onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, 2)).assertIsEnabled().performClick()
            onNodeWithTag(marketLevelRowTag(LevelAsset.HOUSE, 4)).assertIsEnabled().performClick()

            assertEquals(
                listOf(
                    LevelAsset.CAR to 3,
                    LevelAsset.CAR to 2,
                    LevelAsset.HOUSE to 4,
                ),
                selections.value,
            )
        }

    @Test
    fun `state update refreshes market sections without extra intents`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(marketPanel())
            val selections = mutableStateOf(emptyList<Pair<LevelAsset, Int>>())
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = panel.value,
                    onSelectMarketLevel = { asset, level ->
                        selections.value = selections.value + (asset to level)
                    },
                )
            }

            onNodeWithTag(marketSectionCurrentLevelTag(LevelAsset.CAR))
                .assertTextEquals("2")
            onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.CAR))
                .assertTextEquals("2500")
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.CAR))
                .assertTextEquals(MarketMessages.INSURANCE_UNINSURED)
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                .assertTextEquals(MarketMessages.INSURANCE_UNINSURED)
            onNodeWithTag(marketLevelPriceTag(LevelAsset.CAR, 3), useUnmergedTree = true)
                .assertTextEquals("300")

            runOnIdle {
                panel.value = marketPanel(
                    carLevel = 4,
                    carValue = "4321",
                    carZero = setOf(3),
                    carInsured = true,
                    houseInsured = true,
                )
            }

            onNodeWithTag(marketSectionCurrentLevelTag(LevelAsset.CAR))
                .assertTextEquals("4")
            onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.CAR))
                .assertTextEquals("4321")
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.CAR))
                .assertTextEquals(MarketMessages.INSURANCE_INSURED)
            onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                .assertTextEquals(MarketMessages.INSURANCE_INSURED)
            onNodeWithTag(marketLevelPriceTag(LevelAsset.CAR, 3), useUnmergedTree = true)
                .assertTextEquals(MarketPanelState.UNAVAILABLE_PRICE)
            onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, 3)).assertIsNotEnabled()
            assertEquals(emptyList(), selections.value)
            onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
        }

    // AC: шаг подтверждения и страховочный шаг.

    @Test
    fun `confirmation step shows snapshot facts separately and calls confirm and cancel`() =
        runDesktopComposeUiTest {
            val confirms = mutableStateOf(0)
            val cancels = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = marketPanel(step = MarketStep.Confirmation(LevelAsset.CAR, 3)),
                    onConfirmMarketStep = { confirms.value += 1 },
                    onCancelMarketStep = { cancels.value += 1 },
                )
            }

            onNodeWithTag(MARKET_CONFIRMATION_STEP_TAG).assertExists()
            onAllNodesWithTag(MARKET_INSURANCE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(MARKET_CONFIRMATION_ASSET_TAG)
                .assertTextEquals(StatusPanel.CAR)
            onNodeWithTag(MARKET_CONFIRMATION_TARGET_LEVEL_TAG)
                .assertTextEquals("3")
            onNodeWithTag(MARKET_CONFIRMATION_TARGET_PRICE_TAG)
                .assertTextEquals("300")
            onNodeWithTag(MARKET_CONFIRMATION_CURRENT_LEVEL_TAG)
                .assertTextEquals("2")
            onNodeWithTag(MARKET_CONFIRMATION_CURRENT_VALUE_TAG)
                .assertTextEquals("2500")
            // Строк будущего баланса, итога, зачёта и премии нет.
            listOf("Итого", "Премия", "Зачёт", "Баланс").forEach { forbidden ->
                onAllNodesWithText(forbidden).assertCountEquals(0)
            }
            // Выбор уровня при открытом шаге недоступен.
            onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, 4)).assertIsNotEnabled()

            onNodeWithTag(MARKET_CANCEL_BUTTON_TAG).performClick()
            assertEquals(1, cancels.value)
            assertEquals(0, confirms.value)

            onNodeWithTag(MARKET_CONFIRM_BUTTON_TAG).performClick()
            assertEquals(1, confirms.value)
            assertEquals(1, cancels.value)
        }

    @Test
    fun `insurance step shows canonical title and question without amount for both assets`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf(marketPanel(step = MarketStep.Insurance(LevelAsset.CAR, 3)))
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = panel.value,
                )
            }

            onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
            onAllNodesWithTag(MARKET_CONFIRMATION_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(MARKET_INSURANCE_TITLE_TAG)
                .assertTextEquals(MarketMessages.INSURANCE_TITLE)
            onNodeWithTag(MARKET_INSURANCE_TITLE_TAG)
                .assertTextEquals("Страховое агенство")
            onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                .assertTextEquals(
                    MarketMessages.INSURANCE_CAR_QUESTION + MarketMessages.INSURANCE_ANSWER_SUFFIX,
                )
            onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                .assertTextEquals("Вы не хотели бы застраховать машину [1- да]")
            onNodeWithTag(MARKET_INSURANCE_ASSET_TAG).assertTextEquals(StatusPanel.CAR)
            onNodeWithTag(MARKET_INSURANCE_TARGET_LEVEL_TAG).assertTextEquals("3")
            onAllNodesWithText("Вы не хотели бы застраховать дом", substring = true)
                .assertCountEquals(0)
            onAllNodesWithTag(MARKET_INSURANCE_YES_BUTTON_TAG).assertCountEquals(1)
            onAllNodesWithTag(MARKET_INSURANCE_NO_BUTTON_TAG).assertCountEquals(1)
            onAllNodesWithTag(MARKET_CANCEL_BUTTON_TAG).assertCountEquals(1)

            runOnIdle {
                panel.value = marketPanel(step = MarketStep.Insurance(LevelAsset.HOUSE, 2))
            }

            onNodeWithTag(MARKET_INSURANCE_TITLE_TAG)
                .assertTextEquals(MarketMessages.INSURANCE_TITLE)
            onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                .assertTextEquals(
                    MarketMessages.INSURANCE_HOUSE_QUESTION + MarketMessages.INSURANCE_ANSWER_SUFFIX,
                )
            onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                .assertTextEquals("Вы не хотели бы застраховать дом [1- да]")
            onNodeWithTag(MARKET_INSURANCE_ASSET_TAG).assertTextEquals(StatusPanel.HOUSE)
            onNodeWithTag(MARKET_INSURANCE_TARGET_LEVEL_TAG).assertTextEquals("2")
            onAllNodesWithText("Вы не хотели бы застраховать машину", substring = true)
                .assertCountEquals(0)
        }

    @Test
    fun `insurance step buttons call the answer and cancel intents`() =
        runDesktopComposeUiTest {
            val answers = mutableStateOf(emptyList<Boolean>())
            val cancels = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = marketPanel(step = MarketStep.Insurance(LevelAsset.CAR, 3)),
                    onAnswerMarketInsurance = { insured -> answers.value = answers.value + insured },
                    onCancelMarketStep = { cancels.value += 1 },
                )
            }

            onNodeWithTag(MARKET_INSURANCE_YES_BUTTON_TAG).performClick()
            onNodeWithTag(MARKET_INSURANCE_NO_BUTTON_TAG).performClick()
            onNodeWithTag(MARKET_CANCEL_BUTTON_TAG).performClick()

            assertEquals(listOf(true, false), answers.value)
            assertEquals(1, cancels.value)
        }

    // AC: клавиши окна рынка (F2/Enter/«1»/Esc/Space) и приоритет шага.

    @Test
    fun `enter confirms an open step and does nothing on sections`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(marketPanel())
        val confirms = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                marketPanel = panel.value,
                onConfirmMarketStep = { confirms.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(0, confirms.value, "Enter without an open step must not confirm")

        runOnIdle { panel.value = marketPanel(step = MarketStep.Confirmation(LevelAsset.CAR, 3)) }
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, confirms.value)

        runOnIdle { panel.value = marketPanel(step = MarketStep.Insurance(LevelAsset.CAR, 3)) }
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(2, confirms.value, "Enter on the insurance step goes through the confirm intent")
    }

    @Test
    fun `one answers yes only on the insurance step`() = runDesktopComposeUiTest {
        val panel = mutableStateOf(marketPanel(step = MarketStep.Confirmation(LevelAsset.CAR, 3)))
        val answers = mutableStateOf(emptyList<Boolean>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                marketPanel = panel.value,
                onAnswerMarketInsurance = { insured -> answers.value = answers.value + insured },
            )
        }

        onRoot().performKeyInput { pressKey(Key.One) }

        assertEquals(emptyList(), answers.value, "1 must not answer on the confirmation step")

        runOnIdle { panel.value = marketPanel(step = MarketStep.Insurance(LevelAsset.HOUSE, 2)) }
        onRoot().performKeyInput { pressKey(Key.One) }

        assertEquals(listOf(true), answers.value)
    }

    @Test
    fun `escape cancels an open step first and closes the window on sections`() =
        runDesktopComposeUiTest {
            val panel = mutableStateOf<MarketPanelState?>(
                marketPanel(step = MarketStep.Insurance(LevelAsset.CAR, 3)),
            )
            val cancels = mutableStateOf(0)
            val closes = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    marketPanel = panel.value,
                    onCancelMarketStep = {
                        cancels.value += 1
                        panel.value = panel.value?.copy(step = MarketStep.Sections)
                    },
                    onCloseMarketPanel = {
                        closes.value += 1
                        panel.value = null
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, cancels.value)
            assertEquals(0, closes.value)
            onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(MARKET_INSURANCE_STEP_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(1, closes.value)
            onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_SCREEN_ROOT_TAG).assertIsFocused()
        }

    @Test
    fun `level rows are disabled while a market step is open`() = runDesktopComposeUiTest {
        val selections = mutableStateOf(emptyList<Pair<LevelAsset, Int>>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                marketPanel = marketPanel(step = MarketStep.Confirmation(LevelAsset.CAR, 3)),
                onSelectMarketLevel = { asset, level ->
                    selections.value = selections.value + (asset to level)
                },
            )
        }

        onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, 4)).assertIsNotEnabled()
        onNodeWithTag(marketLevelRowTag(LevelAsset.HOUSE, 2)).assertIsNotEnabled()
        onNodeWithTag(marketLevelRowTag(LevelAsset.CAR, 4)).performTouchInput { click() }
        onNodeWithTag(marketLevelRowTag(LevelAsset.HOUSE, 2)).performTouchInput { click() }

        assertEquals(emptyList(), selections.value)
    }

    // AC: эксклюзивность окон и панелей (F1/F2/F3/F4/F9 и кнопки входа).

    @Test
    fun `market entry is disabled and f2 is a no-op while a message is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message,
                    onOpenMarketPanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F2) }

            assertEquals(0, opens.value)
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `market entry is disabled and f2 is a no-op while the estate panel is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                    onOpenMarketPanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F2) }

            assertEquals(0, opens.value)
            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `market entry is disabled and f2 is a no-op while the bank panel is open`() =
        runDesktopComposeUiTest {
            val opens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    bankPanel = BankPanelState(),
                    onOpenMarketPanel = { opens.value += 1 },
                )
            }

            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onRoot().performKeyInput { pressKey(Key.F2) }

            assertEquals(0, opens.value)
            onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `open market window blocks other entries and f1 f2 f3 f4 f9 do not open another surface`() =
        runDesktopComposeUiTest {
            val bankOpens = mutableStateOf(0)
            val marketOpens = mutableStateOf(0)
            val exchangeOpens = mutableStateOf(0)
            val estateOpens = mutableStateOf(0)
            val secretaryOpens = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    onOpenBankPanel = { bankOpens.value += 1 },
                    onOpenMarketPanel = { marketOpens.value += 1 },
                    onOpenExchangePanel = { exchangeOpens.value += 1 },
                    onOpenEstatePanel = { estateOpens.value += 1 },
                    onOpenSecretaryPanel = { secretaryOpens.value += 1 },
                    marketPanel = marketPanel(),
                )
            }

            onNodeWithTag(BANK_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(ESTATE_ENTRY_BUTTON_TAG).assertIsNotEnabled()
            onNodeWithTag(SECRETARY_ENTRY_BUTTON_TAG).assertIsNotEnabled()

            listOf(Key.F1, Key.F2, Key.F3, Key.F4, Key.F9).forEach { key ->
                onRoot().performKeyInput { pressKey(key) }
            }
            // Space без поля поглощается окном и не переключает паузу.
            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(0, bankOpens.value)
            assertEquals(0, marketOpens.value)
            assertEquals(0, exchangeOpens.value)
            assertEquals(0, estateOpens.value)
            assertEquals(0, secretaryOpens.value)
            assertEquals(0, pauses.value)
            onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(BANK_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    // AC: сообщение поверх окна и перехватывает ввод (включая «1» и Enter страховочного шага).

    @Test
    fun `message overlay stays above the market window and intercepts input`() =
        runDesktopComposeUiTest {
            val messageConfirms = mutableStateOf(0)
            val marketConfirms = mutableStateOf(0)
            val marketAnswers = mutableStateOf(emptyList<Boolean>())
            val marketCancels = mutableStateOf(0)
            val marketCloses = mutableStateOf(0)
            val pauses = mutableStateOf(0)
            val bankOpens = mutableStateOf(0)
            val marketOpens = mutableStateOf(0)
            val exchangeOpens = mutableStateOf(0)
            val estateOpens = mutableStateOf(0)
            val secretaryOpens = mutableStateOf(0)
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = { pauses.value += 1 },
                    message = message,
                    onConfirmMessage = { messageConfirms.value += 1 },
                    onOpenBankPanel = { bankOpens.value += 1 },
                    onOpenMarketPanel = { marketOpens.value += 1 },
                    onOpenExchangePanel = { exchangeOpens.value += 1 },
                    onOpenEstatePanel = { estateOpens.value += 1 },
                    onOpenSecretaryPanel = { secretaryOpens.value += 1 },
                    marketPanel = marketPanel(step = MarketStep.Insurance(LevelAsset.CAR, 3)),
                    onConfirmMarketStep = { marketConfirms.value += 1 },
                    onAnswerMarketInsurance = { insured -> marketAnswers.value = marketAnswers.value + insured },
                    onCancelMarketStep = { marketCancels.value += 1 },
                    onCloseMarketPanel = { marketCloses.value += 1 },
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(MARKET_TITLE_TAG).assertTextEquals(MarketMessages.TITLE)
            onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
            // Доска остаётся под обоими слоями
            onAllNodesWithText("1.1.2000, Суббота").assertCountEquals(1)

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, messageConfirms.value)
            assertEquals(0, marketConfirms.value, "Enter confirms the message, not the insurance step")

            onRoot().performKeyInput { pressKey(Key.One) }

            assertEquals(
                emptyList(),
                marketAnswers.value,
                "1 must not answer the insurance step while a message is open",
            )

            onRoot().performKeyInput { pressKey(Key.Escape) }

            assertEquals(0, marketCancels.value, "the message intercepts Escape")
            assertEquals(0, marketCloses.value)

            onRoot().performKeyInput { pressKey(Key.Spacebar) }

            assertEquals(1, pauses.value, "Space keeps the pause intent")

            listOf(Key.F1, Key.F2, Key.F3, Key.F4, Key.F9).forEach { key ->
                onRoot().performKeyInput { pressKey(key) }
            }

            assertEquals(0, bankOpens.value)
            assertEquals(0, marketOpens.value)
            assertEquals(0, exchangeOpens.value)
            assertEquals(0, estateOpens.value)
            assertEquals(0, secretaryOpens.value)
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
            onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                .assertTextEquals(
                    MarketMessages.INSURANCE_CAR_QUESTION + MarketMessages.INSURANCE_ANSWER_SUFFIX,
                )

            // Клик по оверлею сообщения подтверждает сообщение: сообщение — верхний слой.
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).performClick()

            assertEquals(2, messageConfirms.value)
            assertEquals(0, marketConfirms.value)
            assertEquals(emptyList(), marketAnswers.value)
            assertEquals(0, marketCancels.value)
            assertEquals(0, marketCloses.value)
        }

    // AC: негатив — TUI не содержит окна рынка, панель имущества без изменений.

    @Test
    fun `tui adapter contains no market window or market operations`() {
        val root = repositoryRoot()
        val tuiSources = mainSources(root, "ui/tui/src/main")
        val forbidden = listOf(
            "MarketWindow",
            "MarketPanel",
            "MarketMessages",
            "MarketOperationMessages",
            "marketPanel",
            "openMarketPanel",
            "selectMarketLevel",
            "confirmMarketStep",
            "answerMarketInsurance",
            "cancelMarketStep",
        )
        val violations = tuiSources.flatMap { path ->
            val source = Files.readString(path)
            forbidden.filter { symbol -> source.contains(symbol) }
                .map { symbol -> "${root.relativize(path).toString().replace('\\', '/')}: $symbol" }
        }

        assertEquals(emptyList(), violations, "TUI-адаптер не содержит окна и операций рынка")
        // TUI-экран по-прежнему один каркас без поверхностей рынка
        val mainScreen = Files.readString(
            root.resolve("ui/tui/src/main/kotlin/net/averkhoglyad/commersant/ui/tui/screens/MainScreen.kt"),
        )
        assertTrue(mainScreen.contains("fun CommersantTui()"))
    }

    @Test
    fun `estate panel remains a sell-only surface without purchase or market elements`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    estatePanel = EstatePanelState(),
                )
            }

            onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
            onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(MARKET_SECTIONS_TAG).assertCountEquals(0)
            onAllNodesWithTag(MARKET_CONFIRMATION_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(MARKET_INSURANCE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithText(MarketMessages.INSURANCE_TITLE).assertCountEquals(0)
            onAllNodesWithText(MarketMessages.MENU).assertCountEquals(0)
            onAllNodesWithText(MarketMessages.BROKEN_CAR).assertCountEquals(0)
            onAllNodesWithText("Купить").assertCountEquals(0)
            listOf(
                ESTATE_CAR_SELL_TAG,
                ESTATE_HOUSE_SELL_TAG,
                ESTATE_OIL_SELL_TAG,
                ESTATE_LAND_SELL_TAG,
            ).forEach { tag ->
                onNodeWithTag(tag).assertExists()
                onNodeWithTag(tag).assertTextEquals(ESTATE_SELL_LABEL)
            }
            onAllNodesWithText(ESTATE_SELL_LABEL).assertCountEquals(4)
            onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        }

    @Test
    fun `estate panel source stays free of purchase market and insurance elements`() {
        val root = repositoryRoot()
        val sources = listOf(
            "ui/gui/src/main/kotlin/net/averkhoglyad/commersant/ui/gui/screens/EstatePanel.kt",
            "ui/shared/src/main/kotlin/net/averkhoglyad/commersant/ui/shared/party/EstatePanelState.kt",
            "ui/shared/src/main/kotlin/net/averkhoglyad/commersant/ui/shared/party/EstatePanelComponent.kt",
        )
        val forbidden = listOf(
            "Market",
            "Insurance",
            "BuyLevelAsset",
            "Купить",
            "Страхов",
        )
        val violations = sources.flatMap { relative ->
            val path = root.resolve(relative)
            assertTrue(Files.isRegularFile(path), "исходник F4-панели на месте: $relative")
            val source = Files.readString(path)
            forbidden.filter { symbol -> source.contains(symbol) }
                .map { symbol -> "$relative: $symbol" }
        }

        assertEquals(emptyList(), violations, "F4-панель не содержит покупки, рынка и страховки")
    }
}

/**
 * Корень репозитория ищется по `settings.gradle.kts` среди рабочего каталога и его
 * предков: рабочий каталог Gradle-теста — каталог модуля `ui/gui`, а не корень.
 */
private fun repositoryRoot(): Path {
    var directory: Path? = Paths.get("").toAbsolutePath()
    while (directory != null) {
        if (Files.isRegularFile(directory.resolve("settings.gradle.kts"))) {
            return directory
        }
        directory = directory.parent
    }
    error("settings.gradle.kts не найден среди рабочего каталога и его предков")
}

/** Kotlin-исходники производственного модуля [relative] из корня репозитория. */
private fun mainSources(root: Path, relative: String): List<Path> {
    val directory = root.resolve(relative)
    Files.walk(directory).use { paths ->
        return paths
            .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
            .toList()
    }
}
