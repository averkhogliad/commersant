package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTimeConfig
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Сквозные интеграционные сценарии окна рынка на живом движке с фиксированным
 * источником (`openspec` задачи 4.1 change `add-market-purchase-ui`; design
 * §«Стратегия проверки»).
 *
 * Сценарий проходит цепочку целиком: старт партии `startNewGame` → живой `GameEngine`
 * на том же фиксированном `SeededRandomSource` → реальные торговые интенты движка →
 * реальные закрытия месяца механикой `MonthClose` (события идут в единую очередь
 * `PartyComponent`) → координация и компонент окна рынка. Покрыты покупка с зачётом
 * (повышение, тот же уровень, понижение, с уровня 0), страховка да/нет и отрицательный
 * баланс после премии, отказ каждой причины движка с каноническим сообщением,
 * эксклюзивность F1/F4/F2 через интенты координации, пауза окна и ручная пауза,
 * единая очередь сообщений с месячными отчётами и негатив «один расход розыгрыша
 * только на успешную покупку, отказ не смещает последовательность».
 */
class MarketEndToEndTest {

    @Test
    fun `live market window projects start snapshot pauses time and resumes after closing`() {
        withLiveParty { party ->
            val start = party.engine.state.value
            assertEquals(LocalDate.of(2000, 1, 1), start.date)

            party.component.openMarketPanel()

            val panel = assertNotNull(party.component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            assertNull(panel.confirmation)
            assertNull(panel.insurance)
            assertEquals(MarketMessages.MENU, panel.menu)
            assertSection(panel.sections.car, LevelAsset.CAR, start)
            assertSection(panel.sections.house, LevelAsset.HOUSE, start)
            assertSame(start, party.engine.state.value, "opening the window must not change the snapshot")
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)
            assertNull(party.component.message.value)

            party.component.closeMarketPanel()

            assertNull(party.component.marketPanel.value)
            assertSame(start, party.engine.state.value, "closing the window must not change the snapshot")
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
            assertFalse(party.component.paused.value)
        }
    }

    @Test
    fun `manual pause survives opening and closing the live market window`() {
        withLiveParty { party ->
            party.component.togglePause()
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)

            party.component.openMarketPanel()
            assertNotNull(party.component.marketPanel.value)
            assertTrue(party.component.paused.value)

            party.component.closeMarketPanel()
            assertNull(party.component.marketPanel.value)
            assertEquals(
                0,
                party.ticker.calls.count { call -> call == TickerCall.RESUME },
                "closing the window must not cancel the manual pause",
            )
            assertTrue(party.component.paused.value, "the manual pause indication survives closing")

            party.component.togglePause()
            assertEquals(TickerCall.RESUME, party.ticker.calls.last())
            assertFalse(party.component.paused.value)
        }
    }

    @Test
    fun `live car purchases cover upgrade same level and downgrade with real trade-in`() {
        withLiveParty { party ->
            val start = party.engine.state.value
            val initialLevel = start.estate.carLevel
            val initialValue = start.estate.carValue
            val upgradeLevel = arrangeAffordableCarUpgrade(party)
            val upgradePrice = start.prices.carValue(upgradeLevel)
            assertTrue(upgradeLevel > initialLevel)
            assertTrue(upgradePrice > initialValue)

            party.component.openMarketPanel()

            // Повышение без страховки: баланс уменьшается на цену уровня минус зачёт.
            val beforeUpgrade = party.engine.state.value
            val drawsBeforeUpgrade = party.random.totalDraws
            purchaseThroughMarket(party, LevelAsset.CAR, upgradeLevel, insured = false)
            val afterUpgrade = party.engine.state.value
            assertEquals(drawsBeforeUpgrade + 1, party.random.totalDraws, "success consumes exactly one random draw")
            assertNotSame(beforeUpgrade, afterUpgrade)
            assertEquals(
                MoneyMath.normalize(beforeUpgrade.player.balance + beforeUpgrade.estate.carValue - upgradePrice),
                afterUpgrade.player.balance,
            )
            assertEquals(upgradeLevel, afterUpgrade.estate.carLevel)
            assertEquals(upgradePrice, afterUpgrade.estate.carValue)
            assertEquals(beforeUpgrade.estate.houseLevel, afterUpgrade.estate.houseLevel)
            assertEquals(beforeUpgrade.estate.houseValue, afterUpgrade.estate.houseValue)
            assertFalse(afterUpgrade.estate.carInsurance.insured, "refusing insurance keeps the flag false")
            assertTrue(afterUpgrade.estate.carInsurance.coveragePercent in 80..104)
            assertEquals(afterUpgrade.estate, party.engine.estate.value)
            assertSuccessMessage(
                party,
                expectedLine = "Куплено: Машина, уровень $upgradeLevel, без страховки",
            )
            assertMarketSections(party, LevelAsset.CAR, upgradeLevel, upgradePrice)

            // Тот же уровень со страховкой: зачёт равен цене, премия списывается движком.
            val beforeInsured = party.engine.state.value
            val drawsBeforeInsured = party.random.totalDraws
            purchaseThroughMarket(party, LevelAsset.CAR, upgradeLevel, insured = true)
            val afterInsured = party.engine.state.value
            assertEquals(drawsBeforeInsured + 1, party.random.totalDraws, "insured success consumes exactly one draw")
            assertEquals(upgradeLevel, afterInsured.estate.carLevel)
            assertEquals(upgradePrice, afterInsured.estate.carValue)
            assertTrue(afterInsured.estate.carInsurance.insured)
            assertTrue(afterInsured.estate.carInsurance.coveragePercent in 80..104)
            assertTrue(
                afterInsured.player.balance < beforeInsured.player.balance,
                "insurance premium is charged by the engine",
            )
            assertSuccessMessage(
                party,
                expectedLine = "Куплено: Машина, уровень $upgradeLevel, со страховкой",
            )
            assertMarketSections(party, LevelAsset.CAR, upgradeLevel, upgradePrice)

            // Понижение без страховки: зачёт текущей стоимости возвращает разницу на баланс.
            val beforeDowngrade = party.engine.state.value
            val downgradePrice = beforeDowngrade.prices.carValue(initialLevel)
            assertTrue(downgradePrice < beforeDowngrade.estate.carValue)
            val drawsBeforeDowngrade = party.random.totalDraws
            purchaseThroughMarket(party, LevelAsset.CAR, initialLevel, insured = false)
            val afterDowngrade = party.engine.state.value
            assertEquals(drawsBeforeDowngrade + 1, party.random.totalDraws)
            assertEquals(
                MoneyMath.normalize(beforeDowngrade.player.balance + beforeDowngrade.estate.carValue - downgradePrice),
                afterDowngrade.player.balance,
            )
            assertEquals(initialLevel, afterDowngrade.estate.carLevel)
            assertEquals(downgradePrice, afterDowngrade.estate.carValue)
            assertFalse(afterDowngrade.estate.carInsurance.insured)
            assertSuccessMessage(
                party,
                expectedLine = "Куплено: Машина, уровень $initialLevel, без страховки",
            )
            assertMarketSections(party, LevelAsset.CAR, initialLevel, downgradePrice)

            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)
            party.component.closeMarketPanel()
            assertNull(party.component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
        }
    }

    @Test
    fun `live purchase from level zero after selling through live engine buys at full price`() {
        withLiveParty { party ->
            val start = party.engine.state.value
            val saleResult = party.engine.trade(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR))
            assertEquals(EstateTradeResult.Accepted, saleResult)
            val afterSale = party.engine.state.value
            assertEquals(0, afterSale.estate.carLevel)
            assertEquals(0, afterSale.estate.carValue.compareTo(BigDecimal.ZERO))
            assertEquals(
                MoneyMath.normalize(start.player.balance + start.estate.carValue),
                afterSale.player.balance,
            )

            val targetLevel = assertNotNull(
                MarketPanelState.LEVELS
                    .filter { level ->
                        val price = afterSale.prices.carValue(level)
                        price.signum() > 0 && price < afterSale.player.balance
                    }
                    .minByOrNull { level -> afterSale.prices.carValue(level) },
                "live snapshot must have an affordable car level after selling the car",
            )
            val targetPrice = afterSale.prices.carValue(targetLevel)

            party.component.openMarketPanel()
            val beforePanel = assertNotNull(party.component.marketPanel.value)
            assertEquals(0, beforePanel.sections.car.currentLevel)
            assertEquals("0", beforePanel.sections.car.currentValue)
            assertTrue(beforePanel.sections.car.levels.first { it.level == targetLevel }.selectable)

            val drawsBefore = party.random.totalDraws
            purchaseThroughMarket(party, LevelAsset.CAR, targetLevel, insured = false)
            val afterPurchase = party.engine.state.value
            assertEquals(drawsBefore + 1, party.random.totalDraws)
            assertEquals(
                MoneyMath.normalize(afterSale.player.balance - targetPrice),
                afterPurchase.player.balance,
                "a level zero car gives no trade-in credit",
            )
            assertEquals(targetLevel, afterPurchase.estate.carLevel)
            assertEquals(targetPrice, afterPurchase.estate.carValue)
            assertFalse(afterPurchase.estate.carInsurance.insured)
            assertSuccessMessage(
                party,
                expectedLine = "Куплено: Машина, уровень $targetLevel, без страховки",
            )
            assertMarketSections(party, LevelAsset.CAR, targetLevel, targetPrice)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
        }
    }

    @Test
    fun `insured live house purchase drives balance negative while showing canonical house question`() {
        withLiveParty { party ->
            val start = party.engine.state.value
            val depositAmount = MoneyMath.normalize(start.player.balance - MoneyMath.ofCents(1))
            assertTrue(depositAmount.signum() > 0)
            assertEquals(
                BankOperationResult.Accepted,
                party.engine.bank(BankOperation.OpenDeposit(depositAmount)),
            )
            val before = party.engine.state.value
            assertEquals(MoneyMath.ofCents(1), before.player.balance)

            val targetLevel = before.estate.houseLevel
            val targetPrice = before.prices.houseValue(targetLevel)
            assertTrue(targetPrice.signum() > 0)
            assertTrue(before.estate.houseValue.compareTo(targetPrice) == 0)

            party.component.openMarketPanel()
            party.component.selectMarketLevel(LevelAsset.HOUSE, targetLevel)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.HOUSE, targetLevel),
                party.component.marketPanel.value?.step,
            )
            party.component.confirmMarketStep()
            val insurance = assertNotNull(party.component.marketPanel.value?.insurance)
            assertEquals(MarketMessages.INSURANCE_HOUSE_QUESTION, insurance.question)
            assertEquals("Вы не хотели бы застраховать дом [1- да]", insurance.prompt)
            assertEquals(
                MarketStep.Insurance(LevelAsset.HOUSE, targetLevel),
                party.component.marketPanel.value?.step,
            )
            assertSame(before, party.engine.state.value, "steps before the engine call must not change the snapshot")

            val drawsBefore = party.random.totalDraws
            party.component.answerMarketInsurance(insured = true)
            val after = party.engine.state.value
            assertEquals(drawsBefore + 1, party.random.totalDraws)
            assertNotSame(before, after)
            assertEquals(targetLevel, after.estate.houseLevel)
            assertEquals(targetPrice, after.estate.houseValue)
            assertTrue(after.estate.houseInsurance.insured)
            assertTrue(after.estate.houseInsurance.coveragePercent in 80..104)
            assertTrue(
                after.player.balance < BigDecimal.ZERO,
                "premium is charged without a funds check; negative balance is allowed",
            )
            assertTrue(after.player.balance < before.player.balance)

            val message = assertNotNull(party.component.message.value)
            assertNull(message.title)
            assertEquals("Куплено: Дом, уровень $targetLevel, со страховкой", message.line)
            assertFalse(message.line.contains("преми", ignoreCase = true), "success must not name the premium")
            val panel = assertNotNull(party.component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            assertEquals(targetLevel, panel.sections.house.currentLevel)
            assertEquals(PartyMoneyFormat.formatGrobels(targetPrice), panel.sections.house.currentValue)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)

            party.component.confirmCurrentMessage()
            assertNull(party.component.message.value)
            assertNotNull(party.component.marketPanel.value)
            assertTrue(party.component.paused.value)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            party.component.closeMarketPanel()
            assertNull(party.component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
        }
    }

    @Test
    fun `broken car model rejection on live engine shows mechanic message and consumes no random`() {
        val brokenLevel = 2
        withLiveParty(startSession = { session -> session.withBrokenCarModel(brokenLevel) }) { party ->
            val before = party.engine.state.value
            val drawsBefore = party.random.totalDraws

            party.component.openMarketPanel()
            val row = assertNotNull(party.component.marketPanel.value)
                .sections.car.levels.first { level -> level.level == brokenLevel }
            assertTrue(row.brokenModel)
            assertEquals(MarketMessages.BROKEN_CAR, row.brokenLabel)
            assertTrue(row.selectable, "broken car level remains selectable; the engine keeps authority")

            purchaseThroughMarket(party, LevelAsset.CAR, brokenLevel, insured = true)

            assertSame(before, party.engine.state.value, "engine rejection keeps the snapshot unchanged")
            assertEquals(drawsBefore, party.random.totalDraws, "rejected purchase consumes no random draw")
            val panel = assertNotNull(party.component.marketPanel.value, "the window stays open after rejection")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            val message = assertNotNull(party.component.message.value)
            assertEquals(MarketOperationMessages.rejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL), message)
            assertEquals("Механик", message.title)
            assertEquals("Эта машина сломана!", message.line)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)

            party.component.confirmCurrentMessage()
            assertNull(party.component.message.value)
            assertNotNull(party.component.marketPanel.value)
            assertTrue(party.component.paused.value)
        }
    }

    @Test
    fun `insufficient funds rejection on live engine shows canonical sorry and consumes no random`() {
        withLiveParty { party ->
            val start = party.engine.state.value
            val depositAmount = MoneyMath.normalize(start.player.balance - MoneyMath.ofCents(1))
            assertTrue(depositAmount.signum() > 0)
            assertEquals(
                BankOperationResult.Accepted,
                party.engine.bank(BankOperation.OpenDeposit(depositAmount)),
            )
            val before = party.engine.state.value
            val candidate = assertNotNull(
                LevelAsset.entries
                    .flatMap { asset ->
                        val limit = before.player.balance + before.assetValue(asset)
                        MarketPanelState.LEVELS
                            .filter { level -> before.assetPrice(asset, level) >= limit }
                            .map { level -> asset to level }
                    }
                    .firstOrNull { (asset, level) -> before.assetPrice(asset, level).signum() > 0 },
                "live snapshot must have an unaffordable positive-priced level",
            )
            val (asset, targetLevel) = candidate
            val drawsBefore = party.random.totalDraws

            party.component.openMarketPanel()
            party.component.selectMarketLevel(asset, targetLevel)
            val confirmation = assertNotNull(party.component.marketPanel.value?.confirmation)
            assertEquals(asset, confirmation.asset)
            assertEquals(targetLevel, confirmation.targetLevel)
            party.component.confirmMarketStep()
            assertEquals(
                MarketStep.Insurance(asset, targetLevel),
                party.component.marketPanel.value?.step,
                "UI must not pre-check affordability before the engine call",
            )
            party.component.answerMarketInsurance(insured = false)

            assertSame(before, party.engine.state.value, "insufficient funds rejection keeps the snapshot")
            assertEquals(drawsBefore, party.random.totalDraws, "rejected purchase consumes no random draw")
            val panel = assertNotNull(party.component.marketPanel.value, "the window stays open after rejection")
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            val message = assertNotNull(party.component.message.value)
            assertEquals(MarketOperationMessages.rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS), message)
            assertEquals(EstateMessages.SORRY, message.title)
            assertEquals("Простите", message.title)
            assertEquals("", message.line, "insufficient funds refusal has no second line")
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            party.component.confirmCurrentMessage()
            assertNull(party.component.message.value)
            assertNotNull(party.component.marketPanel.value)
            assertTrue(party.component.paused.value)
        }
    }

    @Test
    fun `zero priced level never opens a step while live engine rejects level unavailable`() {
        val zeroLevel = 3
        withLiveParty(startSession = { session ->
            val carPrices = session.prices.carByLevel.toMutableList().also { prices ->
                prices[zeroLevel - 1] = MoneyMath.of(0)
            }
            session.copy(prices = session.prices.copy(carByLevel = carPrices))
        }) { party ->
            val before = party.engine.state.value
            val drawsBefore = party.random.totalDraws

            party.component.openMarketPanel()
            val panel = assertNotNull(party.component.marketPanel.value)
            val row = panel.sections.car.levels.first { level -> level.level == zeroLevel }
            assertEquals(MarketPanelState.UNAVAILABLE_PRICE, row.price)
            assertFalse(row.selectable)
            party.component.selectMarketLevel(LevelAsset.CAR, zeroLevel)
            assertSame(panel, party.component.marketPanel.value, "zero price must not open a step")
            assertEquals(MarketStep.Sections, party.component.marketPanel.value?.step)
            assertNull(party.component.message.value)

            val directIntents = listOf(
                EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, zeroLevel, insurance = false),
                EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE, 0, insurance = false),
                EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE, 12, insurance = true),
            )
            directIntents.forEach { intent ->
                assertEquals(
                    EstateTradeResult.Rejected(EstateTradeRejectionReason.LEVEL_UNAVAILABLE),
                    party.engine.trade(intent),
                    "live engine rejects level unavailable: $intent",
                )
                assertSame(before, party.engine.state.value, "level unavailable rejection keeps the snapshot: $intent")
            }
            assertEquals(drawsBefore, party.random.totalDraws, "level unavailable rejections consume no random")
            assertEquals(
                MarketOperationMessages.rejected(EstateTradeRejectionReason.LEVEL_UNAVAILABLE).title,
                EstateMessages.SORRY,
            )
            assertEquals("Простите", MarketOperationMessages.rejected(EstateTradeRejectionReason.LEVEL_UNAVAILABLE).title)
            assertEquals("", MarketOperationMessages.rejected(EstateTradeRejectionReason.LEVEL_UNAVAILABLE).line)

            party.component.closeMarketPanel()
            assertNull(party.component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
        }
    }

    @Test
    fun `live engine produces every rejection reason and maps it to canonical market message`() {
        val brokenLevel = 2
        withLiveParty(startSession = { session -> session.withBrokenCarModel(brokenLevel) }) { party ->
            val drawsAtStart = party.random.totalDraws
            val rejectedCases = listOf(
                EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, brokenLevel, insurance = false) to
                    EstateTradeRejectionReason.BROKEN_CAR_MODEL,
                EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE, 0, insurance = false) to
                    EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
                EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 1_000_000.0) to
                    EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
                EstateTradeIntent.SellStockAsset(
                    StockAsset.LAND,
                    party.engine.state.value.estate.land + 1.0,
                ) to EstateTradeRejectionReason.STOCK_BOUNDS,
                EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 0.0) to
                    EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
            )
            rejectedCases.forEach { (intent, reason) ->
                val before = party.engine.state.value
                assertEquals(EstateTradeResult.Rejected(reason), party.engine.trade(intent), "intent $intent")
                assertSame(before, party.engine.state.value, "rejected intent $intent keeps the snapshot")
                assertEquals(drawsAtStart, party.random.totalDraws, "rejected intent $intent consumes no random")
            }

            val beforeSale = party.engine.state.value
            assertEquals(
                EstateTradeResult.Accepted,
                party.engine.trade(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR)),
            )
            val afterSale = party.engine.state.value
            assertNotSame(beforeSale, afterSale)
            assertEquals(drawsAtStart, party.random.totalDraws, "sale consumes no random")
            val beforeAbsentSale = party.engine.state.value
            assertEquals(
                EstateTradeResult.Rejected(EstateTradeRejectionReason.ASSET_ABSENT),
                party.engine.trade(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR)),
            )
            assertSame(beforeAbsentSale, party.engine.state.value, "rejected sale keeps the snapshot")
            assertEquals(drawsAtStart, party.random.totalDraws, "rejected sale consumes no random")

            val expected = linkedMapOf(
                EstateTradeRejectionReason.BROKEN_CAR_MODEL to
                    (MarketMessages.MECHANIC to MarketMessages.BROKEN_CAR),
                EstateTradeRejectionReason.LEVEL_UNAVAILABLE to (EstateMessages.SORRY to ""),
                EstateTradeRejectionReason.INSUFFICIENT_FUNDS to (EstateMessages.SORRY to ""),
                EstateTradeRejectionReason.ASSET_ABSENT to (EstateMessages.SORRY to ""),
                EstateTradeRejectionReason.STOCK_BOUNDS to (EstateMessages.SORRY to ""),
                EstateTradeRejectionReason.NON_POSITIVE_AMOUNT to (EstateMessages.SORRY to ""),
            )
            assertEquals(EstateTradeRejectionReason.entries.toSet(), expected.keys)
            expected.forEach { (reason, texts) ->
                val message = MarketOperationMessages.rejected(reason)
                assertEquals(texts.first, message.title, "title for $reason")
                assertEquals(texts.second, message.line, "line for $reason")
                assertNull(message.yearGreeting, "rejection for $reason carries no banner")
                assertNull(message.payoutReport, "rejection for $reason carries no report")
            }
        }
    }

    @Test
    fun `successful insured purchase uses one random draw and rejection does not shift the sequence`() {
        val brokenLevel = 2
        val brokenWorld: (GameSession) -> GameSession = { session -> session.withBrokenCarModel(brokenLevel) }
        var rejectedThenPurchased: GameSession? = null

        withLiveParty(startSession = brokenWorld) { party ->
            val drawsAtStart = party.random.totalDraws
            val doubleDrawsAtStart = party.random.doubleDraws
            val intDrawsAtStart = party.random.intDraws
            val start = party.engine.state.value
            party.component.openMarketPanel()
            party.component.selectMarketLevel(LevelAsset.CAR, brokenLevel)
            party.component.confirmMarketStep()
            assertEquals(drawsAtStart, party.random.totalDraws, "steps before the engine call consume no random")
            party.component.answerMarketInsurance(insured = true)
            assertSame(start, party.engine.state.value, "broken model rejection keeps the snapshot")
            assertEquals(drawsAtStart, party.random.totalDraws, "rejection consumes no random draw")
            assertEquals(doubleDrawsAtStart, party.random.doubleDraws)
            assertEquals(intDrawsAtStart, party.random.intDraws)
            val rejectedMessage = assertNotNull(party.component.message.value)
            assertEquals(MarketMessages.MECHANIC, rejectedMessage.title)
            party.component.confirmCurrentMessage()
            assertNull(party.component.message.value)

            val targetLevel = start.estate.houseLevel
            val targetPrice = start.prices.houseValue(targetLevel)
            purchaseThroughMarket(party, LevelAsset.HOUSE, targetLevel, insured = true)
            assertEquals(
                drawsAtStart + 1,
                party.random.totalDraws,
                "successful insured purchase consumes exactly one random draw",
            )
            assertEquals(
                doubleDrawsAtStart + 1,
                party.random.doubleDraws,
                "the single draw is a real-valued insurance roll",
            )
            assertEquals(intDrawsAtStart, party.random.intDraws, "purchase consumes no integer draws")
            val after = party.engine.state.value
            assertEquals(targetLevel, after.estate.houseLevel)
            assertEquals(targetPrice, after.estate.houseValue)
            assertTrue(after.estate.houseInsurance.insured)
            rejectedThenPurchased = after
            party.component.confirmCurrentMessage()
            party.component.closeMarketPanel()
        }

        var reference: GameSession? = null
        withLiveParty(startSession = brokenWorld) { party ->
            val drawsAtStart = party.random.totalDraws
            party.component.openMarketPanel()
            val targetLevel = party.engine.state.value.estate.houseLevel
            purchaseThroughMarket(party, LevelAsset.HOUSE, targetLevel, insured = true)
            assertEquals(drawsAtStart + 1, party.random.totalDraws)
            reference = party.engine.state.value
            party.component.confirmCurrentMessage()
            party.component.closeMarketPanel()
        }

        assertEquals(
            reference,
            rejectedThenPurchased,
            "a rejection before the purchase must not shift the random sequence",
        )
    }

    @Test
    fun `market purchase result joins unified queue behind open live month report`() {
        withLiveParty { party ->
            val component = party.component
            component.openMarketPanel()
            assertNotNull(component.marketPanel.value)

            advanceTo(party.engine, FEBRUARY_1)

            val closed = party.engine.state.value
            assertEquals(FEBRUARY_1, closed.date)
            val monthMessage = assertNotNull(component.message.value, "month close report opens the queue")
            assertEquals(MonthMessages.REPORT_TITLE, assertNotNull(monthMessage.payoutReport).title)
            assertNotNull(component.marketPanel.value, "the message stays above the open market window")
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls, "message joins the open hold without a second pause")
            assertTrue(component.paused.value)

            component.openBankPanel()
            component.openEstatePanel()
            assertNull(component.bankPanel.value)
            assertNull(component.estatePanel.value)
            assertNotNull(component.message.value)
            assertNotNull(component.marketPanel.value)

            val beforePurchase = party.engine.state.value
            assertTrue(beforePurchase.player.balance.signum() > 0)
            val targetLevel = beforePurchase.estate.carLevel
            val targetPrice = beforePurchase.prices.carValue(targetLevel)
            val intent = EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, targetLevel, insurance = false)
            component.selectMarketLevel(LevelAsset.CAR, targetLevel)
            component.confirmMarketStep()
            component.answerMarketInsurance(insured = false)

            val afterPurchase = party.engine.state.value
            assertEquals(
                MoneyMath.normalize(beforePurchase.player.balance + beforePurchase.estate.carValue - targetPrice),
                afterPurchase.player.balance,
            )
            assertEquals(targetLevel, afterPurchase.estate.carLevel)
            assertEquals(monthMessage, component.message.value, "purchase result queues behind the open report")
            val panel = assertNotNull(component.marketPanel.value, "the window stays open")
            assertEquals(MarketStep.Sections, panel.step)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            component.confirmCurrentMessage()

            val purchaseMessage = assertNotNull(component.message.value, "the queued purchase result comes next")
            assertEquals(MarketOperationMessages.accepted(intent, afterPurchase), purchaseMessage)
            assertNull(purchaseMessage.title)
            assertEquals("Куплено: Машина, уровень $targetLevel, без страховки", purchaseMessage.line)
            assertNull(purchaseMessage.payoutReport)

            component.confirmCurrentMessage()

            assertNull(component.message.value)
            assertNotNull(component.marketPanel.value, "the window stays open after the queue drains")
            assertTrue(component.paused.value)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            component.closeMarketPanel()
            assertNull(component.marketPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
            assertFalse(component.paused.value)
        }
    }

    @Test
    fun `live insurance flag after purchase updates from snapshot and stays on reopen`() {
        withLiveParty { party ->
            val component = party.component
            val targetLevel = party.engine.state.value.estate.carLevel
            component.openMarketPanel()
            val startPanel = assertNotNull(component.marketPanel.value)
            assertFalse(startPanel.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_FACT_LABEL, startPanel.sections.car.insuranceLabel)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, startPanel.sections.car.insuranceStatus)

            purchaseThroughMarket(party, LevelAsset.CAR, targetLevel, insured = true)

            assertTrue(party.engine.state.value.estate.carInsurance.insured)
            val insuredPanel = assertNotNull(component.marketPanel.value)
            assertTrue(insuredPanel.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_INSURED, insuredPanel.sections.car.insuranceStatus)
            assertEquals("Застрахован", insuredPanel.sections.car.insuranceStatus)
            assertFalse(insuredPanel.sections.house.insured, "the other asset keeps its snapshot flag")
            val insuredMessage = assertNotNull(component.message.value)
            assertEquals(
                "Куплено: Машина, уровень $targetLevel, со страховкой",
                insuredMessage.line,
            )
            component.confirmCurrentMessage()
            assertNull(component.message.value)

            purchaseThroughMarket(party, LevelAsset.CAR, targetLevel, insured = false)

            assertFalse(party.engine.state.value.estate.carInsurance.insured)
            val uninsuredPanel = assertNotNull(component.marketPanel.value)
            assertFalse(uninsuredPanel.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, uninsuredPanel.sections.car.insuranceStatus)
            assertEquals("Не застрахован", uninsuredPanel.sections.car.insuranceStatus)
            component.confirmCurrentMessage()
            assertNull(component.message.value)

            component.closeMarketPanel()
            component.openMarketPanel()

            val reopenedUninsured = assertNotNull(component.marketPanel.value)
            assertFalse(reopenedUninsured.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, reopenedUninsured.sections.car.insuranceStatus)

            purchaseThroughMarket(party, LevelAsset.CAR, targetLevel, insured = true)

            assertTrue(party.engine.state.value.estate.carInsurance.insured)
            val refreshedPanel = assertNotNull(component.marketPanel.value)
            assertTrue(refreshedPanel.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_INSURED, refreshedPanel.sections.car.insuranceStatus)
            val refreshedMessage = assertNotNull(component.message.value)
            assertEquals(
                "Куплено: Машина, уровень $targetLevel, со страховкой",
                refreshedMessage.line,
            )
            component.confirmCurrentMessage()
            assertNull(component.message.value)

            component.closeMarketPanel()
            component.openMarketPanel()

            val reopenedInsured = assertNotNull(component.marketPanel.value)
            assertTrue(reopenedInsured.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_INSURED, reopenedInsured.sections.car.insuranceStatus)
            assertEquals(targetLevel, reopenedInsured.sections.car.currentLevel)
        }
    }

    @Test
    fun `live market window is exclusive with bank estate exchange and secretary surfaces`() {
        withLiveParty { party ->
            val start = party.engine.state.value
            val component = party.component

            component.openEstatePanel()
            assertNotNull(component.estatePanel.value)
            component.openMarketPanel()
            assertNull(component.marketPanel.value, "F2 must be a no-op while the estate panel is open")
            assertNotNull(component.estatePanel.value, "the estate panel stays open")
            assertSame(start, party.engine.state.value)
            component.closeEstatePanel()

            component.openBankPanel()
            assertNotNull(component.bankPanel.value)
            component.openMarketPanel()
            assertNull(component.marketPanel.value, "F2 must be a no-op while the bank panel is open")
            assertNotNull(component.bankPanel.value, "the bank panel stays open")
            assertSame(start, party.engine.state.value)
            component.closeBankPanel()

            component.openExchangePanel()
            assertNotNull(component.exchangePanel.value)
            component.openMarketPanel()
            assertNull(component.marketPanel.value, "F2 must be a no-op while the exchange window is open")
            assertNotNull(component.exchangePanel.value, "the exchange window stays open")
            assertSame(start, party.engine.state.value)
            component.closeExchangePanel()

            component.openSecretaryPanel()
            assertNotNull(component.secretaryPanel.value)
            component.openMarketPanel()
            assertNull(component.marketPanel.value, "F2 must be a no-op while the secretary window is open")
            assertNotNull(component.secretaryPanel.value, "the secretary window stays open")
            assertSame(start, party.engine.state.value)
            component.closeSecretaryPanel()

            component.openMarketPanel()
            val market = assertNotNull(component.marketPanel.value)
            component.openBankPanel()
            component.openEstatePanel()
            component.openExchangePanel()
            component.openSecretaryPanel()
            component.openMarketPanel()
            assertNull(component.bankPanel.value, "the bank panel must not open over the market window")
            assertNull(component.estatePanel.value, "the estate panel must not open over the market window")
            assertNull(component.exchangePanel.value, "the exchange window must not open over the market window")
            assertNull(component.secretaryPanel.value, "the secretary window must not open over the market window")
            assertSame(market, component.marketPanel.value, "F2 while already open is a no-op")
            assertSame(start, party.engine.state.value)
            assertEquals(
                listOf(
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE,
                ),
                party.ticker.calls,
            )
            assertTrue(component.paused.value)

            component.closeMarketPanel()
            assertNull(component.marketPanel.value)
            assertEquals(
                listOf(
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE, TickerCall.RESUME,
                    TickerCall.PAUSE, TickerCall.RESUME,
                ),
                party.ticker.calls,
            )
            assertFalse(component.paused.value)
        }
    }

    // Фикстуры и помощники

    private fun assertSection(section: MarketSectionState, asset: LevelAsset, session: GameSession) {
        assertEquals(asset, section.asset)
        val estate = session.estate
        val expectedInsured = when (asset) {
            LevelAsset.CAR -> {
                assertEquals(estate.carLevel, section.currentLevel)
                assertEquals(PartyMoneyFormat.formatGrobels(estate.carValue), section.currentValue)
                estate.carInsurance.insured
            }

            LevelAsset.HOUSE -> {
                assertEquals(estate.houseLevel, section.currentLevel)
                assertEquals(PartyMoneyFormat.formatGrobels(estate.houseValue), section.currentValue)
                estate.houseInsurance.insured
            }
        }
        assertEquals(expectedInsured, section.insured, "insured flag for $asset")
        assertEquals(MarketMessages.INSURANCE_FACT_LABEL, section.insuranceLabel)
        assertEquals(
            if (expectedInsured) MarketMessages.INSURANCE_INSURED else MarketMessages.INSURANCE_UNINSURED,
            section.insuranceStatus,
            "insurance status for $asset",
        )
        assertEquals(MarketPanelState.LEVELS.toList(), section.levels.map { level -> level.level })
        assertEquals(
            MarketPanelState.LEVELS.map { level -> level.toString() },
            section.levels.map { level -> level.label },
        )
        section.levels.forEach { level ->
            val price = session.assetPrice(asset, level.level)
            val expectedPrice = if (price.signum() > 0) {
                PartyMoneyFormat.formatGrobels(price)
            } else {
                MarketPanelState.UNAVAILABLE_PRICE
            }
            assertEquals(expectedPrice, level.price, "price for $asset level ${level.level}")
            assertEquals(price.signum() > 0, level.selectable, "availability for $asset level ${level.level}")
            val expectedBroken = asset == LevelAsset.CAR && session.world.brokenCarModels[level.level]
            assertEquals(expectedBroken, level.brokenModel, "broken flag for $asset level ${level.level}")
            assertEquals(
                if (expectedBroken) MarketMessages.BROKEN_CAR else null,
                level.brokenLabel,
                "broken label for $asset level ${level.level}",
            )
        }
    }

    private fun arrangeAffordableCarUpgrade(party: LiveParty): Int {
        val session = party.engine.state.value
        val initialLevel = session.estate.carLevel
        val initialValue = session.estate.carValue
        val candidates = MarketPanelState.LEVELS
            .filter { level -> level > initialLevel }
            .filter { level ->
                val price = session.prices.carValue(level)
                price.signum() > 0 && price > initialValue
            }
            .sortedBy { level -> session.prices.carValue(level) }
        val cheapest = assertNotNull(
            candidates.firstOrNull(),
            "live snapshot must have a more expensive car level above current level",
        )
        val cheapestPrice = session.prices.carValue(cheapest)
        if (beforePurchaseBalance(session) > cheapestPrice) {
            return cheapest
        }
        val needed = MoneyMath.normalize(cheapestPrice - initialValue - session.player.balance + MoneyMath.of(1))
        val limit = MoneyMath.multiplyBy(session.player.balance, BigDecimal.valueOf(2L))
        if (needed.signum() > 0 && needed <= limit) {
            assertEquals(
                BankOperationResult.Accepted,
                party.engine.bank(BankOperation.TakeLoan(needed)),
                "live bank loan makes the selected car upgrade affordable",
            )
        }
        val afterLoan = party.engine.state.value
        assertTrue(
            beforePurchaseBalance(afterLoan) > cheapestPrice,
            "selected car upgrade must be affordable on the live engine",
        )
        return cheapest
    }

    private fun beforePurchaseBalance(session: GameSession): BigDecimal =
        MoneyMath.normalize(session.player.balance + session.estate.carValue)

    private fun purchaseThroughMarket(
        party: LiveParty,
        asset: LevelAsset,
        targetLevel: Int,
        insured: Boolean,
    ): EstateTradeIntent {
        val component = party.component
        assertNotNull(component.marketPanel.value, "market window must be open before purchase")
        component.selectMarketLevel(asset, targetLevel)
        assertEquals(
            MarketStep.Confirmation(asset, targetLevel),
            component.marketPanel.value?.step,
            "selecting level $targetLevel of $asset opens confirmation",
        )
        component.confirmMarketStep()
        assertEquals(
            MarketStep.Insurance(asset, targetLevel),
            component.marketPanel.value?.step,
            "confirming opens insurance without calling the engine",
        )
        component.answerMarketInsurance(insured = insured)
        return EstateTradeIntent.BuyLevelAsset(asset, targetLevel, insurance = insured)
    }

    private fun assertSuccessMessage(party: LiveParty, expectedLine: String) {
        val message = assertNotNull(party.component.message.value, "purchase result joins the unified queue")
        assertNull(message.title)
        assertEquals(expectedLine, message.line)
        assertFalse(message.line.contains("преми", ignoreCase = true), "success must not name the premium")
        val panel = assertNotNull(party.component.marketPanel.value, "the window stays open after success")
        assertEquals(MarketStep.Sections, panel.step, "steps close after success")
        assertFalse(panel.hasOpenStep)
        party.component.confirmCurrentMessage()
        assertNull(party.component.message.value)
        assertNotNull(party.component.marketPanel.value, "the window stays open after the message")
        assertTrue(party.component.paused.value, "the open window keeps the hold interval")
        assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
    }

    private fun assertMarketSections(
        party: LiveParty,
        asset: LevelAsset,
        expectedLevel: Int,
        expectedValue: BigDecimal,
    ) {
        val panel = assertNotNull(party.component.marketPanel.value)
        val section = panel.sections.section(asset)
        assertEquals(expectedLevel, section.currentLevel)
        assertEquals(PartyMoneyFormat.formatGrobels(expectedValue), section.currentValue)
        val snapshot = party.engine.state.value
        assertEquals(snapshot.estate, party.engine.estate.value)
        val expectedInsured = snapshot.assetInsured(asset)
        assertEquals(expectedInsured, section.insured, "insurance flag after purchase for $asset")
        assertEquals(MarketMessages.INSURANCE_FACT_LABEL, section.insuranceLabel)
        assertEquals(
            if (expectedInsured) MarketMessages.INSURANCE_INSURED else MarketMessages.INSURANCE_UNINSURED,
            section.insuranceStatus,
            "insurance status after purchase for $asset",
        )
    }

    private fun GameSession.withBrokenCarModel(level: Int): GameSession =
        copy(
            world = world.copy(
                brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == level },
            ),
        )

    private fun GameSession.assetValue(asset: LevelAsset): BigDecimal =
        when (asset) {
            LevelAsset.CAR -> estate.carValue
            LevelAsset.HOUSE -> estate.houseValue
        }

    private fun GameSession.assetPrice(asset: LevelAsset, level: Int): BigDecimal =
        when (asset) {
            LevelAsset.CAR -> prices.carValue(level)
            LevelAsset.HOUSE -> prices.houseValue(level)
        }

    private fun GameSession.assetInsured(asset: LevelAsset): Boolean =
        when (asset) {
            LevelAsset.CAR -> estate.carInsurance.insured
            LevelAsset.HOUSE -> estate.houseInsurance.insured
        }

    private fun advanceTo(engine: GameEngine, target: LocalDate) {
        val days = ChronoUnit.DAYS.between(engine.state.value.date, target).toInt()
        require(days > 0) { "target $target must be after ${engine.state.value.date}" }
        repeat(days) { engine.advance(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS) }
        assertEquals(target, engine.state.value.date)
    }

    private class LiveParty(
        val random: MarketCountingRandomSource,
        val ticker: PartyTestTicker,
        val engine: GameEngine,
        val component: PartyComponent,
    )

    /**
     * Живая партия с фиксированным источником: старт и все операции движка идут по
     * одному `SeededRandomSource(seed = 42)`, scope снимается в `finally`.
     */
    private fun withLiveParty(
        startSession: ((GameSession) -> GameSession)? = null,
        block: (LiveParty) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val random = MarketCountingRandomSource(seed = SEED)
            val start = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), random)
            val session = startSession?.invoke(start) ?: start
            val ticker = PartyTestTicker()
            val engine = GameEngine(scope = scope, session = session, random = random, ticker = ticker)
            val component = PartyComponent(engine = engine, ticker = ticker, scope = scope)
            block(LiveParty(random = random, ticker = ticker, engine = engine, component = component))
        } finally {
            scope.cancel()
        }
    }

    /** Источник с тем же seed, что [SeededRandomSource], плюс счётчики розыгрышей. */
    private class MarketCountingRandomSource(seed: Long) : RandomSource {

        private val delegate = SeededRandomSource(seed = seed)

        var intDraws: Int = 0
            private set

        var doubleDraws: Int = 0
            private set

        val totalDraws: Int
            get() = intDraws + doubleDraws

        override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
            intDraws += 1
            return delegate.nextInt(fromInclusive = fromInclusive, untilExclusive = untilExclusive)
        }

        override fun nextDouble(): Double {
            doubleDraws += 1
            return delegate.nextDouble()
        }
    }

    private companion object {
        /** Единое зерно старта, покупок и месячных расчётов живого движка. */
        const val SEED: Long = 42L

        val FEBRUARY_1: LocalDate = LocalDate.of(2000, 2, 1)
    }
}
