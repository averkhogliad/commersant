@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.DecomposeSettings
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.application.time.GameTimeConfig
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat
import net.averkhoglyad.commersant.ui.shared.party.RootChild
import net.averkhoglyad.commersant.ui.shared.party.RootComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Сквозные GUI-сценарии окна биржи на живом движке с фиксированным источником
 * (`openspec` задачи 4.1 change `add-exchange-ui`; `game/gui-layout`: кнопка и F3,
 * модал поверх экрана, сообщение выше окна; `game/exchange-ui`: таблица из реального
 * снимка, покупка и сообщение результата).
 *
 * В отличие от [ExchangeWindowTest] (готовые состояния-фикстуры) здесь монтируется
 * настоящий [RootComponent] с живым `GameEngine` и фиксированным зерном, а
 * взаимодействие идёт через Compose-экран `CommersantApp`/`RootView` и живой тикер.
 */
class ExchangeLiveGuiTest {

    private lateinit var defaultLocale: Locale

    @BeforeEach
    fun setUp() {
        defaultLocale = Locale.getDefault()
        Locale.setDefault(Locale("ru", "RU"))
        DecomposeSettings.settings = DecomposeSettings(mainThreadCheckEnabled = false)
    }

    @AfterEach
    fun tearDown() {
        Locale.setDefault(defaultLocale)
        DecomposeSettings.settings = DecomposeSettings()
    }

    @Test
    fun `live exchange window renders the real start history and completes an oil purchase through the gui`() =
        runDesktopComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val ticker = LiveGuiTicker()
                val root = liveRoot(ticker, scope)
                root.newParty()
                assertIs<RootChild.NameInput>(root.childStack.value.active.instance).component.onConfirm()
                val party = assertIs<RootChild.Party>(root.childStack.value.active.instance).component
                val start = party.state.value
                val startOil = PartyMoneyFormat.formatGrobels(start.world.globalOilPrice)
                val startLand = PartyMoneyFormat.formatGrobels(start.world.landPrice)

                setContent { CommersantApp(root) }

                onNodeWithTag(EXCHANGE_ENTRY_BUTTON_TAG).assertIsDisplayed().performClick()

                onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(EXCHANGE_TITLE_TAG).assertTextEquals(ExchangeMessages.TITLE)
                onNodeWithTag(exchangeRowLabelTag(StockAsset.OIL)).assertTextEquals(ExchangeMessages.ROW_OIL)
                onNodeWithTag(exchangeRowLabelTag(StockAsset.LAND)).assertTextEquals(ExchangeMessages.ROW_LAND)
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.OIL, 0)).assertTextEquals("1")
                onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.OIL, 0)).assertTextEquals(startOil)
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.LAND, 0)).assertTextEquals("1")
                onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.LAND, 0)).assertTextEquals(startLand)
                onNodeWithTag(EXCHANGE_CURRENT_OIL_PRICE_TAG).assertTextEquals(startOil)
                onNodeWithTag(EXCHANGE_CURRENT_LAND_PRICE_TAG).assertTextEquals(startLand)
                assertEquals(listOf(LiveTickerCall.PAUSE), ticker.calls)

                onNodeWithTag(exchangeBuyButtonTag(StockAsset.OIL)).performClick()

                onNodeWithTag(EXCHANGE_QUESTION_TAG).assertTextEquals(ExchangeMessages.ASK_BARRELS)
                onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).assertTextEquals("")
                onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
                onNodeWithTag(EXCHANGE_AMOUNT_FIELD_TAG).performTextInput("250")
                onNodeWithTag(EXCHANGE_CONFIRM_BUTTON_TAG).assertIsEnabled().performClick()

                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                onAllNodesWithText("Куплено: 250 баррелей").assertCountEquals(1)
                onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
                val after = party.state.value
                val cost = MoneyMath.multiplyBy(start.world.globalOilPrice, BigDecimal.valueOf(250L))
                assertEquals(MoneyMath.normalize(start.player.balance - cost), after.player.balance)
                assertEquals(start.estate.oil + 250.0, after.estate.oil)
                assertEquals(listOf(LiveTickerCall.PAUSE), ticker.calls)

                // Enter подтверждает сообщение, а не шаг окна; окно остаётся открытым.
                onRoot().performKeyInput { pressKey(Key.Enter) }

                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(exchangeBuyButtonTag(StockAsset.OIL)).assertExists()

                onNodeWithTag(EXCHANGE_CLOSE_BUTTON_TAG).performClick()

                onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
                assertEquals(listOf(LiveTickerCall.PAUSE, LiveTickerCall.RESUME), ticker.calls)
            } finally {
                scope.cancel()
            }
        }

    @Test
    fun `live f3 opens the exchange window and the table follows a real month close through the live ticker`() =
        runDesktopComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val ticker = LiveGuiTicker()
                val root = liveRoot(ticker, scope)
                root.newParty()
                assertIs<RootChild.NameInput>(root.childStack.value.active.instance).component.onConfirm()
                val party = assertIs<RootChild.Party>(root.childStack.value.active.instance).component

                setContent { CommersantApp(root) }

                onRoot().performKeyInput { pressKey(Key.F3) }

                onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(EXCHANGE_TITLE_TAG).assertTextEquals(ExchangeMessages.TITLE)
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.OIL, 0)).assertTextEquals("1")
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.LAND, 0)).assertTextEquals("1")
                assertEquals(listOf(LiveTickerCall.PAUSE), ticker.calls)

                onNodeWithTag(EXCHANGE_CLOSE_BUTTON_TAG).performClick()

                onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
                assertEquals(listOf(LiveTickerCall.PAUSE, LiveTickerCall.RESUME), ticker.calls)

                runOnIdle {
                    repeat(JANUARY_DAYS) { ticker.tick(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS) }
                }

                val closed = party.state.value
                assertEquals(FEBRUARY_1, closed.date)
                assertEquals(2, closed.world.oilPriceHistory.size)
                assertEquals(2, closed.world.landPriceHistory.size)
                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                assertEquals(
                    listOf(LiveTickerCall.PAUSE, LiveTickerCall.RESUME, LiveTickerCall.PAUSE),
                    ticker.calls,
                    "the month close report holds the pause",
                )

                onRoot().performKeyInput { pressKey(Key.Enter) }

                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                assertEquals(
                    listOf(
                        LiveTickerCall.PAUSE,
                        LiveTickerCall.RESUME,
                        LiveTickerCall.PAUSE,
                        LiveTickerCall.RESUME,
                    ),
                    ticker.calls,
                )

                onRoot().performKeyInput { pressKey(Key.F3) }

                onNodeWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.OIL, 0)).assertTextEquals("1")
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.OIL, 1)).assertTextEquals("2")
                onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.OIL, 1))
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(closed.world.globalOilPrice))
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.LAND, 0)).assertTextEquals("1")
                onNodeWithTag(exchangeRowRecordMonthTag(StockAsset.LAND, 1)).assertTextEquals("2")
                onNodeWithTag(exchangeRowRecordPriceTag(StockAsset.LAND, 1))
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(closed.world.landPrice))
                onNodeWithTag(EXCHANGE_CURRENT_OIL_PRICE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(closed.world.globalOilPrice))
                onNodeWithTag(EXCHANGE_CURRENT_LAND_PRICE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(closed.world.landPrice))
                assertEquals(
                    listOf(
                        LiveTickerCall.PAUSE,
                        LiveTickerCall.RESUME,
                        LiveTickerCall.PAUSE,
                        LiveTickerCall.RESUME,
                        LiveTickerCall.PAUSE,
                    ),
                    ticker.calls,
                )
            } finally {
                scope.cancel()
            }
        }

    private fun liveRoot(ticker: LiveGuiTicker, scope: CoroutineScope): RootComponent {
        val lifecycle = LifecycleRegistry(initialState = Lifecycle.State.RESUMED)
        return RootComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle),
            exitApplication = {},
            engineScope = scope,
            tickerFactory = { ticker },
            seed = SEED,
        )
    }

    private companion object {
        /** Единое зерно живого движка GUI-сценария. */
        const val SEED: Long = 42L

        /** Дней от 1 января до 1 февраля 2000 года. */
        const val JANUARY_DAYS: Int = 31

        val FEBRUARY_1: LocalDate = LocalDate.of(2000, 2, 1)
    }
}

private enum class LiveTickerCall { PAUSE, RESUME }

/**
 * Живой тикер GUI-сценария: записывает intents паузы, публикует состояние паузы и
 * позволяет синхронно подать дельту дня, как это делает монотонный тикер приложения.
 */
private class LiveGuiTicker : GameTicker {
    private val mutableDeltas = MutableSharedFlow<Long>(extraBufferCapacity = DELTA_BUFFER_CAPACITY)
    override val deltas: Flow<Long> = mutableDeltas

    private val mutablePaused = MutableStateFlow(false)
    override val paused: StateFlow<Boolean> = mutablePaused

    val calls: MutableList<LiveTickerCall> = mutableListOf()

    override fun pause() {
        calls += LiveTickerCall.PAUSE
        mutablePaused.value = true
    }

    override fun resume() {
        calls += LiveTickerCall.RESUME
        mutablePaused.value = false
    }

    fun tick(deltaMillis: Long) {
        check(mutableDeltas.tryEmit(deltaMillis)) { "ticker delta buffer overflow" }
    }

    private companion object {
        const val DELTA_BUFFER_CAPACITY: Int = 128
    }
}
