package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.AssetOffers
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Применение покупки в окне рынка (`game/market-ui`, требования «Страховка в операции
 * покупки», «Сообщение результата покупки»; design `refactor-level-asset-vo` §«Общий UI:
 * рынок, имущество и сообщения по ключу»): страховочный шаг с каноническим вопросом без
 * суммы собирает признак страховки («1» = да / отказ), ровно один вызов
 * `engine.trade(BuyLevelAsset(key, insurance))`, результат — сообщение единой очереди,
 * успех закрывает шаги и оставляет окно, отказ закрывает шаги без изменения снимка.
 * Сценарии проверяются на фиксированном движке.
 */
class MarketPurchaseTest {

    // Страховочный шаг: канонические тексты без суммы и no-op до/вне страховочного шага.

    @Test
    fun `insurance step exposes canonical question without premium for both assets`() {
        withMarketComponent { component, _, trades, messages ->
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            assertNull(component.marketPanel.value?.insurance, "confirmation step has no insurance facts")

            component.confirmMarketStep()

            val car = assertNotNull(component.marketPanel.value?.insurance)
            assertEquals(LevelAsset.CAR, car.asset)
            assertEquals(OFFER_CAR_KEY, car.targetKey)
            assertEquals("Москвич-2141", car.targetName)
            assertEquals("3300", car.targetPrice)
            assertEquals(MarketMessages.INSURANCE_TITLE, car.title)
            assertEquals("Страховое агенство", car.title)
            assertEquals(MarketMessages.INSURANCE_CAR_QUESTION, car.question)
            assertEquals("Вы не хотели бы застраховать машину", car.question)
            assertFalse(car.question.any(Char::isDigit), "insurance question must not include a premium sum")
            assertEquals(MarketMessages.INSURANCE_ANSWER_SUFFIX, car.answerSuffix)
            assertEquals(" [1- да]", car.answerSuffix)
            assertEquals("Вы не хотели бы застраховать машину [1- да]", car.prompt)

            component.cancelMarketStep()
            assertNull(component.marketPanel.value?.insurance, "cancelling the step clears insurance facts")
            component.selectMarketOffer(OFFER_HOUSE_KEY)
            component.confirmMarketStep()

            val house = assertNotNull(component.marketPanel.value?.insurance)
            assertEquals(LevelAsset.HOUSE, house.asset)
            assertEquals(OFFER_HOUSE_KEY, house.targetKey)
            assertEquals("2-комнатный", house.targetName)
            assertEquals("6100", house.targetPrice)
            assertEquals("Вы не хотели бы застраховать дом", house.question)
            assertEquals("Вы не хотели бы застраховать дом [1- да]", house.prompt)
            assertEquals("Страховое агенство", house.title)
            assertTrue(trades.isEmpty(), "opening the insurance step must not call the engine")
            assertTrue(messages.isEmpty(), "opening the insurance step must not enqueue messages")
        }
    }

    @Test
    fun `insurance answer intents outside the insurance step are no-ops`() {
        withMarketComponent { component, engine, trades, messages ->
            component.answerMarketInsurance(insured = true)
            component.answerMarketInsurance(insured = false)
            assertNull(component.marketPanel.value)

            component.openMarketPanel()
            val snapshot = engine.state.value
            component.answerMarketInsurance(insured = true)
            component.answerMarketInsurance(insured = false)

            assertSame(snapshot, engine.state.value)
            assertEquals(MarketStep.Sections, component.marketPanel.value?.step)

            component.selectMarketOffer(OFFER_CAR_KEY)
            val confirmation = component.marketPanel.value
            component.answerMarketInsurance(insured = true)

            assertSame(confirmation, component.marketPanel.value, "answer must not act on confirmation")
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, OFFER_CAR_KEY, "3300"),
                component.marketPanel.value?.step,
            )
            assertSame(snapshot, engine.state.value)

            component.confirmMarketStep()
            assertEquals(
                MarketStep.Insurance(LevelAsset.CAR, OFFER_CAR_KEY, "3300"),
                component.marketPanel.value?.step,
            )
            component.cancelMarketStep()
            component.answerMarketInsurance(insured = false)

            assertEquals(MarketStep.Sections, component.marketPanel.value?.step)
            assertSame(snapshot, engine.state.value)
            assertTrue(trades.isEmpty(), "no answer outside the insurance step may call the engine")
            assertTrue(messages.isEmpty(), "no answer outside the insurance step may enqueue messages")
        }
    }

    // Сценарий «Согласие на страховку».

    @Test
    fun `accepting insurance calls engine once updates snapshot and enqueues success message`() {
        withMarketComponent { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            component.confirmMarketStep()
            val before = engine.state.value

            component.answerMarketInsurance(insured = true)

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(
                key = OFFER_CAR_KEY,
                insurance = true,
            )
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades, "exactly one trade call with insurance")
            val after = engine.state.value
            assertNotSame(before, after, "accepted purchase publishes a new snapshot")
            assertEquals(OFFER_CAR_KEY, after.estate.car.key)
            assertEquals(BigDecimal("3300.00"), after.estate.car.value)
            assertTrue(after.estate.car.insurance.insured, "insurance flag is set by the engine")
            assertTrue(
                after.player.balance < BigDecimal("49200.00"),
                "insurance premium is charged by the engine in addition to the trade-in purchase",
            )
            val panel = assertNotNull(component.marketPanel.value, "the window stays open after success")
            assertEquals(MarketStep.Sections, panel.step, "steps close after success")
            assertFalse(panel.hasOpenStep)
            assertNull(panel.insurance)
            assertNull(panel.confirmation)
            assertEquals(OFFER_CAR_KEY, panel.sections.car.currentKey)
            assertEquals("Москвич-2141", panel.sections.car.currentName)
            assertEquals("3300", panel.sections.car.currentValue)
            val message = messages.single()
            assertEquals(MarketOperationMessages.accepted(expectedIntent, after), message)
            assertNull(message.title)
            assertEquals("Куплено: Москвич-2141, со страховкой", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true), "success must not name the premium")
            assertFalse(message.line.contains("уровень", ignoreCase = true), "success must not name a numeric level")

            component.answerMarketInsurance(insured = true)

            assertEquals(1, trades.size, "repeated answer without an open insurance step calls nothing")
            assertEquals(1, messages.size)
            assertSame(after, engine.state.value)
        }
    }

    @Test
    fun `insured purchase allows negative balance after premium`() {
        withMarketComponent(balance = "900.00") { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            component.confirmMarketStep()
            val expectedIntent = EstateTradeIntent.BuyLevelAsset(
                key = OFFER_CAR_KEY,
                insurance = true,
            )

            component.answerMarketInsurance(insured = true)

            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades)
            val after = engine.state.value
            assertEquals(OFFER_CAR_KEY, after.estate.car.key)
            assertTrue(after.estate.car.insurance.insured)
            assertTrue(
                after.player.balance < BigDecimal.ZERO,
                "premium is charged without a funds check; negative balance is allowed",
            )
            val message = messages.single()
            assertEquals(MarketOperationMessages.accepted(expectedIntent, after), message)
            assertEquals("Куплено: Москвич-2141, со страховкой", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true))
            assertEquals(MarketStep.Sections, assertNotNull(component.marketPanel.value).step)
        }
    }

    // Сценарий «Отказ от страховки».

    @Test
    fun `refusing insurance calls engine once without insurance and does not charge premium`() {
        withMarketComponent { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            component.confirmMarketStep()

            component.answerMarketInsurance(insured = false)

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(
                key = OFFER_CAR_KEY,
                insurance = false,
            )
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades, "exactly one trade call without insurance")
            val after = engine.state.value
            assertEquals(BigDecimal("49200.00"), after.player.balance, "refusing insurance must not charge a premium")
            assertEquals(OFFER_CAR_KEY, after.estate.car.key)
            assertEquals(BigDecimal("3300.00"), after.estate.car.value)
            assertFalse(after.estate.car.insurance.insured)
            val panel = assertNotNull(component.marketPanel.value, "the window stays open after success")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            val message = messages.single()
            assertNull(message.title)
            assertEquals("Куплено: Москвич-2141, без страховки", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true))
        }
    }

    @Test
    fun `Enter on insurance step confirms refusal and calls trade once without insurance`() {
        withMarketComponent { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            component.confirmMarketStep()
            assertEquals(
                MarketStep.Insurance(LevelAsset.CAR, OFFER_CAR_KEY, "3300"),
                component.marketPanel.value?.step,
            )

            component.confirmMarketStep()

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(
                key = OFFER_CAR_KEY,
                insurance = false,
            )
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades)
            val after = engine.state.value
            assertEquals(BigDecimal("49200.00"), after.player.balance)
            assertFalse(after.estate.car.insurance.insured)
            assertEquals(MarketStep.Sections, assertNotNull(component.marketPanel.value).step)
            assertEquals("Куплено: Москвич-2141, без страховки", messages.single().line)
        }
    }

    @Test
    fun `house purchase passes selected offer key and engine price not current asset`() {
        withMarketComponent { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_HOUSE_KEY)

            val confirmation = assertNotNull(component.marketPanel.value?.confirmation)
            assertEquals(LevelAsset.HOUSE, confirmation.asset)
            assertEquals(OFFER_HOUSE_KEY, confirmation.targetKey)
            assertEquals("2-комнатный", confirmation.targetName)
            assertEquals("6100", confirmation.targetPrice)
            assertEquals(FIXTURE_HOUSE_KEY, confirmation.currentKey)
            assertEquals("3-комнатный", confirmation.currentName)
            assertEquals("8000", confirmation.currentValue)

            component.confirmMarketStep()
            val insurance = assertNotNull(component.marketPanel.value?.insurance)
            assertEquals(LevelAsset.HOUSE, insurance.asset)
            assertEquals(OFFER_HOUSE_KEY, insurance.targetKey)
            assertEquals("2-комнатный", insurance.targetName)
            assertEquals("6100", insurance.targetPrice)

            component.answerMarketInsurance(insured = false)

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(
                key = OFFER_HOUSE_KEY,
                insurance = false,
            )
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades)
            val after = engine.state.value
            assertEquals(OFFER_HOUSE_KEY, after.estate.house.key)
            assertEquals(BigDecimal("6100.00"), after.estate.house.value)
            assertEquals(BigDecimal("51900.00"), after.player.balance)
            assertFalse(after.estate.house.insurance.insured)
            val message = messages.single()
            assertNull(message.title)
            assertEquals("Куплено: 2-комнатный, без страховки", message.line)
            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step)
            assertEquals(OFFER_HOUSE_KEY, panel.sections.house.currentKey)
            assertEquals("2-комнатный", panel.sections.house.currentName)
            assertEquals("6100", panel.sections.house.currentValue)
        }
    }

    // Сценарий «Отказ покупки на страховочном шаге» и «Отказ недостатка средств».

    @Test
    fun `rejected purchase on insurance step closes steps keeps snapshot and shows sorry without second line`() {
        withMarketComponent(balance = "10.00") { component, engine, trades, messages ->
            component.openMarketPanel()
            // 10 + 2500 <= 3300: UI не предугадывает отказ по средствам, шаг открывается.
            component.selectMarketOffer(OFFER_CAR_KEY)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, OFFER_CAR_KEY, "3300"),
                component.marketPanel.value?.step,
            )
            component.confirmMarketStep()
            val before = engine.state.value

            component.answerMarketInsurance(insured = true)

            assertEquals(
                listOf<EstateTradeIntent>(
                    EstateTradeIntent.BuyLevelAsset(key = OFFER_CAR_KEY, insurance = true),
                ),
                trades,
            )
            assertSame(before, engine.state.value, "engine rejection must keep the snapshot unchanged")
            val panel = assertNotNull(component.marketPanel.value, "the window stays open after rejection")
            assertEquals(MarketStep.Sections, panel.step, "rejection closes the steps")
            assertFalse(panel.hasOpenStep)
            assertEquals(FIXTURE_CAR_KEY, panel.sections.car.currentKey, "snapshot facts stay input facts")
            assertEquals("Москвич-412 ", panel.sections.car.currentName)
            assertEquals("2500", panel.sections.car.currentValue)
            val message = messages.single()
            assertEquals(
                MarketOperationMessages.rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS),
                message,
            )
            assertEquals("Простите", message.title)
            assertEquals("", message.line, "insufficient funds refusal has no second line")
        }
    }

    // Сценарий «Отказ сломанной модели».

    @Test
    fun `broken car model rejection shows mechanic title and broken car line without changing snapshot`() {
        withMarketComponent(brokenCarKey = OFFER_CAR_KEY) { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, OFFER_CAR_KEY, "3300"),
                component.marketPanel.value?.step,
                "broken car offer remains selectable; the engine keeps authority",
            )
            component.confirmMarketStep()
            val before = engine.state.value

            component.answerMarketInsurance(insured = false)

            assertEquals(
                listOf<EstateTradeIntent>(
                    EstateTradeIntent.BuyLevelAsset(key = OFFER_CAR_KEY, insurance = false),
                ),
                trades,
            )
            assertSame(before, engine.state.value, "engine rejection must keep the snapshot unchanged")
            val panel = assertNotNull(component.marketPanel.value, "the window stays open after rejection")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            val message = messages.single()
            assertEquals(
                MarketOperationMessages.rejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL),
                message,
            )
            assertEquals("Механик", message.title)
            assertEquals("Эта машина сломана!", message.line)
        }
    }

    // Сценарий «Успешная покупка со страховкой» и отказы через координацию партии.

    @Test
    fun `party insured purchase enqueues success message keeps window open and unified hold`() {
        partyHarness().use { harness ->
            val component = harness.component
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            component.confirmMarketStep()
            val before = component.state.value

            component.answerMarketInsurance(insured = true)

            val after = component.state.value
            assertNotSame(before, after)
            assertEquals(OFFER_CAR_KEY, after.estate.car.key)
            assertTrue(after.estate.car.insurance.insured)
            assertTrue(after.player.balance < BigDecimal("49200.00"))
            val panel = assertNotNull(component.marketPanel.value, "the window stays open")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            assertEquals(OFFER_CAR_KEY, panel.sections.car.currentKey)
            assertEquals("Москвич-2141", panel.sections.car.currentName)
            assertEquals("3300", panel.sections.car.currentValue)
            val message = assertNotNull(component.message.value, "the result joins the unified queue")
            assertNull(message.title)
            assertEquals("Куплено: Москвич-2141, со страховкой", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true))
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
            assertTrue(component.paused.value)

            component.confirmCurrentMessage()

            assertNull(component.message.value)
            assertNotNull(component.marketPanel.value, "the window stays open after the message")
            assertTrue(component.paused.value, "the open window keeps the hold interval")
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.closeMarketPanel()

            assertNull(component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `party insufficient funds rejection keeps snapshot window and shows sorry in unified queue`() {
        partyHarness(balance = "10.00").use { harness ->
            val component = harness.component
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            component.confirmMarketStep()
            val before = component.state.value

            component.answerMarketInsurance(insured = false)

            assertSame(before, component.state.value)
            val panel = assertNotNull(component.marketPanel.value, "the window stays open")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            val message = assertNotNull(component.message.value)
            assertEquals("Простите", message.title)
            assertEquals("", message.line)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
            assertTrue(component.paused.value)

            component.confirmCurrentMessage()

            assertNull(component.message.value)
            assertNotNull(component.marketPanel.value)
            assertTrue(component.paused.value)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.closeMarketPanel()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `party broken car rejection keeps snapshot and shows mechanic message`() {
        partyHarness(brokenCarKey = OFFER_CAR_KEY).use { harness ->
            val component = harness.component
            component.openMarketPanel()
            component.selectMarketOffer(OFFER_CAR_KEY)
            component.confirmMarketStep()
            val before = component.state.value

            component.answerMarketInsurance(insured = true)

            assertSame(before, component.state.value)
            val panel = assertNotNull(component.marketPanel.value, "the window stays open")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            val message = assertNotNull(component.message.value)
            assertEquals("Механик", message.title)
            assertEquals("Эта машина сломана!", message.line)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
            assertTrue(component.paused.value)
        }
    }

    // Фикстуры фиксированного движка и компонента.

    /**
     * Фикстура рынка на фиксированном движке: авто игрока — `car.moskvich-412` стоимостью
     * 2500, дом — `property.03` стоимостью 8000; предложения снимка — `car.moskvich-2141`
     * за 3300 и `property.02` за 6100; баланс задаётся кейсом. Сломанная модель авто
     * задаётся ключом предложения [brokenCarKey].
     */
    private fun fixedMarketSession(
        balance: String,
        brokenCarKey: String?,
    ): GameSession {
        val base = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        )
        val world = base.world.withPriceRevision(
            landPrice = BigDecimal("250.00"),
            oilPrice = BigDecimal("30.00"),
        )
        return base.copy(
            player = base.player.copy(balance = BigDecimal(balance)),
            estate = base.estate.copy(
                car = OwnedAsset(
                    key = FIXTURE_CAR_KEY,
                    value = BigDecimal("2500.00"),
                    insurance = AssetInsurance(insured = false, coveragePercent = 80),
                ),
                house = OwnedAsset(
                    key = FIXTURE_HOUSE_KEY,
                    value = BigDecimal("8000.00"),
                    insurance = AssetInsurance(insured = false, coveragePercent = 70),
                ),
                oil = 200.0,
                land = 75.0,
            ),
            world = world,
            assetOffers = AssetOffers(
                cars = listOf(
                    AssetOffer(
                        key = OFFER_CAR_KEY,
                        price = BigDecimal("3300.00"),
                        brokenModel = brokenCarKey == OFFER_CAR_KEY,
                    ),
                ),
                houses = listOf(
                    AssetOffer(key = OFFER_HOUSE_KEY, price = BigDecimal("6100.00")),
                ),
            ),
        )
    }

    private fun marketEngine(
        scope: CoroutineScope,
        balance: String = "50000.00",
        brokenCarKey: String? = null,
    ): GameEngine =
        GameEngine(
            scope = scope,
            session = fixedMarketSession(balance = balance, brokenCarKey = brokenCarKey),
            random = SeededRandomSource(seed = 42),
            ticker = PartyTestTicker(),
        )

    private fun partyHarness(
        balance: String = "50000.00",
        brokenCarKey: String? = null,
    ): PartyTestHarness =
        PartyTestHarness(
            engineFactory = { scope -> marketEngine(scope, balance, brokenCarKey) },
        )

    /**
     * Кейс владеет scope, движком на фиксированной фикстуре и записывает интенты,
     * переданные компонентом в движок, и сообщения в единую очередь.
     */
    private fun withMarketComponent(
        balance: String = "50000.00",
        brokenCarKey: String? = null,
        block: (
            MarketPanelComponent,
            GameEngine,
            MutableList<EstateTradeIntent>,
            MutableList<PartyMessage>,
        ) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val engine = marketEngine(scope, balance, brokenCarKey)
            val trades = mutableListOf<EstateTradeIntent>()
            val messages = mutableListOf<PartyMessage>()
            val component = MarketPanelComponent(
                snapshot = engine.state,
                scope = scope,
                trade = { intent ->
                    trades += intent
                    engine.trade(intent)
                },
                enqueue = { enqueued -> messages += enqueued },
            )
            block(component, engine, trades, messages)
        } finally {
            scope.cancel()
        }
    }
}

private const val FIXTURE_CAR_KEY = "car.moskvich-412"
private const val FIXTURE_HOUSE_KEY = "property.03"
private const val OFFER_CAR_KEY = "car.moskvich-2141"
private const val OFFER_HOUSE_KEY = "property.02"
