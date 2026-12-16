package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Окно рынка без Decompose, движка и тикера: состояние окна, no-op правила входа/выхода и
 * шаг-машина «разделы → подтверждение → страховка» (`game/market-ui`, требования «Вход в
 * окно рынка и выход», «Клавиши окна рынка»; design `add-market-purchase-ui` §«Шаг-машина
 * покупки и страховки»). Детерминированный показ и нулевая цена проверяются в
 * [MarketDisplayTest]. Применение покупки и результат в очереди — задача 2.3; интервал
 * удержания и эксклюзивность компоненту неизвестны — их синхронизирует координация
 * партии ([PartyComponent]).
 */
class MarketPanelComponentTest {

    @Test
    fun `starts closed and intents before opening are no-ops`() {
        MarketFixture().use { fixture ->
            val component = fixture.component

            assertNull(component.marketPanel.value)

            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            component.cancelMarketStep()
            component.closeMarketPanel()

            assertNull(component.marketPanel.value, "intents before opening must not create the window")
        }
    }

    @Test
    fun `opening and closing the window keep the default sections state`() {
        MarketFixture().use { fixture ->
            val component = fixture.component

            component.openMarketPanel()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketPanelContent.state(fixture.snapshot.value), panel)
            assertEquals(MarketStep.Sections, panel.step)
            assertNull(panel.selectedAsset)
            assertNull(panel.targetLevel)
            assertFalse(panel.hasOpenStep)

            component.openMarketPanel()

            assertSame(panel, component.marketPanel.value, "the second open is a no-op")

            component.closeMarketPanel()

            assertNull(component.marketPanel.value)

            component.closeMarketPanel()

            assertNull(component.marketPanel.value, "the second close is a no-op")

            component.openMarketPanel()

            val reopened = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, reopened.step, "a new opening starts from the sections")
        }
    }

    @Test
    fun `selecting a level on sections opens the confirmation step for both assets`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()

            component.selectMarketLevel(LevelAsset.CAR, 3)

            val car = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, 3), car.step)
            assertEquals(LevelAsset.CAR, car.selectedAsset)
            assertEquals(3, car.targetLevel)
            assertTrue(car.hasOpenStep)

            component.cancelMarketStep()
            component.selectMarketLevel(LevelAsset.HOUSE, 2)

            val house = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.HOUSE, 2), house.step)
            assertEquals(LevelAsset.HOUSE, house.selectedAsset)
            assertEquals(2, house.targetLevel)
        }
    }

    @Test
    fun `only levels 1 to 11 are accepted`() {
        LevelAsset.entries.forEach { asset ->
            listOf(1, 11).forEach { level ->
                MarketFixture().use { fixture ->
                    val component = fixture.component
                    component.openMarketPanel()

                    component.selectMarketLevel(asset, level)

                    assertEquals(
                        MarketStep.Confirmation(asset, level),
                        component.marketPanel.value?.step,
                        "asset: $asset, level: $level",
                    )
                }
            }

            listOf(0, 12, -1).forEach { level ->
                MarketFixture().use { fixture ->
                    val component = fixture.component
                    component.openMarketPanel()
                    val sections = component.marketPanel.value

                    component.selectMarketLevel(asset, level)

                    assertSame(
                        sections,
                        component.marketPanel.value,
                        "asset: $asset, out-of-range level: $level must be ignored",
                    )
                }
            }
        }
    }

    @Test
    fun `selection keys act only when no step is open`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
            val confirmation = component.marketPanel.value

            component.selectMarketLevel(LevelAsset.HOUSE, 2)

            assertSame(
                confirmation,
                component.marketPanel.value,
                "selection must not replace the open confirmation step",
            )

            component.confirmMarketStep()
            val insurance = component.marketPanel.value
            assertEquals(MarketStep.Insurance(LevelAsset.CAR, 3), insurance?.step)

            component.selectMarketLevel(LevelAsset.HOUSE, 2)

            assertSame(
                insurance,
                component.marketPanel.value,
                "selection must not act on the open insurance step",
            )
        }
    }

    @Test
    fun `confirmation moves to the insurance step keeping the selected position`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()

            component.confirmMarketStep()

            assertEquals(
                MarketStep.Sections,
                component.marketPanel.value?.step,
                "Enter on sections without a step is a no-op",
            )

            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Insurance(LevelAsset.CAR, 3), panel.step)
            assertEquals(LevelAsset.CAR, panel.selectedAsset)
            assertEquals(3, panel.targetLevel)
            assertTrue(panel.hasOpenStep)
        }
    }

    @Test
    fun `cancel closes only the open step and keeps the window on sections`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val sections = component.marketPanel.value

            component.cancelMarketStep()

            assertSame(sections, component.marketPanel.value, "cancelling an unopened step is a no-op")

            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.cancelMarketStep()

            val afterConfirmationCancel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, afterConfirmationCancel.step)
            assertFalse(afterConfirmationCancel.hasOpenStep)

            component.selectMarketLevel(LevelAsset.HOUSE, 2)
            component.confirmMarketStep()
            assertEquals(MarketStep.Insurance(LevelAsset.HOUSE, 2), component.marketPanel.value?.step)

            component.cancelMarketStep()

            val afterInsuranceCancel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, afterInsuranceCancel.step)
            assertFalse(afterInsuranceCancel.hasOpenStep)
        }
    }

    @Test
    fun `closing the window from any step clears the step and reopening starts from sections`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            assertEquals(MarketStep.Insurance(LevelAsset.CAR, 3), component.marketPanel.value?.step)

            component.closeMarketPanel()

            assertNull(component.marketPanel.value)

            component.openMarketPanel()

            val reopened = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, reopened.step)
            assertFalse(reopened.hasOpenStep)
        }
    }

    @Test
    fun `insurance flag comes from snapshot and updates on publication and reopen`() {
        val first = allLevelsPricedSession().let { session ->
            session.copy(
                estate = session.estate.copy(
                    carInsurance = session.estate.carInsurance.copy(insured = true),
                    houseInsurance = session.estate.houseInsurance.copy(insured = false),
                ),
            )
        }
        val second = first.copy(
            estate = first.estate.copy(
                carInsurance = first.estate.carInsurance.copy(insured = false),
                houseInsurance = first.estate.houseInsurance.copy(insured = true),
            ),
        )
        MarketFixture(first).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()

            val panel = assertNotNull(component.marketPanel.value)
            assertTrue(panel.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_FACT_LABEL, panel.sections.car.insuranceLabel)
            assertEquals(MarketMessages.INSURANCE_INSURED, panel.sections.car.insuranceStatus)
            assertFalse(panel.sections.house.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, panel.sections.house.insuranceStatus)

            fixture.snapshot.value = second

            val updated = assertNotNull(component.marketPanel.value)
            assertFalse(updated.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, updated.sections.car.insuranceStatus)
            assertTrue(updated.sections.house.insured)
            assertEquals(MarketMessages.INSURANCE_INSURED, updated.sections.house.insuranceStatus)

            component.closeMarketPanel()
            component.openMarketPanel()

            val reopened = assertNotNull(component.marketPanel.value)
            assertFalse(reopened.sections.car.insured)
            assertTrue(reopened.sections.house.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, reopened.sections.car.insuranceStatus)
            assertEquals(MarketMessages.INSURANCE_INSURED, reopened.sections.house.insuranceStatus)
        }
    }

    /**
     * Кейс владеет scope и потоком снимка; подписка компонента на публикации живёт в scope
     * и снимается в [close]. Цены всех уровней положительны, чтобы проверять границы
     * уровней независимо от правила нулевой цены ([MarketDisplayTest]).
     */
    private class MarketFixture(
        session: GameSession = allLevelsPricedSession(),
    ) : AutoCloseable {

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        val snapshot = MutableStateFlow(session)

        val component = MarketPanelComponent(
            snapshot = snapshot,
            scope = scope,
            trade = { error("window state tests must not trade") },
            enqueue = { error("window state tests must not enqueue") },
        )

        override fun close() {
            scope.cancel()
        }
    }
}

/**
 * Снимок с положительными ценами всех уровней: проверки границ уровней независимы от
 * правила нулевой цены ([MarketDisplayTest]).
 */
private fun allLevelsPricedSession(): GameSession {
    val base = startNewGame(
        PlayerNameDefaults.DEFAULT,
        StartGameConfig(),
        SeededRandomSource(seed = 42),
    )
    return base.copy(
        estate = base.estate.copy(
            carLevel = 2,
            carValue = BigDecimal("200.00"),
            houseLevel = 3,
            houseValue = BigDecimal("2300.00"),
        ),
        prices = AssetPrices(
            carByLevel = (1..11).map { level -> BigDecimal("${level}00.00") },
            houseByLevel = (1..11).map { level -> BigDecimal("${level + 20}00.00") },
        ),
    )
}
