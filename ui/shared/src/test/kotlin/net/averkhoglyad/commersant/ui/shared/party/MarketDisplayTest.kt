package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Детерминированный показ окна рынка (`game/market-ui`, требования «Выбор товара и
 * целевого уровня», «Шаг подтверждения покупки», «Детерминированный показ»; design
 * `add-market-purchase-ui` §«Детерминированный показ на доме и в шагах»).
 *
 * Снимок — единственный источник значений: разделы автомобилей и домов с уровнями 1..11
 * и ценами `AssetPrices`, нулевая цена — прочерк приглушённой строки без открытия шага,
 * сломанная модель авто помечена канонической строкой и остаётся выбираемой, текущие
 * уровень и стоимость — факты `Estate`, шаг подтверждения показывает цену уровня и
 * текущую стоимость отдельными строками. Арифметики зачёта, премии, достаточности средств
 * и итогового баланса нет, справочных запросов к ядру нет, снимок не меняется.
 */
class MarketDisplayTest {

    // Сценарий «Разделы и уровни показываются из снапшота»

    @Test
    fun `sections and levels are shown from the snapshot`() {
        val session = marketSession()
        MarketFixture(session).use { fixture ->
            fixture.component.openMarketPanel()

            val panel = assertNotNull(fixture.component.marketPanel.value)
            assertEquals(MarketMessages.MENU, panel.menu)
            assertEquals(MarketStep.Sections, panel.step)
            assertFalse(panel.hasOpenStep)
            assertNull(panel.confirmation)

            assertSection(panel.sections.car, LevelAsset.CAR, session)
            assertSection(panel.sections.house, LevelAsset.HOUSE, session)

            assertEquals(2, panel.sections.car.currentLevel)
            assertEquals("200", panel.sections.car.currentValue)
            assertEquals(3, panel.sections.house.currentLevel)
            assertEquals("2300", panel.sections.house.currentValue)
            panel.sections.car.levels.forEach { level ->
                assertTrue(level.label.all(Char::isDigit), "level label must be numeric: ${level.label}")
                assertFalse(level.label.contains("-комн"), "room suffix must not be restored")
            }
        }
    }

    @Test
    fun `current asset line shows level zero as a snapshot fact`() {
        val session = marketSession(
            carLevel = 0,
            carValue = "0.00",
        )
        MarketFixture(session).use { fixture ->
            fixture.component.openMarketPanel()

            val car = assertNotNull(fixture.component.marketPanel.value).sections.car

            assertEquals(0, car.currentLevel)
            assertEquals("0", car.currentValue)
            assertEquals((1..11).toList(), car.levels.map { it.level })
        }
    }

    // Сценарий «Нулевая цена не открывает шаг»

    @Test
    fun `zero price is shown as a dash and does not open the step`() {
        val carPrices = defaultCarPrices().toMutableList().also { it[4] = "0.00" }
        val housePrices = defaultHousePrices().toMutableList().also { it[3] = "0.00" }
        val session = marketSession(carPrices = carPrices, housePrices = housePrices)
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val panel = assertNotNull(component.marketPanel.value)
            val snapshot = fixture.snapshot.value

            val zeroCar = panel.sections.car.levels.first { it.level == 5 }
            assertEquals("—", zeroCar.price)
            assertFalse(zeroCar.selectable, "zero price row must be dimmed and not selectable")
            val zeroHouse = panel.sections.house.levels.first { it.level == 4 }
            assertEquals("—", zeroHouse.price)
            assertFalse(zeroHouse.selectable)

            component.selectMarketLevel(LevelAsset.CAR, 5)

            assertSame(panel, component.marketPanel.value, "zero price must not open the step")
            assertEquals(MarketStep.Sections, component.marketPanel.value?.step)
            assertSame(snapshot, fixture.snapshot.value, "zero price selection must not change the snapshot")

            component.selectMarketLevel(LevelAsset.HOUSE, 4)

            assertSame(panel, component.marketPanel.value, "zero price must not open the step for houses")
            assertSame(snapshot, fixture.snapshot.value)

            component.selectMarketLevel(LevelAsset.CAR, 3)

            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, 3),
                component.marketPanel.value?.step,
                "an available level still opens the confirmation step",
            )
            assertSame(snapshot, fixture.snapshot.value)
        }
    }

    // Сценарий «Сломанная модель помечена и выбираема»

    @Test
    fun `broken car model is marked and remains selectable`() {
        val brokenModels = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 4 }
        val session = marketSession(brokenCarModels = brokenModels)
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val panel = assertNotNull(component.marketPanel.value)
            val snapshot = fixture.snapshot.value

            val broken = panel.sections.car.levels.first { it.level == 4 }
            assertTrue(broken.brokenModel)
            assertEquals(MarketMessages.BROKEN_CAR, broken.brokenLabel)
            assertEquals("Эта машина сломана!", broken.brokenLabel)
            assertTrue(broken.selectable, "broken car level must remain selectable")

            val sound = panel.sections.car.levels.first { it.level == 5 }
            assertFalse(sound.brokenModel)
            assertNull(sound.brokenLabel)

            val house = panel.sections.house.levels.first { it.level == 4 }
            assertFalse(house.brokenModel, "broken car flag must not mark a house level")
            assertNull(house.brokenLabel)

            component.selectMarketLevel(LevelAsset.CAR, 4)

            val panelAfterSelection = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, 4), panelAfterSelection.step)
            val facts = assertNotNull(panelAfterSelection.confirmation)
            assertEquals(LevelAsset.CAR, facts.asset)
            assertEquals(4, facts.targetLevel)
            assertEquals("400", facts.targetPrice)
            assertSame(snapshot, fixture.snapshot.value, "selecting a broken model must not change the snapshot")
        }
    }

    // Сценарии «Шаг подтверждения показывает факты» и «Отмена шага не меняет снапшот»

    @Test
    fun `confirmation step shows level price and current asset value as separate facts`() {
        val session = marketSession(balance = "10.00")
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val snapshot = fixture.snapshot.value
            component.selectMarketLevel(LevelAsset.CAR, 3)

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, 3), panel.step)
            val facts = assertNotNull(panel.confirmation)
            assertEquals(LevelAsset.CAR, facts.asset)
            assertEquals(3, facts.targetLevel)
            assertEquals("3", facts.targetLevelLabel)
            assertEquals("300", facts.targetPrice)
            assertEquals(2, facts.currentLevel)
            assertEquals("200", facts.currentValue)
            assertNotEquals(facts.targetPrice, facts.currentValue, "price and current value are separate lines")
            assertSame(snapshot, fixture.snapshot.value, "confirmation facts must not change the snapshot")

            component.cancelMarketStep()

            val afterCancel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, afterCancel.step)
            assertFalse(afterCancel.hasOpenStep)
            assertNull(afterCancel.confirmation)
            assertEquals(panel.sections, afterCancel.sections)
            assertSame(snapshot, fixture.snapshot.value, "cancelling the step must keep the snapshot unchanged")
        }
    }

    @Test
    fun `confirmation moves to insurance without confirmation facts and keeps the snapshot`() {
        val session = marketSession()
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val snapshot = fixture.snapshot.value
            component.selectMarketLevel(LevelAsset.HOUSE, 3)
            assertEquals(
                "2300",
                assertNotNull(component.marketPanel.value?.confirmation).targetPrice,
            )

            component.confirmMarketStep()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Insurance(LevelAsset.HOUSE, 3), panel.step)
            assertNull(panel.confirmation)
            assertSame(snapshot, fixture.snapshot.value)
        }
    }

    // Сценарий «Показ без вычислений»: негатив — нет итогов, зачёта и премии

    @Test
    fun `display state exposes no total, offset or premium fields`() {
        val banned = listOf(
            "balance",
            "total",
            "offset",
            "tradein",
            "credit",
            "premium",
            "future",
            "discount",
            "coverage",
            "percent",
        )
        listOf(
            MarketPanelState::class.java,
            MarketSectionsState::class.java,
            MarketSectionState::class.java,
            MarketLevelState::class.java,
            MarketConfirmationState::class.java,
            MarketInsuranceState::class.java,
        ).forEach { type ->
            val names = (
                type.declaredFields.map { field -> field.name } +
                    type.declaredMethods.map { method -> method.name }
                )
            names.forEach { name ->
                val normalized = name.lowercase()
                banned.forEach { bannedName ->
                    assertFalse(
                        bannedName in normalized,
                        "${type.simpleName}.$name must not expose a computed total, offset or premium",
                    )
                }
            }
        }
    }

    @Test
    fun `market display production code has no core trade or quote calls and no arithmetic`() {
        val displayCode = listOf(
            "MarketPanelState.kt",
            "MarketPanelContent.kt",
        ).map { fileName -> stripComments(productionSource(fileName)) }.joinToString("\n")
        listOf(
            "GameEngine",
            "EstateTradeIntent",
            "EstateTrade",
            "RandomSource",
            "MoneyMath",
            ".trade(",
            "buyLevelAsset",
        ).forEach { forbidden ->
            assertFalse(
                displayCode.contains(forbidden),
                "market display and state must not reference $forbidden: no reference queries to the core",
            )
        }

        // Применение покупки (задача 2.3) выполняет MarketPanelComponent через
        // инжектированный вызов движка; арифметики и расчёта премии нет и в нём.
        val marketCode = listOf(
            "MarketPanelState.kt",
            "MarketPanelContent.kt",
            "MarketPanelComponent.kt",
        ).map { fileName -> stripComments(productionSource(fileName)) }.joinToString("\n")
        listOf(".add(", ".subtract(", ".multiply(", ".divide(").forEach { arithmetic ->
            assertFalse(
                marketCode.contains(arithmetic),
                "market display must not perform arithmetic $arithmetic",
            )
        }
    }

    // Сценарий «Полномочия остаются у движка»

    @Test
    fun `engine keeps authority over unaffordable and broken car levels without UI predictions`() {
        val brokenModels = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 3 }
        val session = marketSession(balance = "10.00", brokenCarModels = brokenModels)
        PartyTestHarness(
            engineFactory = { scope ->
                GameEngine(
                    scope = scope,
                    session = session,
                    random = SeededRandomSource(seed = 42),
                    ticker = PartyTestTicker(),
                )
            },
        ).use { harness ->
            val component = harness.component
            val snapshot = component.state.value
            component.openMarketPanel()

            // Цена 500 больше balance 10 + carValue 200: UI не предугадывает отказ по средствам.
            component.selectMarketLevel(LevelAsset.CAR, 5)

            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, 5),
                component.marketPanel.value?.step,
                "UI must not block an unaffordable level by predicting insufficient funds",
            )
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value, "UI must not predict an engine rejection message")
            assertEquals(
                EstateTradeResult.Rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS),
                harness.engine.trade(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, 5, insurance = false)),
            )
            assertSame(snapshot, component.state.value, "engine rejection keeps the snapshot unchanged")

            component.cancelMarketStep()

            // Сломанная модель: выбор открыт, метка показана, решение остаётся за движком.
            component.selectMarketLevel(LevelAsset.CAR, 3)

            val brokenPanel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, 3), brokenPanel.step)
            val brokenRow = brokenPanel.sections.car.levels.first { it.level == 3 }
            assertTrue(brokenRow.brokenModel)
            assertTrue(brokenRow.selectable)
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertEquals(
                EstateTradeResult.Rejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL),
                harness.engine.trade(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR, 3, insurance = false)),
            )
            assertSame(snapshot, component.state.value, "engine rejection keeps the snapshot unchanged")
        }
    }

    // Снимок — источник проекции: публикации обновляют показ, шаг переживает публикацию

    @Test
    fun `snapshot publication reprojects sections and keeps the open step`() {
        val first = marketSession()
        val secondCarPrices = defaultCarPrices().toMutableList().also { it[2] = "777.00" }
        val second = marketSession(
            carPrices = secondCarPrices,
            carLevel = 4,
            carValue = "400.00",
            brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 6 },
        )
        MarketFixture(first).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            component.selectMarketLevel(LevelAsset.CAR, 3)
            assertEquals("300", assertNotNull(component.marketPanel.value?.confirmation).targetPrice)

            fixture.snapshot.value = second

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, 3), panel.step, "the open step survives publication")
            val car = panel.sections.car
            assertEquals(4, car.currentLevel)
            assertEquals("400", car.currentValue)
            assertEquals("777", car.levels.first { it.level == 3 }.price)
            assertTrue(car.levels.first { it.level == 6 }.brokenModel)
            val facts = assertNotNull(panel.confirmation)
            assertEquals("777", facts.targetPrice)
            assertEquals(4, facts.currentLevel)
            assertEquals("400", facts.currentValue)
            assertSame(second, fixture.snapshot.value)
        }
    }

    @Test
    fun `closed window stays closed on snapshot publication and reopens with latest snapshot`() {
        val first = marketSession()
        val second = marketSession(
            carLevel = 4,
            carValue = "400.00",
            houseLevel = 5,
            houseValue = "2500.00",
        )
        MarketFixture(first).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            component.closeMarketPanel()

            fixture.snapshot.value = second

            assertNull(component.marketPanel.value, "snapshot publication must not open a closed window")

            component.openMarketPanel()

            val reopened = assertNotNull(component.marketPanel.value)
            assertEquals(4, reopened.sections.car.currentLevel)
            assertEquals("400", reopened.sections.car.currentValue)
            assertEquals(5, reopened.sections.house.currentLevel)
            assertEquals("2500", reopened.sections.house.currentValue)
            assertEquals(MarketStep.Sections, reopened.step)
        }
    }

    // Связка с координацией партии: окно рынка PartyComponent строит проекцию живого снимка

    @Test
    fun `party market window projects the live snapshot without changing it`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value
            component.openMarketPanel()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step)
            assertEquals(MarketMessages.MENU, panel.menu)
            assertEquals((1..11).map { it.toString() }, panel.sections.car.levels.map { it.label })
            assertEquals("—", panel.sections.car.levels.first { it.level == 1 }.price)
            assertFalse(panel.sections.car.levels.first { it.level == 1 }.selectable)
            assertEquals("3300", panel.sections.car.levels.first { it.level == 3 }.price)
            assertEquals("—", panel.sections.house.levels.first { it.level == 1 }.price)
            assertEquals("6100", panel.sections.house.levels.first { it.level == 2 }.price)
            assertEquals(2, panel.sections.car.currentLevel)
            assertEquals("2500", panel.sections.car.currentValue)
            assertEquals(3, panel.sections.house.currentLevel)
            assertEquals("8000", panel.sections.house.currentValue)
            assertSame(snapshot, component.state.value, "opening the window must not change the snapshot")

            component.selectMarketLevel(LevelAsset.CAR, 1)

            assertSame(panel, component.marketPanel.value, "zero price level in the live snapshot opens no step")
            assertSame(snapshot, component.state.value)

            component.selectMarketLevel(LevelAsset.CAR, 3)

            val facts = assertNotNull(component.marketPanel.value?.confirmation)
            assertEquals("3300", facts.targetPrice)
            assertEquals(2, facts.currentLevel)
            assertEquals("2500", facts.currentValue)
            assertSame(snapshot, component.state.value, "confirmation facts must not change the snapshot")
            assertNull(component.message.value, "display must not enqueue messages")
        }
    }

    // Признак страховки из снимка: показ, перепроекция и обновление после операции

    @Test
    fun `sections show insurance flag from snapshot and reproject it on publication`() {
        val first = marketSession(carInsured = true, houseInsured = false)
        val second = marketSession(carInsured = false, houseInsured = true)
        MarketFixture(first).use { fixture ->
            val component = fixture.component
            val snapshot = fixture.snapshot.value
            component.openMarketPanel()

            val panel = assertNotNull(component.marketPanel.value)
            assertTrue(panel.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_FACT_LABEL, panel.sections.car.insuranceLabel)
            assertEquals("Страховка:", panel.sections.car.insuranceLabel)
            assertEquals(MarketMessages.INSURANCE_INSURED, panel.sections.car.insuranceStatus)
            assertEquals("Застрахован", panel.sections.car.insuranceStatus)
            assertFalse(panel.sections.house.insured)
            assertEquals(MarketMessages.INSURANCE_FACT_LABEL, panel.sections.house.insuranceLabel)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, panel.sections.house.insuranceStatus)
            assertEquals("Не застрахован", panel.sections.house.insuranceStatus)
            assertSame(snapshot, fixture.snapshot.value, "reading insurance must not change the snapshot")

            fixture.snapshot.value = second

            val updated = assertNotNull(component.marketPanel.value)
            assertFalse(updated.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, updated.sections.car.insuranceStatus)
            assertTrue(updated.sections.house.insured)
            assertEquals(MarketMessages.INSURANCE_INSURED, updated.sections.house.insuranceStatus)

            component.closeMarketPanel()
            fixture.snapshot.value = first
            component.openMarketPanel()

            val reopened = assertNotNull(component.marketPanel.value)
            assertTrue(reopened.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_INSURED, reopened.sections.car.insuranceStatus)
            assertFalse(reopened.sections.house.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, reopened.sections.house.insuranceStatus)
        }
    }

    @Test
    fun `insurance flag after operation updates from new snapshot and rejection keeps it`() {
        val session = marketSession(balance = "50000.00")
        PartyTestHarness(
            engineFactory = { scope ->
                GameEngine(
                    scope = scope,
                    session = session,
                    random = SeededRandomSource(seed = 42),
                    ticker = PartyTestTicker(),
                )
            },
        ).use { harness ->
            val component = harness.component
            component.openMarketPanel()
            val start = assertNotNull(component.marketPanel.value)
            assertFalse(start.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, start.sections.car.insuranceStatus)

            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            component.answerMarketInsurance(insured = true)

            val afterInsured = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, afterInsured.step)
            assertTrue(afterInsured.sections.car.insured, "insured purchase sets the flag in the new snapshot")
            assertEquals(MarketMessages.INSURANCE_INSURED, afterInsured.sections.car.insuranceStatus)
            assertFalse(afterInsured.sections.house.insured, "the other asset keeps its snapshot flag")
            component.confirmCurrentMessage()

            component.selectMarketLevel(LevelAsset.CAR, 3)
            component.confirmMarketStep()
            component.answerMarketInsurance(insured = false)

            val afterUninsured = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, afterUninsured.step)
            assertFalse(
                afterUninsured.sections.car.insured,
                "repeat purchase without insurance overwrites the flag from the new snapshot",
            )
            assertEquals(MarketMessages.INSURANCE_UNINSURED, afterUninsured.sections.car.insuranceStatus)
            component.confirmCurrentMessage()

            component.closeMarketPanel()
            component.openMarketPanel()

            val reopened = assertNotNull(component.marketPanel.value)
            assertFalse(reopened.sections.car.insured)
            assertEquals(MarketMessages.INSURANCE_UNINSURED, reopened.sections.car.insuranceStatus)
        }

        val brokenModels = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 4 }
        val brokenSession = marketSession(
            balance = "50000.00",
            carInsured = true,
            brokenCarModels = brokenModels,
        )
        PartyTestHarness(
            engineFactory = { scope ->
                GameEngine(
                    scope = scope,
                    session = brokenSession,
                    random = SeededRandomSource(seed = 42),
                    ticker = PartyTestTicker(),
                )
            },
        ).use { harness ->
            val component = harness.component
            component.openMarketPanel()
            val before = harness.engine.state.value
            assertTrue(assertNotNull(component.marketPanel.value).sections.car.insured)

            component.selectMarketLevel(LevelAsset.CAR, 4)
            component.confirmMarketStep()
            component.answerMarketInsurance(insured = false)

            assertSame(before, harness.engine.state.value, "rejected purchase must keep the snapshot")
            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, panel.step)
            assertTrue(panel.sections.car.insured, "rejection keeps the insured flag from the snapshot")
            assertEquals(MarketMessages.INSURANCE_INSURED, panel.sections.car.insuranceStatus)
            component.confirmCurrentMessage()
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
        assertEquals((1..11).toList(), section.levels.map { it.level })
        assertEquals((1..11).map { level -> level.toString() }, section.levels.map { it.label })
        section.levels.forEach { level ->
            val price = when (asset) {
                LevelAsset.CAR -> session.prices.carValue(level.level)
                LevelAsset.HOUSE -> session.prices.houseValue(level.level)
            }
            val expectedPrice = if (price.signum() > 0) {
                PartyMoneyFormat.formatGrobels(price)
            } else {
                "—"
            }
            assertEquals(expectedPrice, level.price, "price for $asset level ${level.level}")
            assertEquals(price.signum() > 0, level.selectable, "availability for $asset level ${level.level}")
            assertFalse(level.brokenModel, "no broken models in the default snapshot")
            assertNull(level.brokenLabel)
        }
    }

    private fun marketSession(
        carPrices: List<String> = defaultCarPrices(),
        housePrices: List<String> = defaultHousePrices(),
        carLevel: Int = 2,
        carValue: String = "200.00",
        houseLevel: Int = 3,
        houseValue: String = "2300.00",
        balance: String = "50000.00",
        brokenCarModels: List<Boolean> = List(World.BROKEN_CAR_MODELS_COUNT) { false },
        carInsured: Boolean = false,
        houseInsured: Boolean = false,
    ): GameSession {
        val base = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        )
        return base.copy(
            player = base.player.copy(balance = BigDecimal(balance)),
            estate = base.estate.copy(
                carLevel = carLevel,
                carValue = BigDecimal(carValue),
                houseLevel = houseLevel,
                houseValue = BigDecimal(houseValue),
                carInsurance = base.estate.carInsurance.copy(insured = carInsured),
                houseInsurance = base.estate.houseInsurance.copy(insured = houseInsured),
            ),
            world = base.world.copy(brokenCarModels = brokenCarModels),
            prices = AssetPrices(
                carByLevel = carPrices.map { price -> BigDecimal(price) },
                houseByLevel = housePrices.map { price -> BigDecimal(price) },
            ),
        )
    }

    private fun defaultCarPrices(): List<String> =
        (1..11).map { level -> "${level}00.00" }

    private fun defaultHousePrices(): List<String> =
        (1..11).map { level -> "${level + 20}00.00" }

    private fun productionSource(fileName: String): String {
        var directory: Path? = Paths.get("").toAbsolutePath()
        while (directory != null) {
            if (Files.isRegularFile(directory.resolve("settings.gradle.kts"))) {
                return Files.readString(
                    directory.resolve(
                        "ui/shared/src/main/kotlin/net/averkhoglyad/commersant/" +
                            "ui/shared/party/$fileName",
                    ),
                )
            }
            directory = directory.parent
        }
        error("settings.gradle.kts не найден среди рабочего каталога и его предков")
    }

    private fun stripComments(source: String): String =
        source
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""//.*"""), "")

    /**
     * Кейс владеет scope и потоком снимка; подписка компонента на публикации живёт в scope
     * и снимается в [close].
     */
    private class MarketFixture(session: GameSession) : AutoCloseable {

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        val snapshot = MutableStateFlow(session)

        val component = MarketPanelComponent(
            snapshot = snapshot,
            scope = scope,
            trade = { error("display tests must not trade") },
            enqueue = { error("display tests must not enqueue") },
        )

        override fun close() {
            scope.cancel()
        }
    }
}
