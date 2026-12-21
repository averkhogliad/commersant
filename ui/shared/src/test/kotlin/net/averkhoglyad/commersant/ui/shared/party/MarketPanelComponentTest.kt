package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.AssetOffers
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
 * шаг-машина «разделы → подтверждение → страховка» (`game/market-ui`, требования «Выбор
 * доступного предложения актива», «Клавиши окна рынка»; design `refactor-level-asset-vo`
 * §«Общий UI: рынок, имущество и сообщения по ключу»). Детерминированный показ, имена из
 * `AssetNames` и отсутствие недоступных позиций проверяются в [MarketDisplayTest].
 * Применение покупки и результат в очереди — задача 2.3; интервал удержания и
 * эксклюзивность компоненту неизвестны — их синхронизирует координация партии
 * ([PartyComponent]).
 */
class MarketPanelComponentTest {

    @Test
    fun `starts closed and intents before opening are no-ops`() {
        MarketFixture().use { fixture ->
            val component = fixture.component

            assertNull(component.marketPanel.value)

            component.selectMarketOffer(CAR_OFFER_KEY)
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
            assertNull(panel.targetKey)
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
    fun `selecting an offer key on sections opens the confirmation step for both assets`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()

            component.selectMarketOffer(CAR_OFFER_KEY)

            val car = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, CAR_OFFER_KEY, "300"), car.step)
            assertEquals(LevelAsset.CAR, car.selectedAsset)
            assertEquals(CAR_OFFER_KEY, car.targetKey)
            assertTrue(car.hasOpenStep)

            component.cancelMarketStep()
            component.selectMarketOffer(HOUSE_OFFER_KEY)

            val house = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.HOUSE, HOUSE_OFFER_KEY, "2200"), house.step)
            assertEquals(LevelAsset.HOUSE, house.selectedAsset)
            assertEquals(HOUSE_OFFER_KEY, house.targetKey)
        }
    }

    @Test
    fun `only keys of snapshot offers are accepted and unknown keys open no step`() {
        LevelAsset.entries.forEach { asset ->
            listOf(
                asset to firstOfferKey(asset),
                asset to lastOfferKey(asset),
            ).forEach { (expectedAsset, key) ->
                MarketFixture().use { fixture ->
                    val component = fixture.component
                    component.openMarketPanel()

                    component.selectMarketOffer(key)

                    val offer = fixture.snapshot.value.offer(expectedAsset, key)
                    assertEquals(
                        MarketStep.Confirmation(
                            asset = expectedAsset,
                            key = key,
                            price = PartyMoneyFormat.formatGrobels(offer.price),
                        ),
                        component.marketPanel.value?.step,
                        "asset: $expectedAsset, key: $key",
                    )
                }
            }

            listOf("", "car.unknown", "property.99", "unknown.key", "car.moskvich-2141 ").forEach { key ->
                MarketFixture().use { fixture ->
                    val component = fixture.component
                    component.openMarketPanel()
                    val sections = component.marketPanel.value

                    component.selectMarketOffer(key)

                    assertSame(
                        sections,
                        component.marketPanel.value,
                        "asset: $asset, unknown key: $key must be ignored",
                    )
                }
            }
        }
    }

    @Test
    fun `unknown key absent from snapshot opens no step`() {
        val session = allLevelsPricedSession().let { base ->
            base.copy(
                assetOffers = base.assetOffers.copy(
                    cars = base.assetOffers.cars.filterNot { offer -> offer.key == CAR_OFFER_KEY },
                ),
            )
        }
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val sections = component.marketPanel.value

            component.selectMarketOffer(CAR_OFFER_KEY)

            assertSame(
                sections,
                component.marketPanel.value,
                "a key without a snapshot offer must be ignored",
            )
            assertEquals(MarketStep.Sections, component.marketPanel.value?.step)
        }
    }

    @Test
    fun `selection keys act only when no step is open`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            component.selectMarketOffer(CAR_OFFER_KEY)
            val confirmation = component.marketPanel.value

            component.selectMarketOffer(HOUSE_OFFER_KEY)

            assertSame(
                confirmation,
                component.marketPanel.value,
                "selection must not replace the open confirmation step",
            )

            component.confirmMarketStep()
            val insurance = component.marketPanel.value
            assertEquals(MarketStep.Insurance(LevelAsset.CAR, CAR_OFFER_KEY, "300"), insurance?.step)

            component.selectMarketOffer(HOUSE_OFFER_KEY)

            assertSame(
                insurance,
                component.marketPanel.value,
                "selection must not act on the open insurance step",
            )
        }
    }

    @Test
    fun `confirmation moves to the insurance step keeping the selected offer`() {
        MarketFixture().use { fixture ->
            val component = fixture.component
            component.openMarketPanel()

            component.confirmMarketStep()

            assertEquals(
                MarketStep.Sections,
                component.marketPanel.value?.step,
                "Enter on sections without a step is a no-op",
            )

            component.selectMarketOffer(CAR_OFFER_KEY)
            component.confirmMarketStep()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Insurance(LevelAsset.CAR, CAR_OFFER_KEY, "300"), panel.step)
            assertEquals(LevelAsset.CAR, panel.selectedAsset)
            assertEquals(CAR_OFFER_KEY, panel.targetKey)
            val facts = assertNotNull(panel.insurance)
            assertEquals(CAR_OFFER_KEY, facts.targetKey)
            assertEquals("Москвич-2141", facts.targetName)
            assertEquals("300", facts.targetPrice)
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

            component.selectMarketOffer(CAR_OFFER_KEY)
            component.cancelMarketStep()

            val afterConfirmationCancel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, afterConfirmationCancel.step)
            assertFalse(afterConfirmationCancel.hasOpenStep)

            component.selectMarketOffer(HOUSE_OFFER_KEY)
            component.confirmMarketStep()
            assertEquals(
                MarketStep.Insurance(LevelAsset.HOUSE, HOUSE_OFFER_KEY, "2200"),
                component.marketPanel.value?.step,
            )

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
            component.selectMarketOffer(CAR_OFFER_KEY)
            component.confirmMarketStep()
            assertEquals(
                MarketStep.Insurance(LevelAsset.CAR, CAR_OFFER_KEY, "300"),
                component.marketPanel.value?.step,
            )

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
                    car = session.estate.car.copy(
                        insurance = session.estate.car.insurance.copy(insured = true),
                    ),
                    house = session.estate.house.copy(
                        insurance = session.estate.house.insurance.copy(insured = false),
                    ),
                ),
            )
        }
        val second = first.copy(
            estate = first.estate.copy(
                car = first.estate.car.copy(
                    insurance = first.estate.car.insurance.copy(insured = false),
                ),
                house = first.estate.house.copy(
                    insurance = first.estate.house.insurance.copy(insured = true),
                ),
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
     * и снимается в [close].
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

private const val CAR_OFFER_KEY = "car.moskvich-2141"
private const val HOUSE_OFFER_KEY = "property.02"

private val ALL_CAR_KEYS = listOf(
    "car.luaz-969",
    "car.moskvich-412",
    "car.moskvich-2141",
    "car.vaz-2106",
    "car.vaz-2109",
    "car.gaz-24",
    "car.gaz-3102",
    "car.audi",
    "car.mercedes",
    "car.ford",
    "car.rolls-royce",
)

private val ALL_HOUSE_KEYS = (1..11).map { number ->
    "property." + number.toString().padStart(2, '0')
}

/**
 * Снимок с предложениями всех позиций: проверки ключей и цен независимы от правила
 * отсутствия нулевой цены ([MarketDisplayTest]).
 */
private fun allLevelsPricedSession(): GameSession {
    val base = startNewGame(
        PlayerNameDefaults.DEFAULT,
        StartGameConfig(),
        SeededRandomSource(seed = 42),
    )
    return base.copy(
        estate = base.estate.copy(
            car = base.estate.car.copy(
                key = "car.moskvich-412",
                value = BigDecimal("200.00"),
            ),
            house = base.estate.house.copy(
                key = "property.03",
                value = BigDecimal("2300.00"),
            ),
        ),
        assetOffers = AssetOffers(
            cars = ALL_CAR_KEYS.mapIndexed { index, key ->
                val level = index + 1
                AssetOffer(key = key, price = BigDecimal("${level}00.00"))
            },
            houses = ALL_HOUSE_KEYS.mapIndexed { index, key ->
                val level = index + 1
                AssetOffer(key = key, price = BigDecimal("${level + 20}00.00"))
            },
        ),
    )
}

private fun firstOfferKey(asset: LevelAsset): String =
    when (asset) {
        LevelAsset.CAR -> ALL_CAR_KEYS.first()
        LevelAsset.HOUSE -> ALL_HOUSE_KEYS.first()
    }

private fun lastOfferKey(asset: LevelAsset): String =
    when (asset) {
        LevelAsset.CAR -> ALL_CAR_KEYS.last()
        LevelAsset.HOUSE -> ALL_HOUSE_KEYS.last()
    }

private fun GameSession.offer(asset: LevelAsset, key: String): AssetOffer =
    when (asset) {
        LevelAsset.CAR -> assetOffers.cars.first { offer -> offer.key == key }
        LevelAsset.HOUSE -> assetOffers.houses.first { offer -> offer.key == key }
    }
