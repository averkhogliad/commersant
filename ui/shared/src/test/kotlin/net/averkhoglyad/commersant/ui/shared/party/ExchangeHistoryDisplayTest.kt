package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTimeConfig
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Отображение таблицы истории и информационной строки текущей цены окна биржи
 * (`game/exchange-ui`: «Срез истории по месяцам», «Информационная строка текущей цены»,
 * «Проекция таблицы из снимка»; design `add-exchange-ui` §«Отображение истории (срез)»).
 *
 * Снимок — единственный источник значений: срез — последние до 12 записей полных
 * рядов `World.oilPriceHistory` / `World.landPriceHistory` включительно с текущей;
 * подпись месяца — индекс записи среза (1..k, k ≤ 12); строка текущей цены показывает
 * `World.globalOilPrice` / `World.landPrice` и согласована с последними записями.
 */
class ExchangeHistoryDisplayTest {

    // Сценарий «Стартовая партия»

    @Test
    fun `fresh start session shows one record per asset equal to its start price`() {
        val session = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))
        ExchangeFixture(session).use { fixture ->
            fixture.component.openExchangePanel()

            val panel = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(
                        month = "1",
                        price = PartyMoneyFormat.formatGrobels(session.world.oilPriceHistory.single()),
                    ),
                ),
                panel.oilHistory.records,
            )
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(
                        month = "1",
                        price = PartyMoneyFormat.formatGrobels(session.world.landPriceHistory.single()),
                    ),
                ),
                panel.landHistory.records,
            )
            assertEquals(
                ExchangeCurrentPriceState(
                    oil = PartyMoneyFormat.formatGrobels(session.world.globalOilPrice),
                    land = PartyMoneyFormat.formatGrobels(session.world.landPrice),
                ),
                panel.currentPrices,
            )
            assertEquals(panel.oilHistory.records.last().price, panel.currentPrices.oil)
            assertEquals(panel.landHistory.records.last().price, panel.currentPrices.land)
        }
    }

    @Test
    fun `start party shows one start record per asset and the current price line`() {
        val session = sessionWithHistories(
            oilHistory = listOf("30.00"),
            landHistory = listOf("250.00"),
        )
        ExchangeFixture(session).use { fixture ->
            fixture.component.openExchangePanel()

            val panel = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(ExchangeMessages.ROW_OIL, panel.oilHistory.label)
            assertEquals(ExchangeMessages.ROW_LAND, panel.landHistory.label)
            assertEquals(
                listOf(ExchangeHistoryRecordState(month = "1", price = "30")),
                panel.oilHistory.records,
            )
            assertEquals(
                listOf(ExchangeHistoryRecordState(month = "1", price = "250")),
                panel.landHistory.records,
            )
            assertEquals(ExchangeCurrentPriceState(oil = "30", land = "250"), panel.currentPrices)
        }
    }

    // Сценарий «История после закрытия месяца»

    @Test
    fun `history after closing a month shows two records and the last equals the new current price`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val start = sessionWithHistories(
                oilHistory = listOf("30.00"),
                landHistory = listOf("250.00"),
                date = LocalDate.of(2000, 1, 31),
            )
            val engine = GameEngine(
                scope = scope,
                session = start,
                random = SeededRandomSource(seed = 42),
                ticker = PartyTestTicker(),
            )
            val component = ExchangePanelComponent(
                snapshot = engine.state,
                scope = scope,
                trade = engine::trade,
                enqueue = {},
            )

            component.openExchangePanel()
            val before = assertNotNull(component.exchangePanel.value)
            assertEquals(1, before.oilHistory.records.size)
            assertEquals(1, before.landHistory.records.size)

            engine.advance(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS)

            val closed = engine.state.value
            assertEquals(2, closed.world.oilPriceHistory.size)
            assertEquals(2, closed.world.landPriceHistory.size)

            val after = assertNotNull(component.exchangePanel.value)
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
                "the start record is the first of the two history records",
            )
        } finally {
            scope.cancel()
        }
    }

    // Сценарий «Срез последних двенадцати» и граница среза

    @Test
    fun `more than twelve months shows exactly the last twelve records of each history`() {
        val session = sessionWithHistories(
            oilHistory = (1..15).map { index -> "${20 + index}.00" },
            landHistory = (1..15).map { index -> "${200 + index}.00" },
        )
        ExchangeFixture(session).use { fixture ->
            fixture.component.openExchangePanel()

            val panel = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(12, panel.oilHistory.records.size)
            assertEquals(12, panel.landHistory.records.size)
            assertEquals(
                (1..12).map { index -> ExchangeHistoryRecordState(month = index.toString(), price = "${23 + index}") },
                panel.oilHistory.records,
            )
            assertEquals(
                (1..12).map { index -> ExchangeHistoryRecordState(month = index.toString(), price = "${203 + index}") },
                panel.landHistory.records,
            )
            assertEquals("35", panel.oilHistory.records.last().price)
            assertEquals("215", panel.landHistory.records.last().price)
            assertEquals(panel.oilHistory.records.last().price, panel.currentPrices.oil)
            assertEquals(panel.landHistory.records.last().price, panel.currentPrices.land)
            assertTrue(
                panel.oilHistory.records.none { record -> record.price in setOf("21", "22", "23") },
                "dropped older oil history entries must not be displayed",
            )
            assertTrue(
                panel.landHistory.records.none { record -> record.price in setOf("201", "202", "203") },
                "dropped older land history entries must not be displayed",
            )
        }
    }

    @Test
    fun `eleven months shows all eleven available records`() {
        val session = sessionWithHistories(
            oilHistory = (1..11).map { index -> "${20 + index}.00" },
            landHistory = (1..11).map { index -> "${200 + index}.00" },
        )
        ExchangeFixture(session).use { fixture ->
            fixture.component.openExchangePanel()

            val panel = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(
                (1..11).map { index -> ExchangeHistoryRecordState(month = index.toString(), price = "${20 + index}") },
                panel.oilHistory.records,
            )
            assertEquals(
                (1..11).map { index -> ExchangeHistoryRecordState(month = index.toString(), price = "${200 + index}") },
                panel.landHistory.records,
            )
        }
    }

    // Короткая история показывает только имеющиеся записи, без строк сверх снимка

    @Test
    fun `short history shows only the available records without invented rows`() {
        val session = sessionWithHistories(
            oilHistory = listOf("25.00", "27.00", "29.00"),
            landHistory = listOf("240.00", "245.00", "250.00"),
        )
        ExchangeFixture(session).use { fixture ->
            fixture.component.openExchangePanel()

            val panel = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(month = "1", price = "25"),
                    ExchangeHistoryRecordState(month = "2", price = "27"),
                    ExchangeHistoryRecordState(month = "3", price = "29"),
                ),
                panel.oilHistory.records,
            )
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(month = "1", price = "240"),
                    ExchangeHistoryRecordState(month = "2", price = "245"),
                    ExchangeHistoryRecordState(month = "3", price = "250"),
                ),
                panel.landHistory.records,
            )
            assertEquals(ExchangeCurrentPriceState(oil = "29", land = "250"), panel.currentPrices)
        }
    }

    // Сценарий «Строка текущей цены согласована с новым снимком» на публикациях

    @Test
    fun `current price line follows the snapshot and equals the last slice records`() {
        val first = sessionWithHistories(
            oilHistory = listOf("10.00", "20.00"),
            landHistory = listOf("200.00", "300.00"),
        )
        val second = sessionWithHistories(
            oilHistory = listOf("90.00", "91.00", "92.00"),
            landHistory = listOf("290.00", "291.00", "292.00"),
        )
        ExchangeFixture(first).use { fixture ->
            fixture.component.openExchangePanel()
            val before = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals("20", before.currentPrices.oil)
            assertEquals("300", before.currentPrices.land)
            assertEquals(before.oilHistory.records.last().price, before.currentPrices.oil)
            assertEquals(before.landHistory.records.last().price, before.currentPrices.land)

            fixture.snapshot.value = second

            val after = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals("92", after.currentPrices.oil)
            assertEquals("292", after.currentPrices.land)
            assertEquals(after.oilHistory.records.last().price, after.currentPrices.oil)
            assertEquals(after.landHistory.records.last().price, after.currentPrices.land)
        }
    }

    // Негатив: история не хранится между публикациями

    @Test
    fun `snapshot publication replaces the projected history and old records are not kept`() {
        val first = sessionWithHistories(
            oilHistory = listOf("10.00", "20.00"),
            landHistory = listOf("200.00", "300.00"),
        )
        val second = sessionWithHistories(
            oilHistory = listOf("90.00", "91.00", "92.00"),
            landHistory = listOf("290.00", "291.00", "292.00"),
        )
        ExchangeFixture(first).use { fixture ->
            fixture.component.openExchangePanel()
            val before = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(listOf("10", "20"), before.oilHistory.records.map { record -> record.price })
            assertEquals(listOf("200", "300"), before.landHistory.records.map { record -> record.price })

            fixture.snapshot.value = second

            val after = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(month = "1", price = "90"),
                    ExchangeHistoryRecordState(month = "2", price = "91"),
                    ExchangeHistoryRecordState(month = "3", price = "92"),
                ),
                after.oilHistory.records,
            )
            assertEquals(
                listOf(
                    ExchangeHistoryRecordState(month = "1", price = "290"),
                    ExchangeHistoryRecordState(month = "2", price = "291"),
                    ExchangeHistoryRecordState(month = "3", price = "292"),
                ),
                after.landHistory.records,
            )
            assertTrue(
                after.oilHistory.records.none { record -> record.price in setOf("10", "20") },
                "oil records of the previous publication must not be kept",
            )
            assertTrue(
                after.landHistory.records.none { record -> record.price in setOf("200", "300") },
                "land records of the previous publication must not be kept",
            )
        }
    }

    @Test
    fun `closing clears the projection and reopening projects the latest snapshot`() {
        val first = sessionWithHistories(
            oilHistory = listOf("10.00", "20.00"),
            landHistory = listOf("200.00", "300.00"),
        )
        val second = sessionWithHistories(
            oilHistory = listOf("77.00"),
            landHistory = listOf("777.00"),
        )
        ExchangeFixture(first).use { fixture ->
            fixture.component.openExchangePanel()
            assertNotNull(fixture.component.exchangePanel.value)

            fixture.component.closeExchangePanel()
            assertNull(fixture.component.exchangePanel.value)

            fixture.snapshot.value = second
            assertNull(
                fixture.component.exchangePanel.value,
                "a snapshot publication while closed must not open the window",
            )

            fixture.component.openExchangePanel()

            val reopened = assertNotNull(fixture.component.exchangePanel.value)
            assertEquals(
                listOf(ExchangeHistoryRecordState(month = "1", price = "77")),
                reopened.oilHistory.records,
            )
            assertEquals(
                listOf(ExchangeHistoryRecordState(month = "1", price = "777")),
                reopened.landHistory.records,
            )
            assertEquals(ExchangeCurrentPriceState(oil = "77", land = "777"), reopened.currentPrices)
        }
    }

    // Сценарий «Открытие и шаги не меняют снимок»: отображение снимок не трогает

    @Test
    fun `party window projects the live snapshot and opening and closing keep it untouched`() {
        PartyTestHarness().use { harness ->
            val component = harness.component
            val snapshot = component.state.value

            component.openExchangePanel()

            val panel = assertNotNull(component.exchangePanel.value)
            assertEquals(
                snapshot.world.oilPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                panel.oilHistory.records.map { record -> record.price },
            )
            assertEquals(
                snapshot.world.landPriceHistory.map { price -> PartyMoneyFormat.formatGrobels(price) },
                panel.landHistory.records.map { record -> record.price },
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(snapshot.world.globalOilPrice),
                panel.currentPrices.oil,
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(snapshot.world.landPrice),
                panel.currentPrices.land,
            )
            assertSame(snapshot, component.state.value, "opening the window must not change the snapshot")

            component.closeExchangePanel()

            assertSame(snapshot, component.state.value, "closing the window must not change the snapshot")
            assertNull(component.message.value, "displaying the history must not enqueue messages")
        }
    }

    // Фикстуры

    private fun sessionWithHistories(
        oilHistory: List<String>,
        landHistory: List<String>,
        date: LocalDate = GameSession.START_DATE,
    ): GameSession {
        val base = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))
        val oil = oilHistory.map { value -> BigDecimal(value) }
        val land = landHistory.map { value -> BigDecimal(value) }
        return base.copy(
            date = date,
            world = base.world.copy(
                globalOilPrice = oil.last(),
                landPrice = land.last(),
                oilPriceHistory = oil,
                landPriceHistory = land,
            ),
        )
    }

    /**
     * Кейс владеет scope и потоком снимка; подписка компонента на публикации
     * живёт в scope и снимается в [close].
     */
    private class ExchangeFixture(session: GameSession) : AutoCloseable {

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        val snapshot = MutableStateFlow(session)

        val component = ExchangePanelComponent(
            snapshot = snapshot,
            scope = scope,
            trade = { error("projection tests must not trade") },
            enqueue = {},
        )

        override fun close() {
            scope.cancel()
        }
    }
}
