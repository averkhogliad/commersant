package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Панель имущества без Decompose и тикера: состояние шага, торговая операция поверх
 * движка и сообщение результата из снапшота в общую очередь
 * (design `refactor-party-machinery` D3, ADR 0010 §3.2, §3.4). Интервал удержания
 * компоненту неизвестен — паузу синхронизирует координация партии.
 */
class EstatePanelComponentTest {

    @Test
    fun `starts closed and intents before opening are no-ops`() {
        withComponent { component, engine, messages ->
            val before = engine.state.value

            component.selectEstateAsset(EstateAsset.LAND)
            component.updateEstateAmount("10")
            component.cancelEstateStep()
            component.confirmEstateOperation()

            assertNull(component.estatePanel.value, "intents before opening must not create the panel")
            assertSame(before, engine.state.value)
            assertEquals(emptyList(), messages)
        }
    }

    @Test
    fun `opening and closing the panel keep the default state`() {
        withComponent { component, _, _ ->
            component.openEstatePanel()

            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset)
            assertEquals("", panel.amount)
            assertFalse(panel.canConfirm)

            component.openEstatePanel()

            assertEquals(panel, component.estatePanel.value, "the second open is a no-op")

            component.closeEstatePanel()

            assertNull(component.estatePanel.value)

            component.closeEstatePanel()

            assertNull(component.estatePanel.value, "the second close is a no-op")
        }
    }

    @Test
    fun `selection opens and replaces the step and clears the amount`() {
        withComponent { component, _, _ ->
            component.openEstatePanel()
            component.updateEstateAmount("10")

            component.selectEstateAsset(EstateAsset.CAR)

            val car = assertNotNull(component.estatePanel.value)
            assertEquals(EstateAsset.CAR, car.asset)
            assertEquals("", car.amount, "the opened step clears the amount")

            component.updateEstateAmount("25")
            component.selectEstateAsset(EstateAsset.LAND)

            val land = assertNotNull(component.estatePanel.value)
            assertEquals(EstateAsset.LAND, land.asset)
            assertEquals("", land.amount, "replacing the step clears the amount")
        }
    }

    @Test
    fun `cancel closes the step clears the amount and keeps the panel open`() {
        withComponent { component, _, _ ->
            component.openEstatePanel()
            component.cancelEstateStep()

            assertEquals(
                EstatePanelState(),
                component.estatePanel.value,
                "cancelling an unopened step is a no-op",
            )

            component.selectEstateAsset(EstateAsset.OIL)
            component.updateEstateAmount("100")
            component.cancelEstateStep()

            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset)
            assertEquals("", panel.amount)
        }
    }

    @Test
    fun `confirmation without an intent never calls the engine`() {
        withComponent { component, engine, messages ->
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.OIL)
            val before = engine.state.value
            val panelBefore = component.estatePanel.value

            component.confirmEstateOperation()

            assertSame(before, engine.state.value, "an invalid step must not change the snapshot")
            assertEquals(emptyList(), messages, "an invalid step must not enqueue a message")
            assertEquals(panelBefore, component.estatePanel.value, "the panel state stays untouched")
        }
    }

    @Test
    fun `accepted asset sale updates the snapshot and enqueues the accepted message named by sold key`() {
        withComponent { component, engine, messages ->
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.CAR)

            component.confirmEstateOperation()

            val after = engine.state.value
            assertEquals(BigDecimal("52500.00"), after.player.balance)
            assertNull(after.estate.car.key)
            assertEquals(BigDecimal("0.00"), after.estate.car.value)
            assertEquals(
                listOf(
                    EstateOperationMessages.accepted(
                        EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
                        after,
                        soldKey = "car.moskvich-412",
                    ),
                ),
                messages,
            )
            assertEquals("Продано: Москвич-412 ", messages.single().line)
            assertNull(messages.single().title)

            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after confirmation")
            assertEquals("", panel.amount)
        }
    }

    @Test
    fun `repeated asset sale is rejected as asset absent with the canonical title only`() {
        withComponent { component, engine, messages ->
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.CAR)
            component.confirmEstateOperation()
            val afterFirst = engine.state.value
            assertNull(afterFirst.estate.car.key)
            assertEquals(BigDecimal("0.00"), afterFirst.estate.car.value)

            component.selectEstateAsset(EstateAsset.CAR)
            component.confirmEstateOperation()

            assertSame(afterFirst, engine.state.value, "a rejection must not change the snapshot")
            assertEquals(2, messages.size)
            assertEquals(
                EstateOperationMessages.rejected(
                    EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
                    EstateTradeRejectionReason.ASSET_ABSENT,
                ),
                messages.last(),
            )
            assertEquals(EstateMessages.SORRY, messages.last().title)
            assertEquals("", messages.last().line)

            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after a rejection")
            assertEquals("", panel.amount)
        }
    }

    @Test
    fun `a rejected stock sale keeps the snapshot and enqueues the canonical refusal`() {
        withComponent { component, engine, messages ->
            val before = engine.state.value
            component.openEstatePanel()
            component.selectEstateAsset(EstateAsset.LAND)
            // Запас земли фикстуры — 75.0: 76 — первый недопустимый объём.
            component.updateEstateAmount("76")

            component.confirmEstateOperation()

            assertSame(before, engine.state.value, "a rejection must not change the snapshot")
            assertEquals(
                listOf(
                    EstateOperationMessages.rejected(
                        EstateTradeIntent.SellStockAsset(StockAsset.LAND, 76.0),
                        EstateTradeRejectionReason.STOCK_BOUNDS,
                    ),
                ),
                messages,
            )
            assertEquals(EstateMessages.SORRY, messages.single().title)
            assertEquals(EstateMessages.NO_LAND, messages.single().line)

            val panel = assertNotNull(component.estatePanel.value)
            assertNull(panel.asset, "the step closes after a rejection")
            assertEquals("", panel.amount)
        }
    }

    /**
     * Кейс владеет движком на фикстуре `PartyTestHarness` и записывает сообщения,
     * переданные компонентом в общую очередь.
     */
    private fun withComponent(
        block: (EstatePanelComponent, GameEngine, MutableList<PartyMessage>) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val engine = createEstateEngine(scope)
            val messages = mutableListOf<PartyMessage>()
            val component = EstatePanelComponent(engine) { enqueued -> messages += enqueued }
            block(component, engine, messages)
        } finally {
            scope.cancel()
        }
    }
}
