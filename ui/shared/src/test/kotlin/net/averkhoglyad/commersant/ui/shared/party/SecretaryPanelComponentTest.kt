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
import net.averkhoglyad.commersant.core.domain.secretary.ObligationJournal
import net.averkhoglyad.commersant.core.domain.secretary.ObligationJournalProjection
import net.averkhoglyad.commersant.core.domain.secretary.ObligationSummary
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import net.averkhoglyad.commersant.ui.shared.content.SecretaryMessages
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Окно Секретаря без Decompose и GUI: вход и выход с no-op правилами, пауза через
 * единый интервал удержания с сохранением ручного намерения, проекция журнала ядра
 * при открытии и на каждой публикации снимка, готовая сводка и таблица, пустое
 * состояние синтетической пустой проекции (`game/secretary-ui` R6–R9; design
 * `add-secretary-ui` §«Компонент и GUI-хром»). Сценарий «Пустой журнал» проверяется
 * на синтетической пустой проекции: стартовый снимок содержит строки ДР/отопления
 * (core spec `game/secretary` R2).
 */
class SecretaryPanelComponentTest {

    // R6: вход и выход, no-op правила, повторные открытия после закрытия

    @Test
    fun `starts closed and intents on a closed window are no-ops`() {
        val session = secretarySession()
        SecretaryFixture(session).use { fixture ->
            val component = fixture.component

            component.closeSecretaryPanel()
            component.togglePause()

            assertNull(component.secretaryPanel.value)
            assertTrue(fixture.ticker.calls.isEmpty(), "intents on a closed window must not touch the ticker")
            assertSame(session, fixture.snapshot.value)
        }
    }

    @Test
    fun `opening twice is a no-op and keeps the projected state`() {
        SecretaryFixture(secretarySession()).use { fixture ->
            val component = fixture.component

            component.openSecretaryPanel()
            val panel = assertNotNull(component.secretaryPanel.value)

            component.openSecretaryPanel()

            assertSame(panel, component.secretaryPanel.value, "the second open is a no-op")
            assertEquals(listOf(TickerCall.PAUSE), fixture.ticker.calls, "the second open must not pause twice")
        }
    }

    @Test
    fun `closing twice is a no-op and repeated open-close cycles keep working`() {
        SecretaryFixture(secretarySession()).use { fixture ->
            val component = fixture.component

            component.openSecretaryPanel()
            component.closeSecretaryPanel()
            component.closeSecretaryPanel()
            assertNull(component.secretaryPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), fixture.ticker.calls)

            component.openSecretaryPanel()
            assertNotNull(component.secretaryPanel.value, "the window opens again after closing")
            component.closeSecretaryPanel()
            assertNull(component.secretaryPanel.value)
            assertEquals(
                listOf(TickerCall.PAUSE, TickerCall.RESUME, TickerCall.PAUSE, TickerCall.RESUME),
                fixture.ticker.calls,
            )
            assertFalse(fixture.ticker.paused.value)
        }
    }

    // R7: пауза открытого окна и сохранение ручного намерения

    @Test
    fun `opening pauses the time once and closing resumes it once`() {
        SecretaryFixture(secretarySession()).use { fixture ->
            val component = fixture.component

            component.openSecretaryPanel()

            assertEquals(listOf(TickerCall.PAUSE), fixture.ticker.calls)
            assertTrue(fixture.ticker.paused.value)
            assertNotNull(component.secretaryPanel.value)

            component.closeSecretaryPanel()

            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), fixture.ticker.calls)
            assertFalse(fixture.ticker.paused.value)
            assertNull(component.secretaryPanel.value)
        }
    }

    @Test
    fun `manual pause set before opening survives closing`() {
        SecretaryFixture(secretarySession()).use { fixture ->
            val component = fixture.component
            fixture.ticker.pause()

            component.openSecretaryPanel()
            component.closeSecretaryPanel()

            assertTrue(
                fixture.ticker.calls.none { call -> call == TickerCall.RESUME },
                "resume() must not cancel the manual pause",
            )
            assertTrue(fixture.ticker.paused.value)
            assertNull(component.secretaryPanel.value)
        }
    }

    @Test
    fun `manual pause intent inside the open window survives closing`() {
        SecretaryFixture(secretarySession()).use { fixture ->
            val component = fixture.component
            component.openSecretaryPanel()
            val callsAtOpen = fixture.ticker.calls.toList()

            component.togglePause()

            assertEquals(callsAtOpen, fixture.ticker.calls, "the intent toggle must not touch the ticker")
            assertTrue(fixture.ticker.paused.value)

            component.closeSecretaryPanel()

            assertEquals(callsAtOpen, fixture.ticker.calls, "the manual intent keeps the pause after closing")
            assertTrue(fixture.ticker.paused.value)
        }
    }

    @Test
    fun `closing while another scene holds the pause keeps the time paused`() {
        var messageOpen = false
        SecretaryFixture(secretarySession(), anyOtherSceneOpen = { messageOpen }).use { fixture ->
            val component = fixture.component
            component.openSecretaryPanel()
            messageOpen = true

            component.closeSecretaryPanel()

            assertNull(component.secretaryPanel.value)
            assertEquals(listOf(TickerCall.PAUSE), fixture.ticker.calls, "the message keeps the hold open")
            assertTrue(fixture.ticker.paused.value)
        }
    }

    // R8: сводка из снимка — готовые значения, граничные состояния

    @Test
    fun `opening shows the start summary with whole grobels and the party date`() {
        val session = secretarySession()
        SecretaryFixture(session).use { fixture ->
            fixture.component.openSecretaryPanel()

            val panel = assertNotNull(fixture.component.secretaryPanel.value)
            val summary = panel.summary
            assertEquals(PlayerNameDefaults.DEFAULT, summary.name)
            assertEquals("60000", summary.balance)
            assertEquals("8000", summary.houseValue, "8000.25 is displayed as whole grobels")
            assertEquals("2501", summary.carValue, "2500.75 is displayed as whole grobels")
            assertEquals("200", summary.oil)
            assertEquals("76", summary.land)
            assertEquals(LocalDate.of(2000, 1, 1), summary.date)
        }
    }

    @Test
    fun `negative balance keeps its sign`() {
        SecretaryFixture(secretarySession(balance = "-500.00")).use { fixture ->
            fixture.component.openSecretaryPanel()

            val summary = assertNotNull(fixture.component.secretaryPanel.value).summary
            assertEquals("-500", summary.balance)
        }
    }

    @Test
    fun `summary follows every snapshot publication`() {
        val first = secretarySession()
        SecretaryFixture(first).use { fixture ->
            fixture.component.openSecretaryPanel()

            fixture.snapshot.value = first.copy(
                date = LocalDate.of(2000, 2, 1),
                player = first.player.copy(balance = BigDecimal("12345.00")),
                estate = first.estate.copy(
                    car = first.estate.car.copy(value = BigDecimal("7000.00")),
                    oil = 321.49,
                ),
            )

            val summary = assertNotNull(fixture.component.secretaryPanel.value).summary
            assertEquals("12345", summary.balance)
            assertEquals("7000", summary.carValue)
            assertEquals("321", summary.oil)
            assertEquals(LocalDate.of(2000, 2, 1), summary.date)
        }
    }

    @Test
    fun `month close publication actualizes the summary and the journal`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val ticker = PartyTestTicker()
            val start = secretarySession(date = LocalDate.of(2000, 1, 31))
            val engine = GameEngine(
                scope = scope,
                session = start,
                random = SeededRandomSource(seed = 42),
                ticker = ticker,
            )
            val component = SecretaryPanelComponent(
                snapshot = engine.state,
                pauseHold = PauseHoldComponent(ticker),
                scope = scope,
            )
            component.openSecretaryPanel()
            val before = assertNotNull(component.secretaryPanel.value)
            assertEquals(PartyMoneyFormat.formatGrobels(start.player.balance), before.summary.balance)

            engine.advance(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS)

            val after = assertNotNull(component.secretaryPanel.value)
            val closedMonth = engine.state.value
            assertEquals(LocalDate.of(2000, 2, 1), after.summary.date)
            assertEquals(PartyMoneyFormat.formatGrobels(closedMonth.player.balance), after.summary.balance)
            assertNotEquals(before.summary.balance, after.summary.balance, "the closed month charges the balance")
            assertEquals(
                PartyMoneyFormat.formatGrobels(closedMonth.world.heatingOilCost),
                after.rows.single { row -> row.kind == SecretaryRowKind.HEATING }.amount,
                "the seasonal heating row comes from the new snapshot",
            )
        } finally {
            scope.cancel()
        }
    }

    // R9: таблица журнала — подписи контента, сроки, суммы, пустое состояние

    @Test
    fun `start journal keeps the birthday and heating rows without bank rows`() {
        SecretaryFixture(secretarySession()).use { fixture ->
            fixture.component.openSecretaryPanel()

            val panel = assertNotNull(fixture.component.secretaryPanel.value)
            assertEquals(listOf(SecretaryRowKind.BIRTHDAY, SecretaryRowKind.HEATING), panel.rows.map { row -> row.kind })
            assertEquals(SecretaryMessages.KIND_BIRTHDAY, panel.rows[0].title)
            assertEquals(
                SecretaryDeadline.Birthday(
                    label = SecretaryMessages.DEADLINE_WITHIN_YEAR,
                    date = LocalDate.of(2000, 6, 15),
                ),
                panel.rows[0].deadline,
            )
            assertNull(panel.rows[0].amount, "the birthday row has no money amount")
            assertEquals(SecretaryMessages.KIND_HEATING, panel.rows[1].title)
            assertEquals(SecretaryDeadline.Monthly, panel.rows[1].deadline)
            assertEquals("5", panel.rows[1].amount)
            assertFalse(panel.isJournalEmpty)
            assertNull(panel.emptyState)
        }
    }

    @Test
    fun `table rows mirror the journal with content labels deadlines and whole amounts`() {
        val session = secretarySession(
            birthday = LocalDate.of(1975, 6, 15),
            deposits = moneySlot(index = 5, amount = "200.00"),
            depositMaturity = termSlot(index = 5, term = 2.0),
            loans = moneySlot(index = 3, amount = "500.00"),
            loanDue = termSlot(index = 3, term = 3.0),
        )
        SecretaryFixture(session).use { fixture ->
            fixture.component.openSecretaryPanel()

            val rows = assertNotNull(fixture.component.secretaryPanel.value).rows

            assertEquals(
                listOf(
                    SecretaryRowKind.DEPOSIT,
                    SecretaryRowKind.LOAN,
                    SecretaryRowKind.BIRTHDAY,
                    SecretaryRowKind.HEATING,
                ),
                rows.map { row -> row.kind },
            )
            assertEquals(SecretaryMessages.KIND_DEPOSIT, rows[0].title)
            assertEquals(SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(2)), rows[0].deadline)
            assertEquals("200", rows[0].amount)
            assertEquals(SecretaryMessages.KIND_LOAN, rows[1].title)
            assertEquals(SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(3)), rows[1].deadline)
            assertEquals("500", rows[1].amount)
            assertEquals(
                SecretaryDeadline.Birthday(SecretaryMessages.DEADLINE_WITHIN_YEAR, LocalDate.of(2000, 6, 15)),
                rows[2].deadline,
            )
            assertEquals("5", rows[3].amount)
        }
    }

    @Test
    fun `birthday today uses the today notation`() {
        val session = secretarySession(
            date = LocalDate.of(2000, 6, 15),
            birthday = LocalDate.of(1975, 6, 15),
        )
        SecretaryFixture(session).use { fixture ->
            fixture.component.openSecretaryPanel()

            val birthday = assertNotNull(fixture.component.secretaryPanel.value)
                .rows
                .single { row -> row.kind == SecretaryRowKind.BIRTHDAY }
            assertEquals(
                SecretaryDeadline.Birthday(SecretaryMessages.DEADLINE_TODAY, LocalDate.of(2000, 6, 15)),
                birthday.deadline,
            )
        }
    }

    @Test
    fun `birthday later this month is within the year, not today`() {
        val session = secretarySession(
            date = LocalDate.of(2000, 1, 1),
            birthday = LocalDate.of(1975, 1, 10),
        )
        SecretaryFixture(session).use { fixture ->
            fixture.component.openSecretaryPanel()

            val birthday = assertNotNull(fixture.component.secretaryPanel.value)
                .rows
                .single { row -> row.kind == SecretaryRowKind.BIRTHDAY }
            assertEquals(
                SecretaryDeadline.Birthday(SecretaryMessages.DEADLINE_WITHIN_YEAR, LocalDate.of(2000, 1, 10)),
                birthday.deadline,
                "a birthday less than a month away is not today",
            )
        }
    }

    @Test
    fun `zero heating amount is displayed as zero`() {
        SecretaryFixture(secretarySession(heating = "0.00")).use { fixture ->
            fixture.component.openSecretaryPanel()

            val heating = assertNotNull(fixture.component.secretaryPanel.value)
                .rows
                .single { row -> row.kind == SecretaryRowKind.HEATING }
            assertEquals("0", heating.amount)
        }
    }

    @Test
    fun `empty projection shows the explicit empty state`() {
        val emptyJournal = ObligationJournal(rows = emptyList(), summary = ObligationSummary())
        SecretaryFixture(secretarySession(), projectJournal = { emptyJournal }).use { fixture ->
            fixture.component.openSecretaryPanel()

            val panel = assertNotNull(fixture.component.secretaryPanel.value)
            assertTrue(panel.rows.isEmpty())
            assertTrue(panel.isJournalEmpty)
            assertEquals(SecretaryMessages.EMPTY_STATE, panel.emptyState)
        }
    }

    // Негативы: журнал не хранится между публикациями, движок не вызывается

    @Test
    fun `journal is projected on open and on every publication but never kept between them`() {
        var projections = 0
        val projector: (GameSession) -> ObligationJournal = { snapshot ->
            projections += 1
            ObligationJournalProjection.project(snapshot)
        }
        val session = secretarySession()
        SecretaryFixture(session, projectJournal = projector).use { fixture ->
            val component = fixture.component

            component.openSecretaryPanel()
            assertEquals(1, projections)

            fixture.snapshot.value = session.copy(player = session.player.copy(balance = BigDecimal("1234.00")))
            assertEquals(2, projections)
            assertEquals("1234", assertNotNull(component.secretaryPanel.value).summary.balance)

            fixture.snapshot.value = fixture.snapshot.value.copy(
                player = session.player.copy(balance = BigDecimal("4321.00")),
            )
            assertEquals(3, projections)
            assertEquals("4321", assertNotNull(component.secretaryPanel.value).summary.balance)

            component.closeSecretaryPanel()
            assertEquals(3, projections, "closing must not project")

            component.openSecretaryPanel()
            assertEquals(4, projections, "reopening projects the current snapshot again")
            assertEquals("4321", assertNotNull(component.secretaryPanel.value).summary.balance)
        }
    }

    @Test
    fun `opening and closing keep the snapshot and never call the engine`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val ticker = PartyTestTicker()
            val engine = GameEngine(
                scope = scope,
                session = secretarySession(),
                random = SeededRandomSource(seed = 42),
                ticker = ticker,
            )
            val component = SecretaryPanelComponent(
                snapshot = engine.state,
                pauseHold = PauseHoldComponent(ticker),
                scope = scope,
            )
            val before = engine.state.value

            component.openSecretaryPanel()
            component.togglePause()
            component.togglePause()
            component.closeSecretaryPanel()

            assertSame(before, engine.state.value, "the window must not change the snapshot")
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls, "only the pause is touched")
        } finally {
            scope.cancel()
        }
    }

    // Фикстуры снимка и слотов

    private fun secretarySession(
        date: LocalDate = GameSession.START_DATE,
        birthday: LocalDate = LocalDate.of(1975, 6, 15),
        balance: String = "60000.00",
        carValue: String = "2500.75",
        houseValue: String = "8000.25",
        oil: Double = 200.4,
        land: Double = 75.6,
        heating: String = "5.00",
        loans: List<BigDecimal> = moneyZeros(),
        loanDue: List<Double> = termZeros(),
        deposits: List<BigDecimal> = moneyZeros(),
        depositMaturity: List<Double> = termZeros(),
    ): GameSession {
        val base = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))
        return base.copy(
            date = date,
            player = base.player.copy(
                balance = BigDecimal(balance),
                birthday = birthday,
            ),
            estate = base.estate.copy(
                car = base.estate.car.copy(value = BigDecimal(carValue)),
                house = base.estate.house.copy(value = BigDecimal(houseValue)),
                oil = oil,
                land = land,
            ),
            world = base.world.copy(heatingOilCost = BigDecimal(heating)),
            bank = base.bank.copy(
                loans = loans,
                loanDue = loanDue,
                deposits = deposits,
                depositMaturity = depositMaturity,
            ),
        )
    }

    private fun moneySlot(index: Int, amount: String): List<BigDecimal> =
        List(BankState.MONTHS_COUNT) { month ->
            if (month == index) BigDecimal(amount) else BigDecimal("0.00")
        }

    private fun termSlot(index: Int, term: Double): List<Double> =
        List(BankState.MONTHS_COUNT) { month -> if (month == index) term else 0.0 }

    private fun moneyZeros(): List<BigDecimal> = List(BankState.MONTHS_COUNT) { BigDecimal("0.00") }

    private fun termZeros(): List<Double> = List(BankState.MONTHS_COUNT) { 0.0 }

    /**
     * Кейс владеет scope, потоком снимка и единым интервалом удержания; подписка
     * компонента на публикации живёт в scope и снимается в [close].
     */
    private class SecretaryFixture(
        session: GameSession,
        projectJournal: (GameSession) -> ObligationJournal = ObligationJournalProjection::project,
        anyOtherSceneOpen: () -> Boolean = { false },
    ) : AutoCloseable {

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        val snapshot = MutableStateFlow(session)

        val ticker = PartyTestTicker()

        val component = SecretaryPanelComponent(
            snapshot = snapshot,
            pauseHold = PauseHoldComponent(ticker),
            scope = scope,
            projectJournal = projectJournal,
            anyOtherSceneOpen = anyOtherSceneOpen,
        )

        override fun close() {
            scope.cancel()
        }
    }
}
