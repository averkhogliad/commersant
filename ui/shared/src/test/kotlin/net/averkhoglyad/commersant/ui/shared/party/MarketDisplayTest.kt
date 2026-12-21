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
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.AssetOffers
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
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
 * Детерминированный показ окна рынка (`game/market-ui`, требования «Выбор доступного
 * предложения актива», «Шаг подтверждения покупки», «Детерминированный показ»; design
 * `refactor-level-asset-vo` §«Общий UI: рынок, имущество и сообщения по ключу»).
 *
 * Снимок — единственный источник значений: разделы автомобилей и домов с доступными
 * предложениями снимка по строковым ключам, наименованиями из `AssetNames`, ценами и
 * признаком сломанной модели из предложения; недоступные позиции и прочерк отсутствуют;
 * сломанная модель авто помечена канонической строкой и остаётся выбираемой; текущие
 * ключ, наименование и стоимость — факты `Estate` (при отсутствии ключа имени нет,
 * стоимость 0); шаг подтверждения показывает ключ, наименование и цену выбранного
 * предложения и текущие факты отдельными строками. Арифметики зачёта, премии,
 * достаточности средств и итогового баланса нет, справочных запросов к ядру нет, снимок
 * не меняется.
 */
class MarketDisplayTest {

    // Сценарий «Разделы и предложения показываются из снапшота»

    @Test
    fun `sections and offers are shown from the snapshot`() {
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

            assertEquals("car.moskvich-412", panel.sections.car.currentKey)
            assertEquals("Москвич-412 ", panel.sections.car.currentName)
            assertEquals("200", panel.sections.car.currentValue)
            assertEquals("property.03", panel.sections.house.currentKey)
            assertEquals("3-комнатный", panel.sections.house.currentName)
            assertEquals("2300", panel.sections.house.currentValue)
            panel.sections.car.offers.forEach { offer ->
                assertTrue(offer.price.all(Char::isDigit), "offer price must be numeric: ${offer.price}")
                assertFalse(offer.price.contains("—"), "offer price must not be a dash: ${offer.price}")
                assertFalse(
                    offer.name.matches(Regex("""\d+""")),
                    "offer name must not be a numeric level: ${offer.name}",
                )
            }
        }
    }

    @Test
    fun `offer and current asset names come from content layer with exact canonical values`() {
        val session = marketSession(
            carKey = "car.luaz-969",
            carValue = "100.00",
            houseKey = "property.11",
            houseValue = "3100.00",
        )
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val panel = assertNotNull(component.marketPanel.value)

            assertEquals("car.luaz-969", panel.sections.car.currentKey)
            assertEquals("ЛуАЗ-969    ", panel.sections.car.currentName)
            assertEquals("property.11", panel.sections.house.currentKey)
            assertEquals("11-комнатный", panel.sections.house.currentName)

            val carOffers = panel.sections.car.offers.associateBy { offer -> offer.key }
            assertEquals("ЛуАЗ-969    ", carOffers.getValue("car.luaz-969").name)
            assertEquals("Москвич-412 ", carOffers.getValue("car.moskvich-412").name)
            assertEquals("Мерседесс   ", carOffers.getValue("car.mercedes").name)
            assertEquals("Роллс-Ройс  ", carOffers.getValue("car.rolls-royce").name)

            val houseOffers = panel.sections.house.offers.associateBy { offer -> offer.key }
            assertEquals("1-комнатный", houseOffers.getValue("property.01").name)
            assertEquals("7-комнатный", houseOffers.getValue("property.07").name)
            assertEquals("11-комнатный", houseOffers.getValue("property.11").name)
            panel.sections.car.offers.forEach { offer ->
                assertEquals(AssetNames.displayName(offer.key), offer.name, "offer name for ${offer.key}")
            }
            panel.sections.house.offers.forEach { offer ->
                assertEquals(AssetNames.displayName(offer.key), offer.name, "offer name for ${offer.key}")
            }

            component.selectMarketOffer("car.mercedes")

            val carFacts = assertNotNull(component.marketPanel.value?.confirmation)
            assertEquals("car.mercedes", carFacts.targetKey)
            assertEquals("Мерседесс   ", carFacts.targetName)
            assertEquals("900", carFacts.targetPrice)
            assertEquals("car.luaz-969", carFacts.currentKey)
            assertEquals("ЛуАЗ-969    ", carFacts.currentName)
            assertEquals("100", carFacts.currentValue)

            component.cancelMarketStep()
            component.selectMarketOffer("property.07")

            val houseFacts = assertNotNull(component.marketPanel.value?.confirmation)
            assertEquals("property.07", houseFacts.targetKey)
            assertEquals("7-комнатный", houseFacts.targetName)
            assertEquals("2700", houseFacts.targetPrice)
            assertEquals("property.11", houseFacts.currentKey)
            assertEquals("11-комнатный", houseFacts.currentName)
            assertEquals("3100", houseFacts.currentValue)
        }
    }

    // Сценарий «Текущий актив отсутствует»

    @Test
    fun `current asset absent shows no name and zero value`() {
        val session = marketSession(carKey = null, houseKey = null)
        MarketFixture(session).use { fixture ->
            fixture.component.openMarketPanel()

            val panel = assertNotNull(fixture.component.marketPanel.value)
            val car = panel.sections.car
            val house = panel.sections.house

            assertNull(car.currentKey)
            assertNull(car.currentName)
            assertEquals("0", car.currentValue)
            assertNull(house.currentKey)
            assertNull(house.currentName)
            assertEquals("0", house.currentValue)
            assertEquals(ALL_CAR_KEYS, car.offers.map { offer -> offer.key })
            assertEquals(ALL_HOUSE_KEYS, house.offers.map { offer -> offer.key })

            fixture.component.selectMarketOffer("car.moskvich-2141")

            val facts = assertNotNull(fixture.component.marketPanel.value?.confirmation)
            assertNull(facts.currentKey)
            assertNull(facts.currentName)
            assertEquals("0", facts.currentValue)
        }
    }

    // Сценарий «Отсутствующая позиция не показывается»

    @Test
    fun `absent offers are not shown and no dash price is displayed or selectable`() {
        val omittedCarKey = "car.vaz-2109"
        val omittedHouseKey = "property.04"
        val session = marketSession(
            omittedCarKeys = setOf(omittedCarKey),
            omittedHouseKeys = setOf(omittedHouseKey),
        )
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val panel = assertNotNull(component.marketPanel.value)
            val snapshot = fixture.snapshot.value

            assertEquals(ALL_CAR_KEYS - omittedCarKey, panel.sections.car.offers.map { offer -> offer.key })
            assertEquals(
                ALL_HOUSE_KEYS - omittedHouseKey,
                panel.sections.house.offers.map { offer -> offer.key },
            )
            assertEquals(emptyList(), panel.sections.car.offers.filter { offer -> offer.key == omittedCarKey })
            assertEquals(emptyList(), panel.sections.house.offers.filter { offer -> offer.key == omittedHouseKey })
            (panel.sections.car.offers + panel.sections.house.offers).forEach { offer ->
                assertTrue(offer.price.isNotEmpty())
                assertTrue(offer.price.all(Char::isDigit), "only positive prices are rendered: ${offer.price}")
                assertFalse(offer.price.contains("—"), "dash price is impossible: ${offer.price}")
            }

            component.selectMarketOffer(omittedCarKey)
            assertSame(panel, component.marketPanel.value, "absent offer must not open the step")
            assertEquals(MarketStep.Sections, component.marketPanel.value?.step)

            component.selectMarketOffer(omittedHouseKey)
            assertSame(panel, component.marketPanel.value, "absent house offer must not open the step")
            assertEquals(MarketStep.Sections, component.marketPanel.value?.step)

            component.selectMarketOffer("car.unknown")
            assertSame(panel, component.marketPanel.value, "unknown key must not open the step")
            component.selectMarketOffer("")
            assertSame(panel, component.marketPanel.value, "empty key must not open the step")
            assertSame(snapshot, fixture.snapshot.value)

            component.selectMarketOffer("car.moskvich-2141")
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, "car.moskvich-2141", "300"),
                component.marketPanel.value?.step,
                "an available offer still opens the confirmation step",
            )
            assertSame(snapshot, fixture.snapshot.value)
        }
    }

    // Сценарий «Сломанная модель помечена и выбираема»

    @Test
    fun `broken car model flag and label come from the snapshot offer and remain selectable`() {
        val brokenKey = "car.vaz-2106"
        val worldFlaggedKey = "car.vaz-2109"
        val session = marketSession(brokenCarKeys = setOf(brokenKey)).let { seeded ->
            seeded.copy(
                world = seeded.world.copy(
                    brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 5 },
                ),
            )
        }
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val panel = assertNotNull(component.marketPanel.value)
            val snapshot = fixture.snapshot.value

            val broken = panel.sections.car.offers.first { offer -> offer.key == brokenKey }
            assertTrue(broken.brokenModel)
            assertEquals(MarketMessages.BROKEN_CAR, broken.brokenLabel)
            assertEquals("Эта машина сломана!", broken.brokenLabel)

            val offerWithoutFlag = panel.sections.car.offers.first { offer -> offer.key == worldFlaggedKey }
            assertFalse(
                offerWithoutFlag.brokenModel,
                "broken flag is read from the offer, not from world flags",
            )
            assertNull(offerWithoutFlag.brokenLabel)

            val house = panel.sections.house.offers.first { offer -> offer.key == "property.04" }
            assertFalse(house.brokenModel, "broken car flag must not mark a house offer")
            assertNull(house.brokenLabel)

            component.selectMarketOffer(brokenKey)

            val panelAfterSelection = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Confirmation(LevelAsset.CAR, brokenKey, "400"), panelAfterSelection.step)
            val facts = assertNotNull(panelAfterSelection.confirmation)
            assertEquals(LevelAsset.CAR, facts.asset)
            assertEquals(brokenKey, facts.targetKey)
            assertEquals("ВАЗ-2106    ", facts.targetName)
            assertEquals("400", facts.targetPrice)
            assertSame(snapshot, fixture.snapshot.value, "selecting a broken model must not change the snapshot")
        }
    }

    // Сценарии «Шаг подтверждения показывает факты» и «Отмена шага не меняет снапшот»

    @Test
    fun `confirmation step shows offer key name price and current asset facts as separate values`() {
        val session = marketSession(balance = "10.00")
        MarketFixture(session).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            val snapshot = fixture.snapshot.value
            component.selectMarketOffer("car.moskvich-2141")

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, "car.moskvich-2141", "300"),
                panel.step,
            )
            val facts = assertNotNull(panel.confirmation)
            assertEquals(LevelAsset.CAR, facts.asset)
            assertEquals("car.moskvich-2141", facts.targetKey)
            assertEquals("Москвич-2141", facts.targetName)
            assertEquals("300", facts.targetPrice)
            assertEquals("car.moskvich-412", facts.currentKey)
            assertEquals("Москвич-412 ", facts.currentName)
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
            component.selectMarketOffer("property.03")
            assertEquals(
                "2300",
                assertNotNull(component.marketPanel.value?.confirmation).targetPrice,
            )

            component.confirmMarketStep()

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(
                MarketStep.Insurance(LevelAsset.HOUSE, "property.03", "2300"),
                panel.step,
            )
            assertNull(panel.confirmation)
            val facts = assertNotNull(panel.insurance)
            assertEquals("property.03", facts.targetKey)
            assertEquals("3-комнатный", facts.targetName)
            assertEquals("2300", facts.targetPrice)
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
            MarketOfferState::class.java,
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
    fun `market state has no numeric level fields or constants and production has no legacy level or dash api`() {
        val types = listOf(
            MarketPanelState::class.java,
            MarketSectionsState::class.java,
            MarketSectionState::class.java,
            MarketOfferState::class.java,
            MarketConfirmationState::class.java,
            MarketInsuranceState::class.java,
            MarketStep.Confirmation::class.java,
            MarketStep.Insurance::class.java,
            EstatePanelState::class.java,
            EstateAssetRowState::class.java,
        )
        types.forEach { type ->
            type.declaredFields
                .filterNot { field -> field.isSynthetic }
                .forEach { field ->
                    assertFalse(
                        field.name.contains("level", ignoreCase = true),
                        "${type.simpleName}.${field.name} must not be a numeric level field",
                    )
                    assertFalse(
                        field.name == "LEVELS" || field.name == "UNAVAILABLE_PRICE",
                        "${type.simpleName}.${field.name} must not be a legacy level or dash constant",
                    )
                }
            type.declaredMethods
                .filterNot { method -> method.isSynthetic }
                .forEach { method ->
                    assertFalse(
                        method.name.contains("level", ignoreCase = true),
                        "${type.simpleName}.${method.name} must not be a numeric level accessor",
                    )
                }
        }

        val productionCode = listOf(
            "MarketPanelState.kt",
            "MarketPanelContent.kt",
            "MarketPanelComponent.kt",
            "EstatePanelState.kt",
            "EstatePanelComponent.kt",
        ).map { fileName -> stripComments(productionSource(fileName)) }.joinToString("\n")
        listOf(
            "LEVELS",
            "UNAVAILABLE_PRICE",
            "MarketLevelState",
            "selectMarketLevel",
            "targetLevel",
            "currentLevel",
            "targetLevelLabel",
            "currentLevelLabel",
            "—",
        ).forEach { token ->
            assertFalse(
                productionCode.contains(token),
                "market production code must not contain legacy level or dash token: $token",
            )
        }
        val messageCode = listOf(
            "MarketOperationMessages.kt",
            "EstateOperationMessages.kt",
            "EstatePanelState.kt",
            "EstatePanelComponent.kt",
        ).map { fileName -> stripComments(productionSource(fileName)) }.joinToString("\n")
        listOf("уровень", "Уровень").forEach { token ->
            assertFalse(
                messageCode.contains(token),
                "market and estate messages must not name a numeric level: $token",
            )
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
    fun `engine keeps authority over unaffordable and broken car offers without UI predictions`() {
        val brokenKey = "car.moskvich-2141"
        val session = marketSession(balance = "10.00", brokenCarKeys = setOf(brokenKey))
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
            component.selectMarketOffer("car.vaz-2109")

            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, "car.vaz-2109", "500"),
                component.marketPanel.value?.step,
                "UI must not block an unaffordable offer by predicting insufficient funds",
            )
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value, "UI must not predict an engine rejection message")
            assertEquals(
                EstateTradeResult.Rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS),
                harness.engine.trade(
                    EstateTradeIntent.BuyLevelAsset(key = "car.vaz-2109", insurance = false),
                ),
            )
            assertSame(snapshot, component.state.value, "engine rejection keeps the snapshot unchanged")

            component.cancelMarketStep()

            // Сломанная модель: выбор открыт, метка показана, решение остаётся за движком.
            component.selectMarketOffer(brokenKey)

            val brokenPanel = assertNotNull(component.marketPanel.value)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, brokenKey, "300"),
                brokenPanel.step,
            )
            val brokenRow = brokenPanel.sections.car.offers.first { offer -> offer.key == brokenKey }
            assertTrue(brokenRow.brokenModel)
            assertEquals(MarketMessages.BROKEN_CAR, brokenRow.brokenLabel)
            assertSame(snapshot, component.state.value)
            assertNull(component.message.value)
            assertEquals(
                EstateTradeResult.Rejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL),
                harness.engine.trade(
                    EstateTradeIntent.BuyLevelAsset(key = brokenKey, insurance = false),
                ),
            )
            assertSame(snapshot, component.state.value, "engine rejection keeps the snapshot unchanged")
        }
    }

    // Снимок — источник проекции: публикации обновляют показ, шаг переживает публикацию

    @Test
    fun `snapshot publication reprojects sections and keeps the open step`() {
        val first = marketSession()
        val second = marketSession(
            carPriceOverrides = mapOf("car.moskvich-2141" to "777.00"),
            carKey = "car.vaz-2106",
            carValue = "400.00",
            brokenCarKeys = setOf("car.gaz-24"),
        )
        MarketFixture(first).use { fixture ->
            val component = fixture.component
            component.openMarketPanel()
            component.selectMarketOffer("car.moskvich-2141")
            assertEquals("300", assertNotNull(component.marketPanel.value?.confirmation).targetPrice)

            fixture.snapshot.value = second

            val panel = assertNotNull(component.marketPanel.value)
            assertEquals(
                MarketStep.Confirmation(LevelAsset.CAR, "car.moskvich-2141", "300"),
                panel.step,
                "the open step survives publication",
            )
            val car = panel.sections.car
            assertEquals("car.vaz-2106", car.currentKey)
            assertEquals("ВАЗ-2106    ", car.currentName)
            assertEquals("400", car.currentValue)
            assertEquals("777", car.offers.first { offer -> offer.key == "car.moskvich-2141" }.price)
            assertTrue(car.offers.first { offer -> offer.key == "car.gaz-24" }.brokenModel)
            val facts = assertNotNull(panel.confirmation)
            assertEquals("777", facts.targetPrice)
            assertEquals("car.vaz-2106", facts.currentKey)
            assertEquals("ВАЗ-2106    ", facts.currentName)
            assertEquals("400", facts.currentValue)
            assertSame(second, fixture.snapshot.value)
        }
    }

    @Test
    fun `closed window stays closed on snapshot publication and reopens with latest snapshot`() {
        val first = marketSession()
        val second = marketSession(
            carKey = "car.vaz-2106",
            carValue = "400.00",
            houseKey = "property.05",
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
            assertEquals("car.vaz-2106", reopened.sections.car.currentKey)
            assertEquals("ВАЗ-2106    ", reopened.sections.car.currentName)
            assertEquals("400", reopened.sections.car.currentValue)
            assertEquals("property.05", reopened.sections.house.currentKey)
            assertEquals("5-комнатный", reopened.sections.house.currentName)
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
            assertEquals(
                listOf("car.moskvich-2141"),
                panel.sections.car.offers.map { offer -> offer.key },
            )
            assertEquals(
                listOf("Москвич-2141"),
                panel.sections.car.offers.map { offer -> offer.name },
            )
            assertEquals(
                listOf("3300"),
                panel.sections.car.offers.map { offer -> offer.price },
            )
            assertEquals(
                listOf("property.02"),
                panel.sections.house.offers.map { offer -> offer.key },
            )
            assertEquals(
                listOf("2-комнатный"),
                panel.sections.house.offers.map { offer -> offer.name },
            )
            assertEquals(
                listOf("6100"),
                panel.sections.house.offers.map { offer -> offer.price },
            )
            assertEquals("car.moskvich-412", panel.sections.car.currentKey)
            assertEquals("Москвич-412 ", panel.sections.car.currentName)
            assertEquals("2500", panel.sections.car.currentValue)
            assertEquals("property.03", panel.sections.house.currentKey)
            assertEquals("3-комнатный", panel.sections.house.currentName)
            assertEquals("8000", panel.sections.house.currentValue)
            assertSame(snapshot, component.state.value, "opening the window must not change the snapshot")

            component.selectMarketOffer("car.luaz-969")

            assertSame(panel, component.marketPanel.value, "absent offer in the live snapshot opens no step")
            assertSame(snapshot, component.state.value)

            component.selectMarketOffer("car.moskvich-2141")

            val facts = assertNotNull(component.marketPanel.value?.confirmation)
            assertEquals("car.moskvich-2141", facts.targetKey)
            assertEquals("Москвич-2141", facts.targetName)
            assertEquals("3300", facts.targetPrice)
            assertEquals("car.moskvich-412", facts.currentKey)
            assertEquals("Москвич-412 ", facts.currentName)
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

            component.selectMarketOffer("car.moskvich-2141")
            component.confirmMarketStep()
            component.answerMarketInsurance(insured = true)

            val afterInsured = assertNotNull(component.marketPanel.value)
            assertEquals(MarketStep.Sections, afterInsured.step)
            assertTrue(afterInsured.sections.car.insured, "insured purchase sets the flag in the new snapshot")
            assertEquals(MarketMessages.INSURANCE_INSURED, afterInsured.sections.car.insuranceStatus)
            assertFalse(afterInsured.sections.house.insured, "the other asset keeps its snapshot flag")
            component.confirmCurrentMessage()

            component.selectMarketOffer("car.moskvich-2141")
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

        val brokenKey = "car.vaz-2106"
        val brokenSession = marketSession(
            balance = "50000.00",
            carInsured = true,
            brokenCarKeys = setOf(brokenKey),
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

            component.selectMarketOffer(brokenKey)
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
        val owned = when (asset) {
            LevelAsset.CAR -> estate.car
            LevelAsset.HOUSE -> estate.house
        }
        val offers = when (asset) {
            LevelAsset.CAR -> session.assetOffers.cars
            LevelAsset.HOUSE -> session.assetOffers.houses
        }
        assertEquals(owned.key, section.currentKey)
        assertEquals(owned.key?.let { key -> AssetNames.displayName(key) }, section.currentName)
        assertEquals(PartyMoneyFormat.formatGrobels(owned.value), section.currentValue)
        assertEquals(owned.insurance.insured, section.insured, "insured flag for $asset")
        assertEquals(MarketMessages.INSURANCE_FACT_LABEL, section.insuranceLabel)
        assertEquals(
            if (owned.insurance.insured) MarketMessages.INSURANCE_INSURED else MarketMessages.INSURANCE_UNINSURED,
            section.insuranceStatus,
            "insurance status for $asset",
        )
        assertEquals(offers.map { offer -> offer.key }, section.offers.map { offer -> offer.key })
        assertEquals(
            offers.map { offer -> AssetNames.displayName(offer.key) },
            section.offers.map { offer -> offer.name },
        )
        assertEquals(
            offers.map { offer -> PartyMoneyFormat.formatGrobels(offer.price) },
            section.offers.map { offer -> offer.price },
        )
        assertEquals(
            offers.map { offer -> offer.brokenModel },
            section.offers.map { offer -> offer.brokenModel },
        )
        section.offers.forEach { offer ->
            assertEquals(
                if (offer.brokenModel) MarketMessages.BROKEN_CAR else null,
                offer.brokenLabel,
                "broken label for $asset ${offer.key}",
            )
            assertTrue(offer.price.all(Char::isDigit), "price for $asset ${offer.key}")
            assertFalse(offer.price.contains("—"), "dash price for $asset ${offer.key}")
        }
    }

    private fun marketSession(
        carPriceOverrides: Map<String, String> = emptyMap(),
        housePriceOverrides: Map<String, String> = emptyMap(),
        omittedCarKeys: Set<String> = emptySet(),
        omittedHouseKeys: Set<String> = emptySet(),
        brokenCarKeys: Set<String> = emptySet(),
        carKey: String? = "car.moskvich-412",
        carValue: String = if (carKey == null) "0.00" else "200.00",
        houseKey: String? = "property.03",
        houseValue: String = if (houseKey == null) "0.00" else "2300.00",
        balance: String = "50000.00",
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
                car = base.estate.car.copy(
                    key = carKey,
                    value = BigDecimal(carValue),
                    insurance = base.estate.car.insurance.copy(insured = carInsured),
                ),
                house = base.estate.house.copy(
                    key = houseKey,
                    value = BigDecimal(houseValue),
                    insurance = base.estate.house.insurance.copy(insured = houseInsured),
                ),
            ),
            assetOffers = AssetOffers(
                cars = ALL_CAR_KEYS.mapIndexed { index, key ->
                    val level = index + 1
                    AssetOffer(
                        key = key,
                        price = BigDecimal(carPriceOverrides[key] ?: "${level}00.00"),
                        brokenModel = key in brokenCarKeys,
                    )
                }.filterNot { offer -> offer.key in omittedCarKeys },
                houses = ALL_HOUSE_KEYS.mapIndexed { index, key ->
                    val level = index + 1
                    AssetOffer(
                        key = key,
                        price = BigDecimal(housePriceOverrides[key] ?: "${level + 20}00.00"),
                    )
                }.filterNot { offer -> offer.key in omittedHouseKeys },
            ),
        )
    }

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
