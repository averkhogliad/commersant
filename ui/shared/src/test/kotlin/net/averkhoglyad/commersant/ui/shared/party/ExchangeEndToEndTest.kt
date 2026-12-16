package net.averkhoglyad.commersant.ui.shared.party

import java.lang.reflect.Field
import java.lang.reflect.GenericArrayType
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import java.math.BigDecimal
import java.math.RoundingMode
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
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Сквозные интеграционные сценарии окна биржи на живом движке с фиксированным
 * источником (`openspec` задачи 4.1 change `add-exchange-ui`; design §«Стратегия
 * проверки»).
 *
 * Сценарий проходит цепочку целиком: старт партии `startNewGame` → живой `GameEngine`
 * на том же фиксированном `SeededRandomSource` → реальные закрытия месяца механикой
 * `MonthClose` (события идут в единую очередь `PartyComponent`) → торговые интенты
 * движка → координация и компонент окна биржи. Таблица истории строится из реальных
 * полных рядов снимка (`World.oilPriceHistory` / `World.landPriceHistory`), выросших
 * закрытиями месяца, а не из синтетических фикстур.
 *
 * Покрыты сценарии change: «Стартовая партия», «История после закрытия месяца»,
 * «Срез последних двенадцати», «Строка текущей цены согласована снимком», покупка
 * нефти и земли с успехом, отказ каждой причины покупки (нехватка средств на живом
 * движке и непозитивная величина контракта движка, заблокированная валидацией окна до
 * вызова), «Отмена шага», пауза и ручная пауза, эксклюзивность поверхностей и
 * приоритет сообщения, единая очередь сообщений и негатив «история не хранится в
 * компоненте».
 */
class ExchangeEndToEndTest {

    @Test
    fun `live start party projects the single start record per asset and opening pauses time without changing the snapshot`() {
        withLiveParty { party ->
            val start = party.engine.state.value
            assertEquals(LocalDate.of(2000, 1, 1), start.date)
            assertEquals(1, start.world.oilPriceHistory.size)
            assertEquals(1, start.world.landPriceHistory.size)
            assertEquals(start.world.globalOilPrice, start.world.oilPriceHistory.single())
            assertEquals(start.world.landPrice, start.world.landPriceHistory.single())

            party.component.openExchangePanel()

            val panel = assertNotNull(party.component.exchangePanel.value)
            assertEquals(ExchangeMessages.ROW_OIL, panel.oilHistory.label)
            assertEquals(ExchangeMessages.ROW_LAND, panel.landHistory.label)
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(
                        month = "1",
                        price = PartyMoneyFormat.formatGrobels(start.world.globalOilPrice),
                    ),
                ),
                panel.oilHistory.records,
            )
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(
                        month = "1",
                        price = PartyMoneyFormat.formatGrobels(start.world.landPrice),
                    ),
                ),
                panel.landHistory.records,
            )
            assertEquals(
                ExchangeCurrentPriceState(
                    oil = PartyMoneyFormat.formatGrobels(start.world.globalOilPrice),
                    land = PartyMoneyFormat.formatGrobels(start.world.landPrice),
                ),
                panel.currentPrices,
            )
            assertEquals(panel.oilHistory.records.last().price, panel.currentPrices.oil)
            assertEquals(panel.landHistory.records.last().price, panel.currentPrices.land)
            assertSame(start, party.engine.state.value, "opening the window must not change the snapshot")
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)
            assertNull(party.component.message.value)

            party.component.closeExchangePanel()

            assertNull(party.component.exchangePanel.value)
            assertSame(start, party.engine.state.value, "closing the window must not change the snapshot")
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
            assertFalse(party.component.paused.value)
        }
    }

    @Test
    fun `closing a real month through the live engine appends real history rows and updates the open table`() {
        withLiveParty { party ->
            party.component.openExchangePanel()
            val before = assertNotNull(party.component.exchangePanel.value)
            assertEquals(listOf("1"), before.oilHistory.records.map { it.month })
            assertEquals(listOf("1"), before.landHistory.records.map { it.month })

            advanceTo(party.engine, FEBRUARY_1)

            val closed = party.engine.state.value
            assertEquals(FEBRUARY_1, closed.date)
            assertEquals(2, closed.world.oilPriceHistory.size)
            assertEquals(2, closed.world.landPriceHistory.size)
            assertEquals(closed.world.globalOilPrice, closed.world.oilPriceHistory.last())
            assertEquals(closed.world.landPrice, closed.world.landPriceHistory.last())

            val after = assertNotNull(party.component.exchangePanel.value)
            assertEquals(listOf("1", "2"), after.oilHistory.records.map { it.month })
            assertEquals(listOf("1", "2"), after.landHistory.records.map { it.month })
            assertEquals(
                closed.world.oilPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                after.oilHistory.records.map { record -> record.price },
            )
            assertEquals(
                closed.world.landPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                after.landHistory.records.map { record -> record.price },
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closed.world.globalOilPrice),
                after.currentPrices.oil,
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closed.world.landPrice),
                after.currentPrices.land,
            )
            assertEquals(after.oilHistory.records.last().price, after.currentPrices.oil)
            assertEquals(after.landHistory.records.last().price, after.currentPrices.land)
            assertEquals(
                before.oilHistory.records.first(),
                after.oilHistory.records.first(),
                "the start record stays the first of the two real history rows",
            )

            val message = assertNotNull(party.component.message.value, "month close report joins the queue")
            assertEquals(MonthMessages.REPORT_TITLE, assertNotNull(message.payoutReport).title)
            assertNotNull(party.component.exchangePanel.value, "the window stays open under the message")
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)

            assertEquals(listOf(message), drainMessages(party.component))
            assertNull(party.component.message.value)
            assertNotNull(party.component.exchangePanel.value)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            party.component.closeExchangePanel()

            assertNull(party.component.exchangePanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
            assertFalse(party.component.paused.value)
        }
    }

    @Test
    fun `thirteen real month closes keep exactly the last twelve live history rows in each table row`() {
        withLiveParty { party ->
            party.component.openExchangePanel()
            val firstPanel = assertNotNull(party.component.exchangePanel.value)
            assertEquals(1, firstPanel.oilHistory.records.size)
            assertEquals(1, firstPanel.landHistory.records.size)

            var target = FEBRUARY_1
            repeat(13) {
                advanceTo(party.engine, target)
                drainMessages(party.component)
                assertNotNull(party.component.exchangePanel.value, "the window stays open across month $target")
                target = target.plusMonths(1)
            }

            val closed = party.engine.state.value
            assertEquals(FEBRUARY_1.plusMonths(12), closed.date)
            assertEquals(14, closed.world.oilPriceHistory.size)
            assertEquals(14, closed.world.landPriceHistory.size)
            assertEquals(closed.world.globalOilPrice, closed.world.oilPriceHistory.last())
            assertEquals(closed.world.landPrice, closed.world.landPriceHistory.last())

            val panel = assertNotNull(party.component.exchangePanel.value)
            assertEquals(12, panel.oilHistory.records.size)
            assertEquals(12, panel.landHistory.records.size)
            assertEquals((1..12).map { index -> index.toString() }, panel.oilHistory.records.map { it.month })
            assertEquals((1..12).map { index -> index.toString() }, panel.landHistory.records.map { it.month })
            assertEquals(
                closed.world.oilPriceHistory.takeLast(12).map { price -> PartyMoneyFormat.formatGrobels(price) },
                panel.oilHistory.records.map { record -> record.price },
            )
            assertEquals(
                closed.world.landPriceHistory.takeLast(12).map { price -> PartyMoneyFormat.formatGrobels(price) },
                panel.landHistory.records.map { record -> record.price },
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closed.world.oilPriceHistory[2]),
                panel.oilHistory.records.first().price,
                "the slice starts at the third of fourteen live history rows",
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closed.world.landPriceHistory[2]),
                panel.landHistory.records.first().price,
                "the slice starts at the third of fourteen live history rows",
            )
            assertEquals(panel.oilHistory.records.last().price, panel.currentPrices.oil)
            assertEquals(panel.landHistory.records.last().price, panel.currentPrices.land)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            party.component.closeExchangePanel()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
            assertFalse(party.component.paused.value)
        }
    }

    @Test
    fun `buying oil and land on the live engine updates balance and stock and enqueues success messages`() {
        withLiveParty { party ->
            party.component.openExchangePanel()

            // Нефть: 250 баррелей по текущей цене живого снимка.
            val beforeOil = party.engine.state.value
            val oilIntent = EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 250.0)
            party.component.selectExchangeAsset(StockAsset.OIL)
            val oilStep = assertNotNull(party.component.exchangePanel.value)
            assertEquals(ExchangeMessages.ASK_BARRELS, oilStep.purchaseQuestion)
            assertEquals("Сколько баррелей:", oilStep.purchaseQuestion)
            assertEquals("", oilStep.amount)
            assertFalse(oilStep.canConfirm)
            party.component.updateExchangeAmount("250")
            val filledOilStep = assertNotNull(party.component.exchangePanel.value)
            assertTrue(filledOilStep.canConfirm)
            assertEquals(oilIntent, filledOilStep.toIntent())
            assertSame(beforeOil, party.engine.state.value, "opening and filling the step must not change the snapshot")

            party.component.confirmExchangeOperation()

            val afterOil = party.engine.state.value
            val oilCost = MoneyMath.multiplyBy(beforeOil.world.globalOilPrice, BigDecimal.valueOf(250L))
            assertEquals(MoneyMath.normalize(beforeOil.player.balance - oilCost), afterOil.player.balance)
            assertEquals(beforeOil.estate.oil + 250.0, afterOil.estate.oil)
            assertEquals(beforeOil.estate.land, afterOil.estate.land)
            val oilMessage = assertNotNull(party.component.message.value)
            assertEquals(EstateOperationMessages.accepted(oilIntent, afterOil), oilMessage)
            assertNull(oilMessage.title)
            assertEquals("Куплено: 250 баррелей", oilMessage.line)
            val afterOilPanel = assertNotNull(party.component.exchangePanel.value, "the window stays open")
            assertNull(afterOilPanel.purchaseAsset, "the step closes after confirmation")
            assertEquals("", afterOilPanel.amount)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            party.component.confirmCurrentMessage()

            assertNull(party.component.message.value)
            assertNotNull(party.component.exchangePanel.value, "the window stays open after the message")
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)

            // Земля: 25 акров по текущей цене нового снимка после первой сделки.
            val beforeLand = party.engine.state.value
            val landIntent = EstateTradeIntent.BuyStockAsset(StockAsset.LAND, 25.0)
            party.component.selectExchangeAsset(StockAsset.LAND)
            val landStep = assertNotNull(party.component.exchangePanel.value)
            assertEquals(ExchangeMessages.ASK_ACRES, landStep.purchaseQuestion)
            assertEquals("Сколько акров:", landStep.purchaseQuestion)
            assertEquals("", landStep.amount)
            party.component.updateExchangeAmount("25")
            assertEquals(landIntent, assertNotNull(party.component.exchangePanel.value).toIntent())

            party.component.confirmExchangeOperation()

            val afterLand = party.engine.state.value
            val landCost = MoneyMath.multiplyBy(beforeLand.world.landPrice, BigDecimal.valueOf(25L))
            assertEquals(MoneyMath.normalize(beforeLand.player.balance - landCost), afterLand.player.balance)
            assertEquals(beforeLand.estate.land + 25.0, afterLand.estate.land)
            assertEquals(beforeLand.estate.oil, afterLand.estate.oil)
            val landMessage = assertNotNull(party.component.message.value)
            assertEquals(EstateOperationMessages.accepted(landIntent, afterLand), landMessage)
            assertNull(landMessage.title)
            assertEquals("Куплено: 25 акров", landMessage.line)
            val afterLandPanel = assertNotNull(party.component.exchangePanel.value)
            assertNull(afterLandPanel.purchaseAsset)
            assertEquals("", afterLandPanel.amount)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            party.component.confirmCurrentMessage()
            party.component.closeExchangePanel()

            assertNull(party.component.exchangePanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), party.ticker.calls)
            assertFalse(party.component.paused.value)
        }
    }

    @Test
    fun `insufficient funds rejection on the live engine leaves the snapshot untouched and shows canonical sorry`() {
        withLiveParty { party ->
            party.component.openExchangePanel()
            val before = party.engine.state.value

            StockAsset.entries.forEach { asset ->
                val price = when (asset) {
                    StockAsset.OIL -> before.world.globalOilPrice
                    StockAsset.LAND -> before.world.landPrice
                }
                // Количество, стоимость которого строго превышает баланс живого снимка.
                val quantity = before.player.balance.divide(price, 0, RoundingMode.DOWN).toLong() + 1L
                val cost = MoneyMath.multiplyBy(price, BigDecimal.valueOf(quantity))
                assertTrue(cost > before.player.balance, "asset $asset: cost $cost must exceed ${before.player.balance}")

                party.component.selectExchangeAsset(asset)
                party.component.updateExchangeAmount(quantity.toString())

                val step = assertNotNull(party.component.exchangePanel.value)
                val intent = EstateTradeIntent.BuyStockAsset(asset, quantity.toDouble())
                assertTrue(step.canConfirm, "UI must not pre-check the balance for $asset")
                assertEquals(intent, step.toIntent())

                party.component.confirmExchangeOperation()

                assertSame(before, party.engine.state.value, "rejection for $asset must not change the snapshot")
                val message = assertNotNull(party.component.message.value, "rejection for $asset joins the queue")
                assertEquals(
                    EstateOperationMessages.rejected(intent, EstateTradeRejectionReason.INSUFFICIENT_FUNDS),
                    message,
                )
                assertEquals(EstateMessages.SORRY, message.title)
                assertEquals("Простите", message.title)
                assertEquals("", message.line)
                val panel = assertNotNull(party.component.exchangePanel.value, "window stays open for $asset")
                assertNull(panel.purchaseAsset)
                assertEquals("", panel.amount)
                assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

                party.component.confirmCurrentMessage()

                assertNull(party.component.message.value)
                assertNotNull(party.component.exchangePanel.value)
                assertTrue(party.component.paused.value)
            }

            assertSame(before, party.engine.state.value, "no rejection changed the snapshot")
        }
    }

    @Test
    fun `non positive amount rejection belongs to the live engine contract while the window blocks it before the engine`() {
        val nonPositiveIntents = listOf(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 0.0),
            EstateTradeIntent.BuyStockAsset(StockAsset.LAND, -1.0),
        )
        withLiveParty { party ->
            val before = party.engine.state.value
            nonPositiveIntents.forEach { intent ->
                assertEquals(
                    EstateTradeResult.Rejected(EstateTradeRejectionReason.NON_POSITIVE_AMOUNT),
                    party.engine.trade(intent),
                    "live engine rejects non-positive stock purchases: $intent",
                )
                assertSame(before, party.engine.state.value, "non-positive rejection must not change the snapshot")
            }
            assertEquals(
                EstateMessages.SORRY,
                EstateOperationMessages
                    .rejected(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 0.0), EstateTradeRejectionReason.NON_POSITIVE_AMOUNT)
                    .title,
            )

            party.component.openExchangePanel()
            party.component.selectExchangeAsset(StockAsset.OIL)
            listOf("", "   ", "abc", "0", "-5", "+5", "1.5", "1,5", "9223372036854775808").forEach { input ->
                party.component.updateExchangeAmount(input)
                val panel = assertNotNull(party.component.exchangePanel.value, "input: $input")
                assertEquals(StockAsset.OIL, panel.purchaseAsset, "input: $input")
                assertEquals(input, panel.amount, "input: $input")
                assertNull(panel.parsedQuantity, "input: $input")
                assertFalse(panel.canConfirm, "input: $input")
                assertNull(panel.toIntent(), "input: $input")

                party.component.confirmExchangeOperation()

                assertSame(before, party.engine.state.value, "input: $input must not call the engine")
                assertNull(party.component.message.value, "input: $input must not enqueue a message")
                val unchanged = assertNotNull(party.component.exchangePanel.value, "input: $input")
                assertEquals(StockAsset.OIL, unchanged.purchaseAsset, "input: $input")
                assertEquals(input, unchanged.amount, "input: $input")
            }
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
        }
    }

    @Test
    fun `cancelling the purchase step on the live party keeps the snapshot and queue untouched`() {
        withLiveParty { party ->
            party.component.openExchangePanel()
            party.component.selectExchangeAsset(StockAsset.LAND)
            party.component.updateExchangeAmount("25")
            val before = party.engine.state.value
            assertEquals(ExchangeMessages.ASK_ACRES, assertNotNull(party.component.exchangePanel.value).purchaseQuestion)

            party.component.cancelExchangeStep()

            val panel = assertNotNull(party.component.exchangePanel.value, "the window stays open")
            assertNull(panel.purchaseAsset)
            assertNull(panel.purchaseQuestion)
            assertEquals("", panel.amount)
            assertFalse(panel.canConfirm)
            assertNull(panel.toIntent())
            assertSame(before, party.engine.state.value)
            assertNull(party.component.message.value)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
        }
    }

    @Test
    fun `manual pause survives opening and closing the live exchange window`() {
        withLiveParty { party ->
            party.component.togglePause()
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            assertTrue(party.component.paused.value)

            party.component.openExchangePanel()
            assertNotNull(party.component.exchangePanel.value)
            assertTrue(party.component.paused.value)

            party.component.closeExchangePanel()
            assertNull(party.component.exchangePanel.value)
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
    fun `live party keeps exchange exclusive with estate bank secretary and message priority`() {
        withLiveParty { party ->
            val before = party.engine.state.value

            party.component.openEstatePanel()
            assertNotNull(party.component.estatePanel.value)
            party.component.openExchangePanel()
            assertNull(party.component.exchangePanel.value, "F3 must be a no-op while the estate panel is open")
            assertNotNull(party.component.estatePanel.value)
            assertSame(before, party.engine.state.value)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
            party.component.closeEstatePanel()

            party.component.openBankPanel()
            assertNotNull(party.component.bankPanel.value)
            party.component.openExchangePanel()
            assertNull(party.component.exchangePanel.value, "F3 must be a no-op while the bank panel is open")
            assertNotNull(party.component.bankPanel.value)
            assertSame(before, party.engine.state.value)
            party.component.closeBankPanel()

            party.component.openSecretaryPanel()
            assertNotNull(party.component.secretaryPanel.value)
            party.component.openExchangePanel()
            assertNull(party.component.exchangePanel.value, "F3 must be a no-op while the secretary window is open")
            assertNotNull(party.component.secretaryPanel.value)
            assertSame(before, party.engine.state.value)
            party.component.closeSecretaryPanel()

            party.component.openExchangePanel()
            val exchange = assertNotNull(party.component.exchangePanel.value)
            assertSame(before, party.engine.state.value)
            party.component.openBankPanel()
            party.component.openEstatePanel()
            party.component.openSecretaryPanel()
            party.component.openExchangePanel()
            assertNull(party.component.bankPanel.value, "the bank panel must not open over the exchange window")
            assertNull(party.component.estatePanel.value, "the estate panel must not open over the exchange window")
            assertNull(party.component.secretaryPanel.value, "the secretary window must not open over the exchange window")
            assertSame(exchange, party.component.exchangePanel.value)
            assertSame(before, party.engine.state.value)
            val callsWithExchangeOpen = listOf(
                TickerCall.PAUSE, TickerCall.RESUME,
                TickerCall.PAUSE, TickerCall.RESUME,
                TickerCall.PAUSE, TickerCall.RESUME,
                TickerCall.PAUSE,
            )
            assertEquals(callsWithExchangeOpen, party.ticker.calls)
            assertTrue(party.component.paused.value)

            advanceTo(party.engine, FEBRUARY_1)

            val closed = party.engine.state.value
            val message = assertNotNull(party.component.message.value, "month close report has priority")
            assertNotNull(message.payoutReport)
            assertNotNull(party.component.exchangePanel.value, "the message stays above the open exchange window")
            assertEquals(callsWithExchangeOpen, party.ticker.calls, "message joins the open hold without a second pause")

            party.component.openBankPanel()
            party.component.openEstatePanel()
            party.component.openSecretaryPanel()
            party.component.openExchangePanel()
            assertNull(party.component.bankPanel.value)
            assertNull(party.component.estatePanel.value)
            assertNull(party.component.secretaryPanel.value)
            assertNotNull(party.component.message.value)
            assertNotNull(party.component.exchangePanel.value)

            party.component.confirmCurrentMessage()

            assertNull(party.component.message.value)
            val panel = assertNotNull(party.component.exchangePanel.value, "the exchange window stays open")
            assertEquals(
                closed.world.oilPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                panel.oilHistory.records.map { record -> record.price },
            )
            assertEquals(
                closed.world.landPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                panel.landHistory.records.map { record -> record.price },
            )
            assertTrue(party.component.paused.value, "the open window keeps the hold after the last message")
            assertEquals(callsWithExchangeOpen, party.ticker.calls)

            party.component.closeExchangePanel()

            assertNull(party.component.exchangePanel.value)
            assertEquals(callsWithExchangeOpen + TickerCall.RESUME, party.ticker.calls)
            assertFalse(party.component.paused.value)
        }
    }

    @Test
    fun `purchase result joins the unified queue behind the open month report`() {
        withLiveParty { party ->
            party.component.openExchangePanel()
            advanceTo(party.engine, FEBRUARY_1)

            val monthMessage = assertNotNull(party.component.message.value, "month close report opens the queue")
            assertNotNull(monthMessage.payoutReport)
            val beforePurchase = party.engine.state.value
            val intent = EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 250.0)

            party.component.selectExchangeAsset(StockAsset.OIL)
            party.component.updateExchangeAmount("250")
            party.component.confirmExchangeOperation()

            val afterPurchase = party.engine.state.value
            val cost = MoneyMath.multiplyBy(beforePurchase.world.globalOilPrice, BigDecimal.valueOf(250L))
            assertEquals(MoneyMath.normalize(beforePurchase.player.balance - cost), afterPurchase.player.balance)
            assertEquals(beforePurchase.estate.oil + 250.0, afterPurchase.estate.oil)
            assertEquals(monthMessage, party.component.message.value, "purchase result queues behind the open report")
            val panel = assertNotNull(party.component.exchangePanel.value, "the window stays open")
            assertNull(panel.purchaseAsset, "the step closes after confirmation")
            assertEquals("", panel.amount)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)

            party.component.confirmCurrentMessage()

            val purchaseMessage = assertNotNull(party.component.message.value, "the queued purchase result comes next")
            assertEquals(EstateOperationMessages.accepted(intent, afterPurchase), purchaseMessage)
            assertEquals("Куплено: 250 баррелей", purchaseMessage.line)
            assertNull(purchaseMessage.title)

            party.component.confirmCurrentMessage()

            assertNull(party.component.message.value)
            assertNotNull(party.component.exchangePanel.value, "the window stays open after the queue drains")
            assertTrue(party.component.paused.value)
            assertEquals(listOf(TickerCall.PAUSE), party.ticker.calls)
        }
    }

    @Test
    fun `history is not stored in the exchange component and reopening projects the latest snapshot`() {
        val historyTypes = setOf(
            World::class.java,
            BigDecimal::class.java,
            ExchangeHistoryRecordState::class.java,
            ExchangeHistoryRowState::class.java,
        )
        val historyFields = listOf(ExchangePanelComponent::class.java, PartyComponent::class.java)
            .flatMap { type ->
                type.declaredFields
                    .filter { field -> storesPriceHistory(field, historyTypes) }
                    .map { field -> "${type.simpleName}.${field.name}" }
            }
        assertEquals(
            emptyList(),
            historyFields,
            "neither the exchange component nor party coordination may keep a history collection or world prices",
        )
        val contentStateFields = ExchangePanelContent::class.java.declaredFields
            .filter { field -> !Modifier.isStatic(field.modifiers) }
            .map { field -> field.name }
        assertEquals(emptyList(), contentStateFields, "ExchangePanelContent must stay stateless")

        withLiveParty { party ->
            party.component.openExchangePanel()
            val first = assertNotNull(party.component.exchangePanel.value)
            assertEquals(listOf("1"), first.oilHistory.records.map { record -> record.month })

            party.component.closeExchangePanel()
            assertNull(party.component.exchangePanel.value)

            advanceTo(party.engine, FEBRUARY_1)

            assertNull(
                party.component.exchangePanel.value,
                "a snapshot publication while closed must not retain or reopen the window",
            )
            val closed = party.engine.state.value
            assertEquals(2, closed.world.oilPriceHistory.size)
            assertEquals(2, closed.world.landPriceHistory.size)
            val monthMessage = assertNotNull(
                party.component.message.value,
                "a message blocks reopening until it is confirmed",
            )
            assertNotNull(monthMessage.payoutReport)
            party.component.confirmCurrentMessage()
            assertNull(party.component.message.value)

            party.component.openExchangePanel()

            val reopened = assertNotNull(party.component.exchangePanel.value)
            assertEquals(listOf("1", "2"), reopened.oilHistory.records.map { record -> record.month })
            assertEquals(listOf("1", "2"), reopened.landHistory.records.map { record -> record.month })
            assertEquals(
                closed.world.oilPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                reopened.oilHistory.records.map { record -> record.price },
            )
            assertEquals(
                closed.world.landPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                reopened.landHistory.records.map { record -> record.price },
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closed.world.globalOilPrice),
                reopened.currentPrices.oil,
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closed.world.landPrice),
                reopened.currentPrices.land,
            )
        }
    }

    private fun advanceTo(engine: GameEngine, target: LocalDate) {
        val days = ChronoUnit.DAYS.between(engine.state.value.date, target).toInt()
        require(days > 0) { "target $target must be after ${engine.state.value.date}" }
        repeat(days) { engine.advance(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS) }
        assertEquals(target, engine.state.value.date)
    }

    private fun drainMessages(component: PartyComponent): List<PartyMessage> {
        val messages = mutableListOf<PartyMessage>()
        var guard = 0
        while (true) {
            val current = component.message.value ?: break
            messages += current
            component.confirmCurrentMessage()
            guard += 1
            check(guard <= MESSAGES_GUARD) { "message queue did not drain" }
        }
        return messages
    }

    private fun storesPriceHistory(field: Field, historyTypes: Set<Class<*>>): Boolean =
        mentionsPriceHistory(field.genericType, historyTypes)

    private fun mentionsPriceHistory(type: Type?, historyTypes: Set<Class<*>>): Boolean {
        when (type) {
            null -> return false
            is Class<*> -> return !Function::class.java.isAssignableFrom(type) &&
                (
                    historyTypes.any { historyType -> historyType.isAssignableFrom(type) } ||
                        Collection::class.java.isAssignableFrom(type) ||
                        Map::class.java.isAssignableFrom(type) ||
                        type.isArray
                    )

            is ParameterizedType -> {
                val rawType = type.rawType
                if (rawType is Class<*> && Function::class.java.isAssignableFrom(rawType)) {
                    return false
                }
                return mentionsPriceHistory(rawType, historyTypes) ||
                    type.actualTypeArguments.any { argument -> mentionsPriceHistory(argument, historyTypes) }
            }

            is WildcardType -> return type.upperBounds.any { bound -> mentionsPriceHistory(bound, historyTypes) } ||
                type.lowerBounds.any { bound -> mentionsPriceHistory(bound, historyTypes) }

            is GenericArrayType -> return true
            else -> return false
        }
    }

    private class LiveParty(
        val ticker: PartyTestTicker,
        val engine: GameEngine,
        val component: PartyComponent,
    )

    /**
     * Живая партия с фиксированным источником: старт и все закрытия месяца идут по
     * одному `SeededRandomSource(seed = 42)`, scope снимается в `finally`.
     */
    private fun withLiveParty(block: (LiveParty) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val random = SeededRandomSource(seed = SEED)
            val start = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), random)
            val ticker = PartyTestTicker()
            val engine = GameEngine(scope = scope, session = start, random = random, ticker = ticker)
            val component = PartyComponent(engine = engine, ticker = ticker, scope = scope)
            block(LiveParty(ticker = ticker, engine = engine, component = component))
        } finally {
            scope.cancel()
        }
    }

    private companion object {
        /** Единое зерно старта и месячных расчётов живого движка. */
        const val SEED: Long = 42L

        /** Страховка от зацикливания дренажа очереди сообщений в кейсе. */
        const val MESSAGES_GUARD: Int = 32

        val FEBRUARY_1: LocalDate = LocalDate.of(2000, 2, 1)
    }
}
