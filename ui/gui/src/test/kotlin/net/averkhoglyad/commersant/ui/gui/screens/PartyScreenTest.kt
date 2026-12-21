@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.EstateAsset
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.ExchangeCurrentPriceState
import net.averkhoglyad.commersant.ui.shared.party.ExchangeHistoryRecordState
import net.averkhoglyad.commersant.ui.shared.party.ExchangeHistoryRowState
import net.averkhoglyad.commersant.ui.shared.party.ExchangePanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Основной игровой экран: шапка стартовой партии и после смены дня, панель
 * показателей == снапшот, индикация паузы, Space транслируется в intent паузы.
 * Локаль тестов фиксирована (названия дней — слой рендеринга).
 */
class PartyScreenTest {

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

    @Test
    fun `header shows start date and weekday`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        onNodeWithText("Сегодня :").assertExists()
        onNodeWithText("1.1.2000, Суббота").assertExists()
    }

    @Test
    fun `header updates after day change`() = runDesktopComposeUiTest {
        val session = mutableStateOf(TestSessions.startOfDay)
        setContent {
            PartyScreen(session.value, paused = false, onTogglePause = {})
        }

        runOnIdle { session.value = TestSessions.nextDay }

        onNodeWithText("2.1.2000, Воскресенье").assertExists()
    }

    @Test
    fun `panel labels come from kernel content verbatim`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        // Подписи контент-слоя общего UI-модуля — корпус `docs/original/9` §13, дословно
        val labels = listOf(
            "Сегодня :",
            "У Вас на счету:",
            "Вы должны     :",
            "Вам должны    :",
            "Плата за дом :",
            "Плата за землю :",
            "Процент под кредит:",
            "Процент под долг  :",
            "Подоходный налог:",
            "BC:",
        )
        labels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Подписи цен — константы контент-слоя общего UI-модуля вне корпуса §13 (минимальные наименования)
        listOf(StatusPanel.LAND_PRICE, StatusPanel.OIL_PRICE)
            .forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }

    @Test
    fun `panel values match the snapshot`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        // Значения == снапшот, вычислений на верске нет
        val values = listOf(
            "50000",                    // баланс
            "1200",                     // Вам должны (вклады)
            "3000",                     // Вы должны (займы)
            AssetNames.displayName("car.moskvich-412") + " / 2500", // машина
            AssetNames.displayName("property.03") + " / 8000", // дом
            "200",                      // нефть
            "75",                       // земля
            "7 %",                      // плата за дом
            "6 %",                      // плата за землю
            "2 %",                      // подоходный налог
            "12 %",                     // процент под кредит
            "9 %",                      // процент под долг
            "6000",                     // BC (заметность)
            "250",                      // цена земли
            "30",                       // мировая цена нефти
        )
        values.forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }

    @Test
    fun `money values keep whole-number view`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        // Денежные BigDecimal панели — целый вид, знаки scale 2 не рендерятся
        val fractional = listOf(
            "50000.00",
            "1200.00",
            "3000.00",
            AssetNames.displayName("car.moskvich-412") + " / 2500.00",
            AssetNames.displayName("property.03") + " / 8000.00",
            "250.00",                   // цена земли — целый вид
            "30.00",                    // мировая цена нефти — целый вид
        )
        fractional.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `pause indicator appears and disappears with pause state`() = runDesktopComposeUiTest {
        val paused = mutableStateOf(false)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = paused.value,
                onTogglePause = { paused.value = !paused.value },
            )
        }

        // Во время паузы индикация появляется
        onAllNodesWithText("Пауза").assertCountEquals(0)
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        onNodeWithText("Пауза").assertExists()

        // После возобновления индикация исчезает
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        onAllNodesWithText("Пауза").assertCountEquals(0)
    }

    @Test
    fun `space key calls the pause intent`() = runDesktopComposeUiTest {
        val toggles = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { toggles.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, toggles.value)
    }

    @Test
    fun `pause button calls the pause intent`() = runDesktopComposeUiTest {
        val toggles = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { toggles.value += 1 },
            )
        }

        // Кнопка паузы транслирует клик в тот же intent, что и клавиша Space
        // (spec `polish-gui-visual-style`, ADDED «Кнопка паузы в шапке основного экрана»).
        onNodeWithTag(PARTY_PAUSE_BUTTON_TAG).performClick()

        assertEquals(1, toggles.value)
    }

    @Test
    fun `accept button confirms the message once`() = runDesktopComposeUiTest {
        var confirms = 0
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = PartyMessage(title = "Счет за дом", line = "Вы должны 200"),
                onConfirmMessage = { confirms += 1 },
            )
        }

        // Видимая кнопка «Принять» подтверждает сообщение; клик по оверлею работает как прежде
        // (spec `polish-gui-visual-style`, ADDED «Кнопка подтверждения в окне сообщения»).
        onNodeWithTag(PARTY_MESSAGE_ACCEPT_BUTTON_TAG).performClick()

        assertEquals(1, confirms)
    }

    @Test
    fun `open message keeps input priority over an open panel`() = runDesktopComposeUiTest {
        val message = PartyMessage(title = "Счет за дом", line = "Вы должны 200")
        val messageConfirms = mutableStateOf(0)
        val operationConfirms = mutableStateOf(0)
        val stepCancels = mutableStateOf(0)
        val closes = mutableStateOf(0)
        val pauses = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { pauses.value += 1 },
                message = message,
                onConfirmMessage = { messageConfirms.value += 1 },
                estatePanel = EstatePanelState(asset = EstateAsset.OIL, amount = "100"),
                onConfirmEstateOperation = { operationConfirms.value += 1 },
                onCancelEstateStep = { stepCancels.value += 1 },
                onCloseEstatePanel = { closes.value += 1 },
            )
        }

        // Enter подтверждает сообщение, а не шаг панели.
        onRoot().performKeyInput { pressKey(Key.Enter) }

        assertEquals(1, messageConfirms.value)
        assertEquals(0, operationConfirms.value)

        // Esc не закрывает панель и не отменяет её шаг.
        onRoot().performKeyInput { pressKey(Key.Escape) }

        assertEquals(0, closes.value)
        assertEquals(0, stepCancels.value)

        // Space ставит паузу, а не уходит в поле количества.
        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, pauses.value)

        onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
        onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
        onAllNodesWithTag(ESTATE_STEP_TAG).assertCountEquals(1)
    }

    @Test
    fun `exchange z and n keys select the purchase assets`() = runDesktopComposeUiTest {
        // Подсказка оригинала «Z, N - покупка» (§14.2): Z — земля, N — нефть.
        val selections = mutableStateOf(emptyList<StockAsset>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                exchangePanel = exchangePanel(),
                onSelectExchangeAsset = { selections.value = selections.value + it },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Z) }
        onRoot().performKeyInput { pressKey(Key.N) }

        assertEquals(listOf(StockAsset.LAND, StockAsset.OIL), selections.value)
    }

    @Test
    fun `exchange letters go to the amount field with an open step`() = runDesktopComposeUiTest {
        val selections = mutableStateOf(emptyList<StockAsset>())
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                exchangePanel = exchangePanel(purchaseAsset = StockAsset.OIL),
                onSelectExchangeAsset = { selections.value = selections.value + it },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Z) }
        onRoot().performKeyInput { pressKey(Key.N) }

        assertEquals(emptyList(), selections.value)
        onNodeWithTag(EXCHANGE_QUESTION_TAG).assertTextEquals(ExchangeMessages.ASK_BARRELS)
    }

    /** Минимальная проекция окна биржи: по одной записи истории на актив. */
    private fun exchangePanel(purchaseAsset: StockAsset? = null): ExchangePanelState =
        ExchangePanelState(
            oilHistory = ExchangeHistoryRowState(
                label = ExchangeMessages.ROW_OIL,
                records = listOf(ExchangeHistoryRecordState(month = "1", price = "30")),
            ),
            landHistory = ExchangeHistoryRowState(
                label = ExchangeMessages.ROW_LAND,
                records = listOf(ExchangeHistoryRecordState(month = "1", price = "250")),
            ),
            currentPrices = ExchangeCurrentPriceState(oil = "30", land = "250"),
            purchaseAsset = purchaseAsset,
        )
}
