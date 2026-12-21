@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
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
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.BankOperationKind
import net.averkhoglyad.commersant.ui.shared.party.MarketOperationMessages
import net.averkhoglyad.commersant.ui.shared.party.PartyComponent
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat
import net.averkhoglyad.commersant.ui.shared.party.RootChild
import net.averkhoglyad.commersant.ui.shared.party.RootComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Сквозные GUI-сценарии окна рынка на живом движке с фиксированным источником
 * (`game/market-ui` сценарии покупки по ключу, страховки, паузы, очереди и
 * эксклюзивности; `game/gui-layout` «Окно рынка на основном экране»; design
 * `refactor-level-asset-vo` §«Общий UI: рынок, имущество и сообщения по ключу»).
 *
 * В отличие от [MarketWindowTest] (готовые состояния-фикстуры) здесь монтируется
 * настоящий [RootComponent] с живым `GameEngine` и фиксированным зерном, а
 * взаимодействие идёт через Compose-экран `CommersantApp`/`RootView` и живой тикер.
 * Проверены F2/F1/F4 и кнопка входа, реальные наименования, цены и активы снимка,
 * выбор предложения по строковому ключу, шаги подтверждения и страховки, покупка с
 * премией и без, отрицательный баланс после премии без правок вёрстки, месячный отчёт
 * поверх окна и единая очередь сообщений.
 */
class MarketLiveGuiTest {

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
    fun `live f2 opens market over real snapshot and f1 f4 f2 stay exclusive`() =
        runDesktopComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val ticker = MarketLiveTicker()
                val root = liveRoot(ticker, scope)
                val party = startLiveParty(root)
                val start = party.state.value
                val carKey = assertNotNull(start.estate.car.key)
                val houseKey = assertNotNull(start.estate.house.key)

                setContent { CommersantApp(root) }

                onNodeWithTag(MARKET_ENTRY_BUTTON_TAG).assertIsDisplayed().assertIsEnabled()
                onRoot().performKeyInput { pressKey(Key.F2) }

                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(MARKET_TITLE_TAG).assertTextEquals(MarketMessages.TITLE)
                onNodeWithTag(MARKET_HINT_TAG).assertTextEquals(MarketMessages.HINT)
                onNodeWithTag(MARKET_MENU_TAG).assertTextEquals(MarketMessages.MENU)
                onNodeWithTag(marketSectionCurrentNameTag(LevelAsset.CAR))
                    .assertTextEquals(AssetNames.displayName(carKey))
                onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.CAR))
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(start.estate.car.value))
                onNodeWithTag(marketSectionCurrentNameTag(LevelAsset.HOUSE))
                    .assertTextEquals(AssetNames.displayName(houseKey))
                onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.HOUSE))
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(start.estate.house.value))
                onNodeWithTag(marketSectionInsuranceTag(LevelAsset.CAR))
                    .assertTextEquals(MarketMessages.INSURANCE_UNINSURED)
                onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                    .assertTextEquals(MarketMessages.INSURANCE_UNINSURED)
                start.assetOffers.cars.forEach { offer ->
                    onNodeWithTag(marketOfferRowTag(LevelAsset.CAR, offer.key)).assertExists()
                    onNodeWithTag(marketOfferNameTag(LevelAsset.CAR, offer.key), useUnmergedTree = true)
                        .assertTextEquals(AssetNames.displayName(offer.key))
                    onNodeWithTag(marketOfferPriceTag(LevelAsset.CAR, offer.key), useUnmergedTree = true)
                        .assertTextEquals(PartyMoneyFormat.formatGrobels(offer.price))
                    if (offer.brokenModel) {
                        onNodeWithTag(marketOfferBrokenTag(LevelAsset.CAR, offer.key), useUnmergedTree = true)
                            .assertTextEquals(MarketMessages.BROKEN_CAR)
                    } else {
                        onAllNodesWithTag(
                            marketOfferBrokenTag(LevelAsset.CAR, offer.key),
                            useUnmergedTree = true,
                        ).assertCountEquals(0)
                    }
                }
                start.assetOffers.houses.forEach { offer ->
                    onNodeWithTag(marketOfferRowTag(LevelAsset.HOUSE, offer.key)).assertExists()
                    onNodeWithTag(marketOfferNameTag(LevelAsset.HOUSE, offer.key), useUnmergedTree = true)
                        .assertTextEquals(AssetNames.displayName(offer.key))
                    onNodeWithTag(marketOfferPriceTag(LevelAsset.HOUSE, offer.key), useUnmergedTree = true)
                        .assertTextEquals(PartyMoneyFormat.formatGrobels(offer.price))
                    onAllNodesWithTag(
                        marketOfferBrokenTag(LevelAsset.HOUSE, offer.key),
                        useUnmergedTree = true,
                    ).assertCountEquals(0)
                }
                onAllNodesWithText("—").assertCountEquals(0)
                listOf("Уровень:", "Целевой уровень:", "Текущий уровень:").forEach { label ->
                    onAllNodesWithText(label).assertCountEquals(0)
                }
                assertSame(start, party.state.value, "opening the window must not change the snapshot")
                assertEquals(listOf(MarketLiveTickerCall.PAUSE), ticker.calls)

                // Открытое окно рынка не пускает банк, имущество, биржу и Секретаря.
                onRoot().performKeyInput { pressKey(Key.F1) }
                onAllNodesWithTag(BANK_PANEL_OVERLAY_TAG).assertCountEquals(0)
                onRoot().performKeyInput { pressKey(Key.F4) }
                onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)
                onRoot().performKeyInput { pressKey(Key.F3) }
                onAllNodesWithTag(EXCHANGE_PANEL_OVERLAY_TAG).assertCountEquals(0)
                onRoot().performKeyInput { pressKey(Key.F9) }
                onAllNodesWithTag(SECRETARY_PANEL_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                assertEquals(listOf(MarketLiveTickerCall.PAUSE), ticker.calls)

                // Esc на разделах закрывает окно и возобновляет время.
                onRoot().performKeyInput { pressKey(Key.Escape) }
                onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
                assertEquals(
                    listOf(MarketLiveTickerCall.PAUSE, MarketLiveTickerCall.RESUME),
                    ticker.calls,
                )
                assertSame(start, party.state.value)

                // F4 открывает имущество; F2 при нём не открывает рынок.
                onRoot().performKeyInput { pressKey(Key.F4) }
                onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
                onRoot().performKeyInput { pressKey(Key.F2) }
                onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(ESTATE_PANEL_OVERLAY_TAG).assertExists()
                onRoot().performKeyInput { pressKey(Key.Escape) }
                onAllNodesWithTag(ESTATE_PANEL_OVERLAY_TAG).assertCountEquals(0)

                // F1 открывает банк; F2 при нём не открывает рынок.
                onRoot().performKeyInput { pressKey(Key.F1) }
                onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
                onRoot().performKeyInput { pressKey(Key.F2) }
                onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(BANK_PANEL_OVERLAY_TAG).assertExists()
                onRoot().performKeyInput { pressKey(Key.Escape) }
                onAllNodesWithTag(BANK_PANEL_OVERLAY_TAG).assertCountEquals(0)

                assertEquals(
                    listOf(
                        MarketLiveTickerCall.PAUSE,
                        MarketLiveTickerCall.RESUME,
                        MarketLiveTickerCall.PAUSE,
                        MarketLiveTickerCall.RESUME,
                        MarketLiveTickerCall.PAUSE,
                        MarketLiveTickerCall.RESUME,
                    ),
                    ticker.calls,
                )
                assertSame(start, party.state.value, "exclusive and no-op intents must not change the snapshot")
            } finally {
                scope.cancel()
            }
        }

    @Test
    fun `live market steps complete insured and uninsured purchases through gui`() =
        runDesktopComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val ticker = MarketLiveTicker()
                val root = liveRoot(ticker, scope)
                val party = startLiveParty(root)
                val start = party.state.value
                val targetOffer = affordableCarOffer(start)
                val targetKey = targetOffer.key
                val targetName = AssetNames.displayName(targetKey)
                val targetPrice = targetOffer.price
                val currentKey = assertNotNull(start.estate.car.key)
                val currentName = AssetNames.displayName(currentKey)

                setContent { CommersantApp(root) }

                onRoot().performKeyInput { pressKey(Key.F2) }
                onNodeWithTag(marketOfferRowTag(LevelAsset.CAR, targetKey))
                    .assertIsEnabled()
                    .performClick()

                onNodeWithTag(MARKET_CONFIRMATION_STEP_TAG).assertExists()
                onAllNodesWithTag(MARKET_INSURANCE_STEP_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_CONFIRMATION_ASSET_TAG).assertTextEquals(StatusPanel.CAR)
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_NAME_TAG)
                    .assertTextEquals(targetName)
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_PRICE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(targetPrice))
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_KEY_TAG)
                    .assertTextEquals(targetKey)
                onNodeWithTag(MARKET_CONFIRMATION_CURRENT_NAME_TAG)
                    .assertTextEquals(currentName)
                onNodeWithTag(MARKET_CONFIRMATION_CURRENT_VALUE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(start.estate.car.value))
                assertSame(start, party.state.value, "confirmation step must not change the snapshot")

                onNodeWithTag(MARKET_CONFIRM_BUTTON_TAG).performClick()

                onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
                onAllNodesWithTag(MARKET_CONFIRMATION_STEP_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_INSURANCE_TITLE_TAG)
                    .assertTextEquals(MarketMessages.INSURANCE_TITLE)
                onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                    .assertTextEquals("Вы не хотели бы застраховать машину [1- да]")
                onNodeWithTag(MARKET_INSURANCE_ASSET_TAG).assertTextEquals(StatusPanel.CAR)
                onNodeWithTag(MARKET_INSURANCE_TARGET_NAME_TAG).assertTextEquals(targetName)
                onNodeWithTag(MARKET_INSURANCE_TARGET_PRICE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(targetPrice))
                onNodeWithTag(MARKET_INSURANCE_TARGET_KEY_TAG).assertTextEquals(targetKey)
                assertSame(start, party.state.value, "insurance step must not change the snapshot")

                // «1» отвечает «да» и передаёт движку одну операцию со страховкой.
                onRoot().performKeyInput { pressKey(Key.One) }

                val afterInsured = party.state.value
                assertEquals(targetKey, afterInsured.estate.car.key)
                assertEquals(targetPrice, afterInsured.estate.car.value)
                assertTrue(afterInsured.estate.car.insurance.insured)
                assertTrue(afterInsured.estate.car.insurance.coveragePercent in 80..104)
                assertTrue(afterInsured.player.balance < start.player.balance)
                val insuredIntent = EstateTradeIntent.BuyLevelAsset(
                    key = targetKey,
                    insurance = true,
                )
                val insuredMessage = MarketOperationMessages.accepted(insuredIntent, afterInsured)
                assertFalse(insuredMessage.line.contains("преми", ignoreCase = true))
                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onAllNodesWithText(insuredMessage.line).assertCountEquals(1)

                // Enter подтверждает сообщение, а не шаг окна; окно остаётся открытым.
                onRoot().performKeyInput { pressKey(Key.Enter) }

                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onAllNodesWithTag(MARKET_INSURANCE_STEP_TAG).assertCountEquals(0)
                onAllNodesWithTag(MARKET_CONFIRMATION_STEP_TAG).assertCountEquals(0)
                onNodeWithTag(marketSectionCurrentNameTag(LevelAsset.CAR))
                    .assertTextEquals(targetName)
                onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.CAR))
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(targetPrice))
                onNodeWithTag(marketSectionInsuranceTag(LevelAsset.CAR))
                    .assertTextEquals(MarketMessages.INSURANCE_INSURED)
                onNodeWithTag(marketSectionInsuranceTag(LevelAsset.CAR))
                    .assertTextEquals("Застрахован")

                // Покупка того же предложения без страховки через кнопки: премия не списывается.
                val beforeUninsured = party.state.value
                onNodeWithTag(marketOfferRowTag(LevelAsset.CAR, targetKey))
                    .assertIsEnabled()
                    .performClick()
                onNodeWithTag(MARKET_CONFIRMATION_STEP_TAG).assertExists()
                onNodeWithTag(MARKET_CONFIRM_BUTTON_TAG).performClick()
                onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
                onNodeWithTag(MARKET_INSURANCE_NO_BUTTON_TAG).performClick()

                val afterUninsured = party.state.value
                assertEquals(targetKey, afterUninsured.estate.car.key)
                assertEquals(beforeUninsured.estate.car.value, afterUninsured.estate.car.value)
                assertFalse(afterUninsured.estate.car.insurance.insured)
                assertEquals(
                    beforeUninsured.player.balance,
                    afterUninsured.player.balance,
                    "refusing insurance on a same-offer purchase must not charge a premium",
                )
                val uninsuredIntent = EstateTradeIntent.BuyLevelAsset(
                    key = targetKey,
                    insurance = false,
                )
                val uninsuredMessage = MarketOperationMessages.accepted(uninsuredIntent, afterUninsured)
                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                onAllNodesWithText(uninsuredMessage.line).assertCountEquals(1)
                onRoot().performKeyInput { pressKey(Key.Enter) }
                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()

                onRoot().performKeyInput { pressKey(Key.Escape) }
                onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
                assertEquals(
                    listOf(MarketLiveTickerCall.PAUSE, MarketLiveTickerCall.RESUME),
                    ticker.calls,
                )
            } finally {
                scope.cancel()
            }
        }

    @Test
    fun `live insured house purchase drives negative balance and main screen renders it as is`() =
        runDesktopComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val ticker = MarketLiveTicker()
                val root = liveRoot(ticker, scope)
                val party = startLiveParty(root)
                val start = party.state.value
                // Живой банковский вклад оставляет на балансе 1 гробль перед покупкой
                // со страховкой; вклад — целая сумма (гейт целости панели банка).
                val depositAmount = MoneyMath.normalize(start.player.balance - MoneyMath.of(1))
                assertTrue(depositAmount.signum() > 0)

                // Живой банковский вклад оставляет на балансе 0.01 перед покупкой со страховкой.
                party.openBankPanel()
                party.selectBankOperation(BankOperationKind.DEPOSIT)
                party.updateBankAmount(depositAmount.toPlainString())
                party.updateBankTerm(3)
                party.confirmBankOperation()
                assertNotNull(party.message.value)
                party.confirmCurrentMessage()
                party.closeBankPanel()
                val before = party.state.value
                assertEquals(MoneyMath.of(1), before.player.balance)
                val setupCalls = ticker.calls.toList()
                val houseKey = assertNotNull(before.estate.house.key)
                val houseOffer = assertNotNull(
                    before.assetOffers.houses.firstOrNull { offer -> offer.key == houseKey },
                )
                val housePrice = houseOffer.price
                assertTrue(housePrice.signum() > 0)

                setContent { CommersantApp(root) }

                onRoot().performKeyInput { pressKey(Key.F2) }
                onNodeWithTag(marketOfferRowTag(LevelAsset.HOUSE, houseKey))
                    .assertIsEnabled()
                    .performClick()
                onNodeWithTag(MARKET_CONFIRMATION_STEP_TAG).assertExists()
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_NAME_TAG)
                    .assertTextEquals(AssetNames.displayName(houseKey))
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_PRICE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(housePrice))
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_KEY_TAG).assertTextEquals(houseKey)
                onNodeWithTag(MARKET_CONFIRM_BUTTON_TAG).performClick()
                onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
                onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                    .assertTextEquals("Вы не хотели бы застраховать дом [1- да]")
                onNodeWithTag(MARKET_INSURANCE_YES_BUTTON_TAG).performClick()

                val after = party.state.value
                assertEquals(houseKey, after.estate.house.key)
                assertEquals(housePrice, after.estate.house.value)
                assertTrue(after.estate.house.insurance.insured)
                assertTrue(
                    after.player.balance < BigDecimal.ZERO,
                    "premium is charged without a funds check; negative balance is allowed",
                )
                val balanceText = PartyMoneyFormat.formatGrobels(after.player.balance)
                assertTrue(balanceText.startsWith("-"), "expected negative balance text, was $balanceText")
                val messageLine = "Куплено: ${AssetNames.displayName(houseKey)}, со страховкой"
                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                onAllNodesWithText(messageLine).assertCountEquals(1)
                onAllNodesWithText(balanceText).assertCountEquals(1)

                onRoot().performKeyInput { pressKey(Key.Enter) }
                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onAllNodesWithText(balanceText).assertCountEquals(1)
                onNodeWithTag(marketSectionCurrentNameTag(LevelAsset.HOUSE))
                    .assertTextEquals(AssetNames.displayName(houseKey))
                onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.HOUSE))
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(housePrice))
                onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                    .assertTextEquals(MarketMessages.INSURANCE_INSURED)
                onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                    .assertTextEquals("Застрахован")

                onRoot().performKeyInput { pressKey(Key.Escape) }
                onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
                onAllNodesWithText(balanceText).assertCountEquals(1)
                onRoot().performKeyInput { pressKey(Key.F2) }
                onNodeWithTag(marketSectionInsuranceTag(LevelAsset.HOUSE))
                    .assertTextEquals(MarketMessages.INSURANCE_INSURED)
                onRoot().performKeyInput { pressKey(Key.Escape) }
                onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
                assertEquals(
                    setupCalls + listOf(
                        MarketLiveTickerCall.PAUSE,
                        MarketLiveTickerCall.RESUME,
                        MarketLiveTickerCall.PAUSE,
                        MarketLiveTickerCall.RESUME,
                    ),
                    ticker.calls,
                )
            } finally {
                scope.cancel()
            }
        }

    @Test
    fun `live gui house purchase passes selected target offer not current offer`() =
        runDesktopComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val ticker = MarketLiveTicker()
                val root = liveRoot(ticker, scope)
                val party = startLiveParty(root)
                val start = party.state.value
                val currentKey = assertNotNull(start.estate.house.key)
                val currentValue = start.estate.house.value
                val targetOffer = start.assetOffers.houses.first { offer ->
                    offer.key != currentKey &&
                        MoneyMath.normalize(start.player.balance + currentValue) > offer.price
                }
                val targetKey = targetOffer.key
                val targetPrice = targetOffer.price
                assertTrue(targetKey != currentKey)
                assertTrue(targetPrice.signum() > 0)

                setContent { CommersantApp(root) }

                onRoot().performKeyInput { pressKey(Key.F2) }
                onNodeWithTag(marketOfferRowTag(LevelAsset.HOUSE, targetKey))
                    .assertIsEnabled()
                    .performClick()

                onNodeWithTag(MARKET_CONFIRMATION_STEP_TAG).assertExists()
                onNodeWithTag(MARKET_CONFIRMATION_ASSET_TAG).assertTextEquals(StatusPanel.HOUSE)
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_NAME_TAG)
                    .assertTextEquals(AssetNames.displayName(targetKey))
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_PRICE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(targetPrice))
                onNodeWithTag(MARKET_CONFIRMATION_TARGET_KEY_TAG)
                    .assertTextEquals(targetKey)
                onNodeWithTag(MARKET_CONFIRMATION_CURRENT_NAME_TAG)
                    .assertTextEquals(AssetNames.displayName(currentKey))
                onNodeWithTag(MARKET_CONFIRMATION_CURRENT_VALUE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(currentValue))

                onNodeWithTag(MARKET_CONFIRM_BUTTON_TAG).performClick()

                onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
                onNodeWithTag(MARKET_INSURANCE_ASSET_TAG).assertTextEquals(StatusPanel.HOUSE)
                onNodeWithTag(MARKET_INSURANCE_TARGET_NAME_TAG)
                    .assertTextEquals(AssetNames.displayName(targetKey))
                onNodeWithTag(MARKET_INSURANCE_TARGET_PRICE_TAG)
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(targetPrice))
                onNodeWithTag(MARKET_INSURANCE_TARGET_KEY_TAG)
                    .assertTextEquals(targetKey)
                onNodeWithTag(MARKET_INSURANCE_NO_BUTTON_TAG).performClick()

                val after = party.state.value
                assertEquals(targetKey, after.estate.house.key)
                assertEquals(targetPrice, after.estate.house.value)
                assertEquals(
                    MoneyMath.normalize(start.player.balance + currentValue - targetPrice),
                    after.player.balance,
                )
                assertFalse(after.estate.house.insurance.insured)
                val messageLine = "Куплено: ${AssetNames.displayName(targetKey)}, без страховки"
                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                onAllNodesWithText(messageLine).assertCountEquals(1)
                onRoot().performKeyInput { pressKey(Key.Enter) }
                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(marketSectionCurrentNameTag(LevelAsset.HOUSE))
                    .assertTextEquals(AssetNames.displayName(targetKey))
                onNodeWithTag(marketSectionCurrentValueTag(LevelAsset.HOUSE))
                    .assertTextEquals(PartyMoneyFormat.formatGrobels(targetPrice))
            } finally {
                scope.cancel()
            }
        }

    @Test
    fun `live month report stays above open market step and intercepts input before purchase`() =
        runDesktopComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val ticker = MarketLiveTicker()
                val root = liveRoot(ticker, scope)
                val party = startLiveParty(root)
                val start = party.state.value
                val targetKey = assertNotNull(start.estate.car.key)
                assertNotNull(start.assetOffers.cars.firstOrNull { offer -> offer.key == targetKey })

                setContent { CommersantApp(root) }

                onRoot().performKeyInput { pressKey(Key.F2) }
                onNodeWithTag(marketOfferRowTag(LevelAsset.CAR, targetKey))
                    .assertIsEnabled()
                    .performClick()
                onNodeWithTag(MARKET_CONFIRMATION_STEP_TAG).assertExists()
                onRoot().performKeyInput { pressKey(Key.Enter) }
                onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()

                runOnIdle {
                    repeat(JANUARY_DAYS) {
                        ticker.tick(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS)
                    }
                }

                val closed = party.state.value
                assertEquals(FEBRUARY_1, closed.date)
                assertTrue(closed.player.balance.signum() > 0)
                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                onNodeWithTag(PAYOUT_REPORT_FORM_TAG, useUnmergedTree = true).assertExists()
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
                assertEquals(
                    listOf(MarketLiveTickerCall.PAUSE),
                    ticker.calls,
                    "month report joins the open window hold without a second pause",
                )

                // Enter подтверждает месячный отчёт, а не страховочный шаг окна рынка.
                onRoot().performKeyInput { pressKey(Key.Enter) }

                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                assertNull(party.message.value)
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onNodeWithTag(MARKET_INSURANCE_STEP_TAG).assertExists()
                onNodeWithTag(MARKET_INSURANCE_QUESTION_TAG)
                    .assertTextEquals("Вы не хотели бы застраховать машину [1- да]")
                assertEquals(closed, party.state.value, "confirming the report must not call the market step")

                onRoot().performKeyInput { pressKey(Key.One) }

                val after = party.state.value
                assertEquals(targetKey, after.estate.car.key)
                assertTrue(after.estate.car.insurance.insured)
                val intent = EstateTradeIntent.BuyLevelAsset(
                    key = targetKey,
                    insurance = true,
                )
                val expectedMessage = MarketOperationMessages.accepted(intent, after)
                onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()
                onAllNodesWithText(expectedMessage.line).assertCountEquals(1)

                onRoot().performKeyInput { pressKey(Key.Enter) }
                onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
                onNodeWithTag(MARKET_PANEL_OVERLAY_TAG).assertExists()

                onRoot().performKeyInput { pressKey(Key.Escape) }
                onAllNodesWithTag(MARKET_PANEL_OVERLAY_TAG).assertCountEquals(0)
                assertEquals(
                    listOf(MarketLiveTickerCall.PAUSE, MarketLiveTickerCall.RESUME),
                    ticker.calls,
                )
            } finally {
                scope.cancel()
            }
        }

    private fun liveRoot(ticker: MarketLiveTicker, scope: CoroutineScope): RootComponent {
        val lifecycle = LifecycleRegistry(initialState = Lifecycle.State.RESUMED)
        return RootComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle),
            exitApplication = {},
            engineScope = scope,
            tickerFactory = { ticker },
            seed = SEED,
        )
    }

    private fun startLiveParty(root: RootComponent): PartyComponent {
        root.newParty()
        assertIs<RootChild.NameInput>(root.childStack.value.active.instance).component.onConfirm()
        return assertIs<RootChild.Party>(root.childStack.value.active.instance).component
    }

    /**
     * Доступное предложение авто для покупки: отличающееся от текущего актива,
     * дороже текущей стоимости и оплачиваемое с зачётом; иначе предложение текущего
     * актива из снимка.
     */
    private fun affordableCarOffer(session: GameSession): AssetOffer {
        val owned = session.estate.car
        val currentKey = assertNotNull(owned.key)
        val currentValue = owned.value
        val upgrade = session.assetOffers.cars
            .filter { offer ->
                offer.key != currentKey &&
                    offer.price > currentValue &&
                    MoneyMath.normalize(session.player.balance + currentValue) > offer.price
            }
            .minByOrNull { offer -> offer.price }
        return upgrade ?: session.assetOffers.cars.first { offer -> offer.key == currentKey }
    }

    private companion object {
        /** Единое зерно живого движка GUI-сценария. */
        const val SEED: Long = 42L

        /** Дней от 1 января до 1 февраля 2000 года. */
        const val JANUARY_DAYS: Int = 31

        val FEBRUARY_1: LocalDate = LocalDate.of(2000, 2, 1)
    }
}

private enum class MarketLiveTickerCall { PAUSE, RESUME }

/**
 * Живой тикер GUI-сценария: записывает intents паузы, публикует состояние паузы и
 * позволяет синхронно подать дельту дня.
 */
private class MarketLiveTicker : GameTicker {
    private val mutableDeltas = MutableSharedFlow<Long>(extraBufferCapacity = DELTA_BUFFER_CAPACITY)
    override val deltas: Flow<Long> = mutableDeltas

    private val mutablePaused = MutableStateFlow(false)
    override val paused: StateFlow<Boolean> = mutablePaused

    val calls: MutableList<MarketLiveTickerCall> = mutableListOf()

    override fun pause() {
        calls += MarketLiveTickerCall.PAUSE
        mutablePaused.value = true
    }

    override fun resume() {
        calls += MarketLiveTickerCall.RESUME
        mutablePaused.value = false
    }

    fun tick(deltaMillis: Long) {
        check(mutableDeltas.tryEmit(deltaMillis)) { "ticker delta buffer overflow" }
    }

    private companion object {
        const val DELTA_BUFFER_CAPACITY: Int = 128
    }
}
