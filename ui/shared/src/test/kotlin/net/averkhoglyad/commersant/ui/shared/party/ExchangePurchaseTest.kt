package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Шаг покупки окна биржи и применение сделки (`game/exchange-ui`, требования «Шаг
 * покупки», «Вызов сделки», «Сообщение результата сделки»; design `add-exchange-ui`
 * §«Компонент окна»): «Купить» у нефти/земли открывает единственный шаг с каноническим
 * вопросом, положительное целое количество, ровно один вызов
 * `engine.trade(BuyStockAsset(asset, amount))`, сообщение единой очереди через
 * [EstateOperationMessages], отказ не меняет снимок, окно остаётся открытым.
 */
class ExchangePurchaseTest {

    // Компонент окна без PartyComponent: шаг, отмена, вызов сделки и сообщения.

    @Test
    fun `intents before opening the window are no-ops`() {
        withExchangeComponent { component, engine, trades, messages ->
            val before = engine.state.value

            component.selectExchangeAsset(StockAsset.OIL)
            component.updateExchangeAmount("250")
            component.cancelExchangeStep()
            component.confirmExchangeOperation()

            assertNull(component.exchangePanel.value)
            assertSame(before, engine.state.value)
            assertEquals(emptyList(), trades)
            assertEquals(emptyList(), messages)
        }
    }

    @Test
    fun `buying oil opens exactly one purchase step with the canonical question and clears the amount`() {
        withExchangeComponent { component, engine, trades, messages ->
            component.openExchangePanel()
            val snapshot = engine.state.value

            component.selectExchangeAsset(StockAsset.OIL)

            val oil = assertNotNull(component.exchangePanel.value)
            assertEquals(StockAsset.OIL, oil.purchaseAsset)
            assertEquals(ExchangeMessages.ASK_BARRELS, oil.purchaseQuestion)
            assertEquals("Сколько баррелей:", oil.purchaseQuestion)
            assertEquals("", oil.amount)
            assertNull(oil.parsedQuantity)
            assertFalse(oil.canConfirm)
            assertNull(oil.toIntent())
            assertSame(snapshot, engine.state.value)

            component.updateExchangeAmount("100")
            component.selectExchangeAsset(StockAsset.LAND)

            val land = assertNotNull(component.exchangePanel.value)
            assertEquals(StockAsset.LAND, land.purchaseAsset)
            assertEquals(ExchangeMessages.ASK_ACRES, land.purchaseQuestion)
            assertEquals("Сколько акров:", land.purchaseQuestion)
            assertEquals("", land.amount, "replacing the step clears the amount")
            assertFalse(land.canConfirm)
            assertSame(snapshot, engine.state.value)
            assertEquals(emptyList(), trades)
            assertEquals(emptyList(), messages)
        }
    }

    @Test
    fun `invalid quantities keep confirmation disabled and never call the trade`() {
        withExchangeComponent { component, engine, trades, messages ->
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.OIL)
            val before = engine.state.value

            listOf("", "   ", "abc", "0", "-5", "+5", "1.5", "1,5").forEach { input ->
                component.updateExchangeAmount(input)
                component.confirmExchangeOperation()

                val panel = assertNotNull(component.exchangePanel.value, "input: $input")
                assertEquals(StockAsset.OIL, panel.purchaseAsset, "input: $input")
                assertEquals(input, panel.amount, "input: $input")
                assertNull(panel.parsedQuantity, "input: $input")
                assertFalse(panel.canConfirm, "input: $input")
                assertNull(panel.toIntent(), "input: $input")
            }

            assertSame(before, engine.state.value)
            assertEquals(emptyList(), trades, "a disabled confirmation must not call the trade")
            assertEquals(emptyList(), messages)
        }
    }

    @Test
    fun `cancel closes the step clears the amount and keeps the snapshot and queue untouched`() {
        withExchangeComponent { component, engine, trades, messages ->
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.LAND)
            component.updateExchangeAmount("25")
            val before = engine.state.value

            component.cancelExchangeStep()

            val panel = assertNotNull(component.exchangePanel.value, "the window stays open")
            assertNull(panel.purchaseAsset)
            assertNull(panel.purchaseQuestion)
            assertEquals("", panel.amount)
            assertFalse(panel.canConfirm)
            assertNull(panel.toIntent())
            assertSame(before, engine.state.value)
            assertEquals(emptyList(), trades)
            assertEquals(emptyList(), messages)

            component.cancelExchangeStep()

            assertEquals(panel, component.exchangePanel.value, "cancelling a closed step is a no-op")

            component.selectExchangeAsset(StockAsset.LAND)

            val reopened = assertNotNull(component.exchangePanel.value)
            assertEquals(StockAsset.LAND, reopened.purchaseAsset)
            assertEquals("", reopened.amount, "reopening the step clears the amount")
        }
    }

    @Test
    fun `confirming oil purchase calls trade once closes the step and keeps the window open`() {
        withExchangeComponent { component, engine, trades, messages ->
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.OIL)
            component.updateExchangeAmount("250")
            val before = engine.state.value
            assertTrue(assertNotNull(component.exchangePanel.value).canConfirm)
            val expectedIntent: EstateTradeIntent = EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 250.0)

            component.confirmExchangeOperation()

            assertEquals(listOf(expectedIntent), trades, "exactly one trade call with the built intent")
            val after = engine.state.value
            assertEquals(BigDecimal("42500.00"), after.player.balance)
            assertEquals(before.estate.oil + 250.0, after.estate.oil)
            assertEquals(450.0, after.estate.oil)
            assertEquals(before.estate.land, after.estate.land, "no sale of land")
            val panel = assertNotNull(component.exchangePanel.value, "the window stays open")
            assertNull(panel.purchaseAsset, "the step closes after confirmation")
            assertEquals("", panel.amount)
            val message = messages.single()
            assertEquals(EstateOperationMessages.accepted(expectedIntent, after), message)
            assertNull(message.title)
            assertEquals("Куплено: 250 баррелей", message.line)

            component.confirmExchangeOperation()

            assertEquals(listOf(expectedIntent), trades, "a repeated confirmation without a step calls nothing")
            assertEquals(listOf(message), messages)
            assertSame(after, engine.state.value)
        }
    }

    @Test
    fun `buying land names the purchase asset and whole quantity in the accepted message`() {
        withExchangeComponent { component, engine, trades, messages ->
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.LAND)
            component.updateExchangeAmount("25")
            val before = engine.state.value
            val expectedIntent: EstateTradeIntent = EstateTradeIntent.BuyStockAsset(StockAsset.LAND, 25.0)

            component.confirmExchangeOperation()

            assertEquals(listOf(expectedIntent), trades)
            val after = engine.state.value
            assertEquals(BigDecimal("43750.00"), after.player.balance)
            assertEquals(100.0, after.estate.land)
            assertEquals(before.estate.oil, after.estate.oil, "no sale of oil")
            val message = messages.single()
            assertEquals(EstateOperationMessages.accepted(expectedIntent, after), message)
            assertNull(message.title)
            assertEquals("Куплено: 25 акров", message.line)
            assertNull(assertNotNull(component.exchangePanel.value).purchaseAsset)
        }
    }

    @Test
    fun `insufficient funds and non positive amount rejections show canonical sorry without second line`() {
        listOf(
            EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
            EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
        ).forEach { reason ->
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val session = freshSession()
                val snapshot = MutableStateFlow(session)
                val trades = mutableListOf<EstateTradeIntent>()
                val messages = mutableListOf<PartyMessage>()
                val component = ExchangePanelComponent(
                    snapshot = snapshot,
                    scope = scope,
                    trade = { intent ->
                        trades += intent
                        EstateTradeResult.Rejected(reason)
                    },
                    enqueue = { enqueued -> messages += enqueued },
                )
                component.openExchangePanel()
                component.selectExchangeAsset(StockAsset.OIL)
                component.updateExchangeAmount("250")
                val before = snapshot.value

                component.confirmExchangeOperation()

                assertEquals(
                    listOf<EstateTradeIntent>(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 250.0)),
                    trades,
                    "reason: $reason",
                )
                assertSame(before, snapshot.value, "rejection $reason must not change the snapshot")
                val message = messages.single()
                assertEquals(EstateMessages.SORRY, message.title, "reason: $reason")
                assertEquals("Простите", message.title, "reason: $reason")
                assertEquals("", message.line, "reason: $reason carries no second line")
                val panel = assertNotNull(component.exchangePanel.value, "window stays open for $reason")
                assertNull(panel.purchaseAsset, "step closes after $reason")
                assertEquals("", panel.amount, "amount clears after $reason")
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun `snapshot publication keeps the open step and entered amount while refreshing the history`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val first = freshSession()
            val second = first.copy(
                world = first.world.withNewMonthPrices(
                    landPrice = BigDecimal("260.00"),
                    oilPrice = BigDecimal("31.00"),
                ),
            )
            val snapshot = MutableStateFlow(first)
            val messages = mutableListOf<PartyMessage>()
            val component = ExchangePanelComponent(
                snapshot = snapshot,
                scope = scope,
                trade = { error("snapshot publication must not trade") },
                enqueue = { enqueued -> messages += enqueued },
            )
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.OIL)
            component.updateExchangeAmount("250")

            snapshot.value = second

            val panel = assertNotNull(component.exchangePanel.value)
            assertEquals(StockAsset.OIL, panel.purchaseAsset, "the open step survives a snapshot publication")
            assertEquals("250", panel.amount, "the entered amount survives a snapshot publication")
            assertTrue(panel.canConfirm)
            assertEquals(
                listOf("1", "2"),
                panel.oilHistory.records.map { record -> record.month },
                "the history projection follows the new snapshot",
            )
            assertEquals(emptyList(), messages)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `closing the window with an open step clears the step and reopening starts without it`() {
        withExchangeComponent { component, engine, trades, messages ->
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.OIL)
            component.updateExchangeAmount("250")
            val before = engine.state.value

            component.closeExchangePanel()

            assertNull(component.exchangePanel.value)

            component.openExchangePanel()

            val reopened = assertNotNull(component.exchangePanel.value)
            assertNull(reopened.purchaseAsset)
            assertEquals("", reopened.amount)
            assertFalse(reopened.canConfirm)
            assertSame(before, engine.state.value)
            assertEquals(emptyList(), trades)
            assertEquals(emptyList(), messages)
        }
    }

    // Координация партии: сценарии `game/exchange-ui` на фиксируемом движке.

    @Test
    fun `buying oil opens exactly one purchase step with the canonical question and keeps the snapshot`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            val snapshot = component.state.value

            component.selectExchangeAsset(StockAsset.OIL)

            val panel = assertNotNull(component.exchangePanel.value)
            assertEquals(StockAsset.OIL, panel.purchaseAsset)
            assertEquals(ExchangeMessages.ASK_BARRELS, panel.purchaseQuestion)
            assertEquals("Сколько баррелей:", panel.purchaseQuestion)
            assertEquals("", panel.amount)
            assertFalse(panel.canConfirm)
            assertNull(panel.toIntent())
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `invalid quantity blocks confirmation and never calls the trade`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.OIL)
            val snapshot = component.state.value

            listOf("", "abc", "1.5", "0", "-5").forEach { input ->
                component.updateExchangeAmount(input)
                component.confirmExchangeOperation()

                assertSame(snapshot, component.state.value, "input: $input")
                assertNull(component.message.value, "input: $input")
                val panel = assertNotNull(component.exchangePanel.value, "input: $input")
                assertEquals(StockAsset.OIL, panel.purchaseAsset, "input: $input")
                assertEquals(input, panel.amount, "input: $input")
                assertFalse(panel.canConfirm, "input: $input")
            }
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    @Test
    fun `cancelling the step closes it clears the amount and keeps the window and snapshot`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.LAND)
            component.updateExchangeAmount("25")
            val snapshot = component.state.value
            val callsAtOpen = harness.ticker.calls.toList()

            component.cancelExchangeStep()

            val panel = assertNotNull(component.exchangePanel.value)
            assertNull(panel.purchaseAsset)
            assertEquals("", panel.amount)
            assertFalse(panel.canConfirm)
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertEquals(callsAtOpen, harness.ticker.calls)
        }
    }

    @Test
    fun `successful oil purchase updates balance and stock closes the step and keeps the window open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.OIL)
            component.updateExchangeAmount("250")
            val before = component.state.value
            assertTrue(assertNotNull(component.exchangePanel.value).canConfirm)
            val expectedIntent = EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 250.0)

            component.confirmExchangeOperation()

            val after = component.state.value
            assertEquals(BigDecimal("42500.00"), after.player.balance)
            assertEquals(before.estate.oil + 250.0, after.estate.oil)
            assertEquals(before.estate.land, after.estate.land)
            val message = assertNotNull(component.message.value)
            assertEquals(EstateOperationMessages.accepted(expectedIntent, after), message)
            assertNull(message.title)
            assertEquals("Куплено: 250 баррелей", message.line)
            val panel = assertNotNull(component.exchangePanel.value, "the window stays open")
            assertNull(panel.purchaseAsset, "the step closes after confirmation")
            assertEquals("", panel.amount)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)

            component.confirmCurrentMessage()

            assertNull(component.message.value)
            assertNotNull(component.exchangePanel.value, "the window stays open after the message")
            assertTrue(component.paused.value, "the open window keeps the hold interval")

            component.closeExchangePanel()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), harness.ticker.calls)
        }
    }

    @Test
    fun `buying land opens the land question and successful purchase credits land stock`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            val snapshot = component.state.value

            component.selectExchangeAsset(StockAsset.LAND)

            val step = assertNotNull(component.exchangePanel.value)
            assertEquals(StockAsset.LAND, step.purchaseAsset)
            assertEquals(ExchangeMessages.ASK_ACRES, step.purchaseQuestion)
            assertEquals("Сколько акров:", step.purchaseQuestion)
            assertSame(snapshot, component.state.value)

            component.updateExchangeAmount("25")
            component.confirmExchangeOperation()

            val after = component.state.value
            assertEquals(BigDecimal("43750.00"), after.player.balance)
            assertEquals(100.0, after.estate.land)
            assertEquals(snapshot.estate.oil, after.estate.oil)
            val message = assertNotNull(component.message.value)
            assertEquals("Куплено: 25 акров", message.line)
            assertNull(message.title)
            assertNull(assertNotNull(component.exchangePanel.value).purchaseAsset)
        }
    }

    @Test
    fun `insufficient funds rejection keeps the snapshot shows canonical sorry and keeps the window open`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            component.openExchangePanel()
            component.selectExchangeAsset(StockAsset.OIL)
            // 1667 * 30.00 = 50010.00 > баланс фикстуры 50000.00.
            component.updateExchangeAmount("1667")
            val before = component.state.value
            val step = assertNotNull(component.exchangePanel.value)
            assertTrue(step.canConfirm, "UI must not pre-check the balance")
            assertEquals(
                EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 1667.0),
                step.toIntent(),
                "UI builds the intent without balance checks",
            )

            component.confirmExchangeOperation()

            assertSame(before, component.state.value, "a rejection must not change the snapshot")
            val message = assertNotNull(component.message.value)
            assertEquals(
                EstateOperationMessages.rejected(
                    EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 1667.0),
                    EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
                ),
                message,
            )
            assertEquals(EstateMessages.SORRY, message.title)
            assertEquals("Простите", message.title)
            assertEquals("", message.line, "insufficient funds refusal has no second line")
            val panel = assertNotNull(component.exchangePanel.value, "the window stays open after a rejection")
            assertNull(panel.purchaseAsset, "the step closes after a rejection")
            assertEquals("", panel.amount)
            assertEquals(listOf(TickerCall.PAUSE), harness.ticker.calls)
        }
    }

    private fun freshSession(): GameSession =
        startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))

    /**
     * Кейс владеет scope, движком на фикстуре [createEstateEngine] и записывает
     * интенты, переданные компонентом в движок, и сообщения в общую очередь.
     */
    private fun withExchangeComponent(
        block: (
            ExchangePanelComponent,
            GameEngine,
            MutableList<EstateTradeIntent>,
            MutableList<PartyMessage>,
        ) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val engine = createEstateEngine(scope)
            val trades = mutableListOf<EstateTradeIntent>()
            val messages = mutableListOf<PartyMessage>()
            val component = ExchangePanelComponent(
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
