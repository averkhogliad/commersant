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
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.World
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
 * покупки», «Сообщение результата покупки»; design `add-market-purchase-ui` §«Шаг-машина
 * покупки и страховки», §«Маппинг причин отказа»): страховочный шаг с каноническим
 * вопросом без суммы собирает признак страховки («1» = да / отказ), ровно один вызов
 * `engine.trade(BuyLevelAsset(asset, targetLevel, insurance))`, результат — сообщение
 * единой очереди, успех закрывает шаги и оставляет окно, отказ закрывает шаги без
 * изменения снимка. Сценарии проверяются на фиксированном движке.
 */
class MarketPurchaseTest {

    // Страховочный шаг: канонические тексты без суммы и no-op до/вне страховочного шага.

    @Test
    fun `insurance step exposes canonical question without premium for both assets`() {
        withMarketComponent { component, _, trades, messages ->
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
            assertNull(component.marketPanel.value?.insurance, "confirmation step has no insurance facts")

            component.confirmMarketStep()

            val car = assertNotNull(component.marketPanel.value?.insurance)
            assertEquals(LevelAsset.CAR, car.asset)
            assertEquals(3, car.targetLevel)
            assertEquals("3", car.targetLevelLabel)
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
            component.selectMarketLevel(LevelAsset.HOUSE, 2)
            component.confirmMarketStep()

            val house = assertNotNull(component.marketPanel.value?.insurance)
            assertEquals(LevelAsset.HOUSE, house.asset)
            assertEquals(2, house.targetLevel)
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

            component.selectMarketLevel(LevelAsset.CAR, 3)
            val confirmation = component.marketPanel.value
            component.answerMarketInsurance(insured = true)

            assertSame(confirmation, component.marketPanel.value, "answer must not act on confirmation")
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, 3), component.marketPanel.value?.step)
            assertSame(snapshot, engine.state.value)

            component.confirmMarketStep()
            assertEquals(MarketStep.Insurance(LevelAsset.CAR, 3), component.marketPanel.value?.step)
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
            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            val before = engine.state.value

            component.answerMarketInsurance(insured = true)

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(
                asset = LevelAsset.CAR,
                targetLevel = 3,
                insurance = true,
            )
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades, "exactly one trade call with insurance")
            val after = engine.state.value
            assertNotSame(before, after, "accepted purchase publishes a new snapshot")
            assertEquals(3, after.estate.carLevel)
            assertEquals(BigDecimal("3300.00"), after.estate.carValue)
            assertTrue(after.estate.carInsurance.insured, "insurance flag is set by the engine")
            assertTrue(
                after.player.balance < BigDecimal("49200.00"),
                "insurance premium is charged by the engine in addition to the trade-in purchase",
            )
            val panel = assertNotNull(component.marketPanel.value, "the window stays open after success")
            assertEquals(MarketStep.Sections, panel.step, "steps close after success")
            assertFalse(panel.hasOpenStep)
            assertNull(panel.insurance)
            assertNull(panel.confirmation)
            assertEquals(3, panel.sections.car.currentLevel)
            assertEquals("3300", panel.sections.car.currentValue)
            val message = messages.single()
            assertEquals(MarketOperationMessages.accepted(expectedIntent, after), message)
            assertNull(message.title)
            assertEquals("Куплено: Машина, уровень 3, со страховкой", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true), "success must not name the premium")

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
            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            val expectedIntent = EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, 3, insurance = true)

            component.answerMarketInsurance(insured = true)

            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades)
            val after = engine.state.value
            assertEquals(3, after.estate.carLevel)
            assertTrue(after.estate.carInsurance.insured)
            assertTrue(
                after.player.balance < BigDecimal.ZERO,
                "premium is charged without a funds check; negative balance is allowed",
            )
            val message = messages.single()
            assertEquals(MarketOperationMessages.accepted(expectedIntent, after), message)
            assertEquals("Куплено: Машина, уровень 3, со страховкой", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true))
            assertEquals(MarketStep.Sections, assertNotNull(component.marketPanel.value).step)
        }
    }

    // Сценарий «Отказ от страховки».

    @Test
    fun `refusing insurance calls engine once without insurance and does not charge premium`() {
        withMarketComponent { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()

            component.answerMarketInsurance(insured = false)

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, 3, insurance = false)
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades, "exactly one trade call without insurance")
            val after = engine.state.value
            assertEquals(BigDecimal("49200.00"), after.player.balance, "refusing insurance must not charge a premium")
            assertEquals(3, after.estate.carLevel)
            assertEquals(BigDecimal("3300.00"), after.estate.carValue)
            assertFalse(after.estate.carInsurance.insured)
            val panel = assertNotNull(component.marketPanel.value, "the window stays open after success")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            val message = messages.single()
            assertNull(message.title)
            assertEquals("Куплено: Машина, уровень 3, без страховки", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true))
        }
    }

    @Test
    fun `Enter on insurance step confirms refusal and calls trade once without insurance`() {
        withMarketComponent { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            assertEquals(MarketStep.Insurance(LevelAsset.CAR, 3), component.marketPanel.value?.step)

            component.confirmMarketStep()

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, 3, insurance = false)
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades)
            val after = engine.state.value
            assertEquals(BigDecimal("49200.00"), after.player.balance)
            assertFalse(after.estate.carInsurance.insured)
            assertEquals(MarketStep.Sections, assertNotNull(component.marketPanel.value).step)
            assertEquals("Куплено: Машина, уровень 3, без страховки", messages.single().line)
        }
    }

    @Test
    fun `house purchase passes selected target level and engine price not current level`() {
        withMarketComponent { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.HOUSE, 2)

            val confirmation = assertNotNull(component.marketPanel.value?.confirmation)
            assertEquals(LevelAsset.HOUSE, confirmation.asset)
            assertEquals(2, confirmation.targetLevel)
            assertEquals("6100", confirmation.targetPrice)
            assertEquals(3, confirmation.currentLevel)
            assertEquals("8000", confirmation.currentValue)

            component.confirmMarketStep()
            val insurance = assertNotNull(component.marketPanel.value?.insurance)
            assertEquals(LevelAsset.HOUSE, insurance.asset)
            assertEquals(2, insurance.targetLevel)

            component.answerMarketInsurance(insured = false)

            val expectedIntent = EstateTradeIntent.BuyLevelAsset(
                asset = LevelAsset.HOUSE,
                targetLevel = 2,
                insurance = false,
            )
            assertEquals(listOf<EstateTradeIntent>(expectedIntent), trades)
            val after = engine.state.value
            assertEquals(2, after.estate.houseLevel)
            assertEquals(BigDecimal("6100.00"), after.estate.houseValue)
            assertEquals(BigDecimal("51900.00"), after.player.balance)
            assertFalse(after.estate.houseInsurance.insured)
            val message = messages.single()
            assertNull(message.title)
            assertEquals("Куплено: Дом, уровень 2, без страховки", message.line)
            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step)
            assertEquals(2, panel.sections.house.currentLevel)
            assertEquals("6100", panel.sections.house.currentValue)
        }
    }

    // Сценарий «Отказ покупки на страховочном шаге» и «Отказ недостатка средств».

    @Test
    fun `rejected purchase on insurance step closes steps keeps snapshot and shows sorry without second line`() {
        withMarketComponent(balance = "10.00") { component, engine, trades, messages ->
            component.openMarketPanel()
            // 10 + 2500 <= 3300: UI не предугадывает отказ по средствам, шаг открывается.
            component.selectMarketLevel(LevelAsset.CAR, 3)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, 3), component.marketPanel.value?.step)
            component.confirmMarketStep()
            val before = engine.state.value

            component.answerMarketInsurance(insured = true)

            assertEquals(
                listOf<EstateTradeIntent>(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, 3, insurance = true)),
                trades,
            )
            assertSame(before, engine.state.value, "engine rejection must keep the snapshot unchanged")
            val panel = assertNotNull(component.marketPanel.value, "the window stays open after rejection")
            assertEquals(MarketStep.Sections, panel.step, "rejection closes the steps")
            assertFalse(panel.hasOpenStep)
            assertEquals(2, panel.sections.car.currentLevel, "snapshot facts stay input facts")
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
        withMarketComponent(brokenCarLevel = 3) { component, engine, trades, messages ->
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, 3),
                component.marketPanel.value?.step,
                "broken car level remains selectable; the engine keeps authority",
            )
            component.confirmMarketStep()
            val before = engine.state.value

            component.answerMarketInsurance(insured = false)

            assertEquals(
                listOf<EstateTradeIntent>(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, 3, insurance = false)),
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
            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            val before = component.state.value

            component.answerMarketInsurance(insured = true)

            val after = component.state.value
            assertNotSame(before, after)
            assertEquals(3, after.estate.carLevel)
            assertTrue(after.estate.carInsurance.insured)
            assertTrue(after.player.balance < BigDecimal("49200.00"))
            val panel = assertNotNull(component.marketPanel.value, "the window stays open")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            assertEquals(3, panel.sections.car.currentLevel)
            assertEquals("3300", panel.sections.car.currentValue)
            val message = assertNotNull(component.message.value, "the result joins the unified queue")
            assertNull(message.title)
            assertEquals("Куплено: Машина, уровень 3, со страховкой", message.line)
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
            component.selectMarketLevel(LevelAsset.CAR, 3)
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
        partyHarness(brokenCarLevel = 3).use { harness ->
            val component = harness.component
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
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
     * Фикстура рынка на фиксированном движке: цены авто уровня 3 — 3300, дома уровня 2 —
     * 6100; текущие авто уровня 2 стоимостью 2500 и дом уровня 3 стоимостью 8000; баланс
     * задаётся кейсом. Сломанная модель авто задаётся уровнем [brokenCarLevel].
     */
    private fun fixedMarketSession(
        balance: String,
        brokenCarLevel: Int?,
    ): GameSession {
        val base = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        )
        val zero = BigDecimal("0.00")
        val world = base.world
            .withPriceRevision(
                landPrice = BigDecimal("250.00"),
                oilPrice = BigDecimal("30.00"),
            )
            .let { priced ->
                if (brokenCarLevel == null) {
                    priced
                } else {
                    priced.copy(
                        brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { index ->
                            index == brokenCarLevel
                        },
                    )
                }
            }
        return base.copy(
            player = base.player.copy(balance = BigDecimal(balance)),
            estate = base.estate.copy(
                carLevel = 2,
                carValue = BigDecimal("2500.00"),
                houseLevel = 3,
                houseValue = BigDecimal("8000.00"),
                oil = 200.0,
                land = 75.0,
                carInsurance = AssetInsurance(insured = false, coveragePercent = 80),
                houseInsurance = AssetInsurance(insured = false, coveragePercent = 70),
            ),
            world = world,
            prices = AssetPrices(
                carByLevel = List(11) { index ->
                    if (index == 2) BigDecimal("3300.00") else zero
                },
                houseByLevel = List(11) { index ->
                    if (index == 1) BigDecimal("6100.00") else zero
                },
            ),
        )
    }

    private fun marketEngine(
        scope: CoroutineScope,
        balance: String = "50000.00",
        brokenCarLevel: Int? = null,
    ): GameEngine =
        GameEngine(
            scope = scope,
            session = fixedMarketSession(balance = balance, brokenCarLevel = brokenCarLevel),
            random = SeededRandomSource(seed = 42),
            ticker = PartyTestTicker(),
        )

    private fun partyHarness(
        balance: String = "50000.00",
        brokenCarLevel: Int? = null,
    ): PartyTestHarness =
        PartyTestHarness(
            engineFactory = { scope -> marketEngine(scope, balance, brokenCarLevel) },
        )

    /**
     * Кейс владеет scope, движком на фиксированной фикстуре и записывает интенты,
     * переданные компонентом в движок, и сообщения в единую очередь.
     */
    private fun withMarketComponent(
        balance: String = "50000.00",
        brokenCarLevel: Int? = null,
        block: (
            MarketPanelComponent,
            GameEngine,
            MutableList<EstateTradeIntent>,
            MutableList<PartyMessage>,
        ) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val engine = marketEngine(scope, balance, brokenCarLevel)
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
