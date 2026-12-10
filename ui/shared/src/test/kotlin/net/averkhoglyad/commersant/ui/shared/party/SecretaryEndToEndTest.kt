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
import net.averkhoglyad.commersant.core.domain.secretary.ObligationJournalProjection
import net.averkhoglyad.commersant.core.domain.secretary.ObligationRow
import net.averkhoglyad.commersant.core.domain.secretary.ObligationSummary
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import net.averkhoglyad.commersant.ui.shared.content.SecretaryMessages
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Сквозные сценарии окна Секретаря на живом движке с фиксированным источником
 * (`openspec` задачи 5.1 change `add-secretary-ui`; design §«Стратегия проверки»).
 *
 * Сценарий проходит цепочку целиком: старт партии `startNewGame` → живой `GameEngine`
 * → банковские интенты движка (кредит и вклад) → закрытия месяца реальной механикой
 * `MonthClose` → координация `PartyComponent` → состояние окна Секретаря. Источник
 * случайности один и фиксированный: старт, месячные расчёты и проверки используют
 * один и тот же `SeededRandomSource`, поэтому сценарий повторяем. Проекция журнала
 * вызывается на каждом шаге из текущего снимка и не расходует розыгрыши.
 *
 * Эксклюзивность и пауза проверяются на том же живом компоненте: окно не пускает
 * банковскую панель и панель имущества, пришедшее сообщение закрытия месяца остаётся
 * выше окна, а пауза окна сохраняется; после закрытия окна время возобновляется.
 * Пустое состояние журнала проверяется на синтетической пустой проекции в
 * `SecretaryPanelComponentTest`: реальный снимок всегда содержит строки дня рождения
 * и отопления (spec `game/secretary` R2).
 */
class SecretaryEndToEndTest {

    @Test
    fun `start game journal keeps only birthday and heating and projection spends no randomness`() {
        val random = CountingRandomSource(seed = 42)
        val start = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), random)
        val drawsAfterStart = random.draws

        val journal = ObligationJournalProjection.project(start)

        assertEquals(
            drawsAfterStart,
            random.draws,
            "the journal projection must not draw from the party random source",
        )
        assertEquals(
            listOf(ObligationRow.Birthday::class, ObligationRow.Heating::class),
            journal.rows.map { row -> row::class },
            "the start snapshot has no bank slots: only birthday and heating rows",
        )
        assertEquals(ObligationSummary(), journal.summary, "no bank obligations means the zero summary")
        assertFalse(journal.rows.any { row -> row is ObligationRow.LoanRepayment })
        assertFalse(journal.rows.any { row -> row is ObligationRow.DepositPayout })

        // Проекция детерминирована и не трогает источник случайности повторно.
        val repeated = ObligationJournalProjection.project(start)
        assertEquals(journal, repeated)
        assertEquals(drawsAfterStart, random.draws)
    }

    @Test
    fun `loan and deposit taken on the live engine appear in the journal and month closes settle them`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val random = CountingRandomSource(seed = 42)
            val start = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), random)
            val ticker = PartyTestTicker()
            val engine = GameEngine(scope = scope, session = start, random = random, ticker = ticker)
            val component = PartyComponent(engine = engine, ticker = ticker, scope = scope)

            // Старт: окно открывается на живом снимке, банковских строк нет, время стоит.
            component.openSecretaryPanel()
            var panel = assertNotNull(component.secretaryPanel.value)
            assertEquals(listOf(SecretaryRowKind.BIRTHDAY, SecretaryRowKind.HEATING), kinds(panel))
            assertEquals(start.player.name, panel.summary.name)
            assertEquals(PartyMoneyFormat.formatGrobels(start.player.balance), panel.summary.balance)
            assertEquals(start.date, panel.summary.date)
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
            assertTrue(component.paused.value)

            // Окно эксклюзивно: панели при открытом окне не открываются.
            component.openBankPanel()
            component.openEstatePanel()
            assertNull(component.bankPanel.value)
            assertNull(component.estatePanel.value)
            assertNotNull(component.secretaryPanel.value)

            // Кредит и вклад через живой движок: строки появляются со сроками и суммами.
            val slot = start.date.monthValue - 1
            assertEquals(
                BankOperationResult.Accepted,
                engine.bank(BankOperation.TakeLoan(BigDecimal("1000.00"))),
            )
            assertEquals(
                BankOperationResult.Accepted,
                engine.bank(BankOperation.OpenDeposit(BigDecimal("400.00"))),
            )

            panel = assertNotNull(component.secretaryPanel.value)
            assertEquals(
                listOf(
                    SecretaryRowKind.LOAN,
                    SecretaryRowKind.DEPOSIT,
                    SecretaryRowKind.BIRTHDAY,
                    SecretaryRowKind.HEATING,
                ),
                kinds(panel),
            )
            assertEquals(
                SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(2)),
                row(panel, SecretaryRowKind.LOAN).deadline,
            )
            assertEquals(
                SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(3)),
                row(panel, SecretaryRowKind.DEPOSIT).deadline,
            )
            val afterBank = engine.state.value
            assertEquals(
                PartyMoneyFormat.formatGrobels(afterBank.bank.loans[slot]),
                row(panel, SecretaryRowKind.LOAN).amount,
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(afterBank.bank.deposits[slot]),
                row(panel, SecretaryRowKind.DEPOSIT).amount,
            )
            assertEquals(MoneyMath.of(1000), ObligationJournalProjection.project(afterBank).summary.payable)
            assertEquals(MoneyMath.of(400), ObligationJournalProjection.project(afterBank).summary.receivable)
            assertEquals(MoneyMath.of(-600), ObligationJournalProjection.project(afterBank).summary.net)

            // Январь: сроки тикают, строки остаются; сводка окна актуализируется.
            advanceTo(engine, LocalDate.of(2000, 2, 1))
            val closedJanuary = engine.state.value
            assertEquals(1.0, closedJanuary.bank.loanDue[slot])
            assertEquals(2.0, closedJanuary.bank.depositMaturity[slot])

            panel = assertNotNull(component.secretaryPanel.value)
            assertEquals(
                listOf(
                    SecretaryRowKind.LOAN,
                    SecretaryRowKind.DEPOSIT,
                    SecretaryRowKind.BIRTHDAY,
                    SecretaryRowKind.HEATING,
                ),
                kinds(panel),
            )
            assertEquals(
                SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(1)),
                row(panel, SecretaryRowKind.LOAN).deadline,
            )
            assertEquals(
                SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(2)),
                row(panel, SecretaryRowKind.DEPOSIT).deadline,
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closedJanuary.player.balance),
                panel.summary.balance,
                "the summary follows the month-close snapshot",
            )
            assertEquals(closedJanuary.date, panel.summary.date)

            // Сообщение закрытия месяца выше окна; пауза окна сохраняется.
            assertNotNull(component.message.value)
            assertNotNull(component.secretaryPanel.value)
            component.openBankPanel()
            assertNull(component.bankPanel.value, "the message and the window keep the bank panel closed")
            confirmAllMessages(component)
            assertEquals(listOf(TickerCall.PAUSE), ticker.calls)
            assertTrue(component.paused.value)

            // Февраль: кредит погашен, его строка исчезает; вклад ещё ждёт срока.
            advanceTo(engine, LocalDate.of(2000, 3, 1))
            val closedFebruary = engine.state.value
            assertEquals(0, closedFebruary.bank.loans[slot].signum())
            assertEquals(0.0, closedFebruary.bank.loanDue[slot])
            assertTrue(closedFebruary.bank.deposits[slot].signum() > 0)
            assertEquals(1.0, closedFebruary.bank.depositMaturity[slot])

            panel = assertNotNull(component.secretaryPanel.value)
            assertEquals(
                listOf(SecretaryRowKind.DEPOSIT, SecretaryRowKind.BIRTHDAY, SecretaryRowKind.HEATING),
                kinds(panel),
            )
            assertEquals(
                SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(1)),
                row(panel, SecretaryRowKind.DEPOSIT).deadline,
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closedFebruary.bank.deposits[slot]),
                row(panel, SecretaryRowKind.DEPOSIT).amount,
            )
            assertEquals(
                PartyMoneyFormat.formatGrobels(closedFebruary.player.balance),
                panel.summary.balance,
                "the summary follows the February close",
            )
            assertEquals(closedFebruary.date, panel.summary.date)
            val februaryJournal = ObligationJournalProjection.project(closedFebruary)
            assertEquals(MoneyMath.of(0), februaryJournal.summary.payable)
            assertEquals(closedFebruary.bank.deposits[slot], februaryJournal.summary.receivable)
            assertEquals(closedFebruary.bank.deposits[slot], februaryJournal.summary.net)
            confirmAllMessages(component)

            // Март: вклад выплачен, банковских строк и сумм сводки больше нет.
            advanceTo(engine, LocalDate.of(2000, 4, 1))
            val closedMarch = engine.state.value
            assertEquals(0, closedMarch.bank.deposits[slot].signum())
            assertEquals(0.0, closedMarch.bank.depositMaturity[slot])
            assertEquals(0, closedMarch.bank.loansTotal.signum())
            assertEquals(0, closedMarch.bank.depositsTotal.signum())

            panel = assertNotNull(component.secretaryPanel.value)
            assertEquals(listOf(SecretaryRowKind.BIRTHDAY, SecretaryRowKind.HEATING), kinds(panel))
            assertEquals(ObligationSummary(), ObligationJournalProjection.project(closedMarch).summary)
            assertFalse(panel.rows.any { row -> row.kind == SecretaryRowKind.LOAN || row.kind == SecretaryRowKind.DEPOSIT })
            assertEquals(
                PartyMoneyFormat.formatGrobels(closedMarch.player.balance),
                panel.summary.balance,
                "the summary follows the March close",
            )
            assertEquals(closedMarch.date, panel.summary.date)
            confirmAllMessages(component)

            // Закрытие окна снимает паузу и возвращает время в движение.
            component.closeSecretaryPanel()
            assertNull(component.secretaryPanel.value)
            assertEquals(listOf(TickerCall.PAUSE, TickerCall.RESUME), ticker.calls)
            assertFalse(component.paused.value)
        } finally {
            scope.cancel()
        }
    }

    private fun advanceTo(engine: GameEngine, target: LocalDate) {
        val days = ChronoUnit.DAYS.between(engine.state.value.date, target).toInt()
        require(days > 0) { "target $target must be after ${engine.state.value.date}" }
        repeat(days) { engine.advance(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS) }
        assertEquals(target, engine.state.value.date)
    }

    private fun confirmAllMessages(component: PartyComponent) {
        var guard = 0
        while (component.message.value != null) {
            component.confirmCurrentMessage()
            guard += 1
            check(guard <= MESSAGES_GUARD) { "message queue did not drain" }
        }
    }

    private fun kinds(panel: SecretaryPanelState): List<SecretaryRowKind> =
        panel.rows.map { row -> row.kind }

    private fun row(panel: SecretaryPanelState, kind: SecretaryRowKind): SecretaryRowState =
        panel.rows.single { row -> row.kind == kind }

    /**
     * Источник случайности с фиксированным зерном и счётчиком розыгрышей: журнал
     * не должен расходовать поток партии, а старт и закрытия месяца идут по одному
     * и тому же воспроизводимому источнику.
     */
    private class CountingRandomSource(seed: Long) : RandomSource {

        private val delegate = SeededRandomSource(seed = seed)

        var draws: Int = 0
            private set

        override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
            draws += 1
            return delegate.nextInt(fromInclusive = fromInclusive, untilExclusive = untilExclusive)
        }

        override fun nextDouble(): Double {
            draws += 1
            return delegate.nextDouble()
        }
    }

    private companion object {
        /** Страховка от зацикливания дренажа очереди сообщений в кейсе. */
        const val MESSAGES_GUARD: Int = 8
    }
}
