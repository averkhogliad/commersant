package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.averkhoglyad.commersant.core.application.bank.BankOperations
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

/** Подставной тикер: продвижение времени в тестах движка идёт прямыми вызовами [GameEngine.advance]. */
private class BankTickerStub : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

/**
 * Источник случайности с заранее заданной последовательностью розыгрышей.
 *
 * Повторяет подход `GameEngineTest.ScriptedRandomSource`: целые и дробные розыгрыши
 * скрипторируются раздельными очередями, запрошенные диапазоны фиксируются. Нужен, чтобы
 * доказать: банковские интенты не расходуют розыгрыши единого потока партии и не сдвигают
 * последовательность месячных закрытий.
 */
private class ScriptedBankRandomSource(vararg values: Int) : RandomSource {

    private val intQueue = ArrayDeque(values.toList())
    private val doubleQueue = ArrayDeque<Double>()

    /** Диапазоны всех запрошенных `nextInt` в порядке вызова. */
    val requestedBounds = mutableListOf<IntRange>()

    fun withDoubles(vararg values: Double): ScriptedBankRandomSource = apply {
        doubleQueue.addAll(values.toList())
    }

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        requestedBounds += fromInclusive until untilExclusive
        val value = intQueue.removeFirstOrNull()
            ?: error("unexpected nextInt($fromInclusive, $untilExclusive): no scripted values left")
        check(value in fromInclusive until untilExclusive) {
            "scripted value $value is out of requested range [$fromInclusive, $untilExclusive)"
        }
        return value
    }

    override fun nextDouble(): Double = doubleQueue.removeFirstOrNull()
        ?: error("unexpected nextDouble(): no scripted values left")

    /** Число неиспользованных розыгрышей; ненулевое значение означает лишний вызов. */
    val remaining: Int get() = intQueue.size + doubleQueue.size
}

private val JANUARY_1 = LocalDate.of(1999, 1, 1)
private val APRIL_30 = LocalDate.of(1999, 4, 30)
private val MAY_1 = LocalDate.of(1999, 5, 1)

private fun bankEngine(
    scope: CoroutineScope,
    session: GameSession,
    random: RandomSource = SeededRandomSource(seed = 42),
) = GameEngine(scope = scope, session = session, random = random, ticker = BankTickerStub())

/** Сборная сессия с заданным балансом, банковскими итогами и мировыми ставками. */
private fun bankSession(
    date: LocalDate = JANUARY_1,
    balance: String = "1000.00",
    depositsTotal: String = "1000.00",
    loansTotal: String = "500.00",
    creditInterest: Int = 10,
    debtInterest: Int = 20,
): GameSession {
    val base = TestGameSessions.assembled(date = date)
    return base.copy(
        world = base.world
            .withPriceRevision(landPrice = BigDecimal("250.00"), oilPrice = BigDecimal("30.00"))
            .copy(
                creditInterest = creditInterest,
                debtInterest = debtInterest,
            ),
        player = base.player.copy(balance = BigDecimal(balance)),
        bank = base.bank.copy(
            depositsTotal = BigDecimal(depositsTotal),
            loansTotal = BigDecimal(loansTotal),
        ),
    )
}

private fun TestScope.collectBankEvents(engine: GameEngine): MutableList<GameEvent> {
    val events = mutableListOf<GameEvent>()
    backgroundScope.launch { engine.events.collect { event -> events += event } }
    runCurrent()
    return events
}

/**
 * Движковый интент `bank(operation)` по требованиям
 * `openspec/changes/add-bank-mechanics/specs/game/bank-operations/spec.md`
 * («Явный результат операции», «Отказ при непроходимой проверке» на уровне движка)
 * и design §«Интеграция операций с движком».
 */
class BankIntentEngineTest {

    // Критерий 1: операция между тиками обновляет state без сдвига календаря

    @Test
    fun `deposit applied between ticks updates bank snapshot and does not advance calendar`() = runTest {
        val session = bankSession()
        val engine = bankEngine(backgroundScope, session)
        val events = collectBankEvents(engine)
        val emissions = mutableListOf<GameSession>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.state.collect { snapshot -> emissions += snapshot }
        }
        runCurrent()

        engine.advance(1_500)
        val operation = BankOperation.OpenDeposit(BigDecimal("400.00"))
        val result = engine.bank(operation)
        runCurrent()

        // Критерий 2: поток state после Accepted равен снимку с применённой операцией.
        val expected = BankOperations.apply(operation, session).session
        assertEquals(BankOperationResult.Accepted, result)
        assertEquals(expected, engine.state.value)
        assertEquals(session.date, engine.state.value.date)

        val january = session.date.monthValue - 1
        assertEquals(BigDecimal("600.00"), engine.state.value.player.balance)
        assertEquals(BigDecimal("1400.00"), engine.state.value.bank.depositsTotal)
        assertEquals(BigDecimal("400.00"), engine.state.value.bank.deposits[january])
        assertEquals(20.0, engine.state.value.bank.depositRates[january])
        assertEquals(BankOperations.DEPOSIT_TERM_MONTHS, engine.state.value.bank.depositMaturity[january])
        assertEquals(BigDecimal("500.00"), engine.state.value.bank.loansTotal)
        assertEquals(session.bank.loans, engine.state.value.bank.loans)

        assertEquals(listOf(session, expected), emissions)
        assertEquals(emptyList(), events)

        // Операция не сбросила накопленное время: день сменяется следующей дельтой ровно раз.
        engine.advance(1_500)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
        assertEquals(expected.bank, engine.state.value.bank)
    }

    @Test
    fun `loan applied between ticks updates balance totals and loan slot`() = runTest {
        val session = bankSession(balance = "500.00")
        val engine = bankEngine(backgroundScope, session)
        val events = collectBankEvents(engine)

        val operation = BankOperation.TakeLoan(BigDecimal("300.00"))
        val result = engine.bank(operation)
        runCurrent()

        val expected = BankOperations.apply(operation, session).session
        assertEquals(BankOperationResult.Accepted, result)
        assertEquals(expected, engine.state.value)
        assertEquals(session.date, engine.state.value.date)

        val january = session.date.monthValue - 1
        assertEquals(BigDecimal("800.00"), engine.state.value.player.balance)
        assertEquals(BigDecimal("800.00"), engine.state.value.bank.loansTotal)
        assertEquals(BigDecimal("300.00"), engine.state.value.bank.loans[january])
        assertEquals(10.0, engine.state.value.bank.loanRates[january])
        assertEquals(BankOperations.LOAN_TERM_MONTHS, engine.state.value.bank.loanDue[january])
        assertEquals(BigDecimal("1000.00"), engine.state.value.bank.depositsTotal)
        assertEquals(session.bank.deposits, engine.state.value.bank.deposits)

        assertEquals(emptyList(), events)
    }

    // Критерий 3: Rejected не меняет state и не публикует события

    @Test
    fun `rejected operations keep state and publish no events`() = runTest {
        val session = bankSession(balance = "500.00")
        val engine = bankEngine(backgroundScope, session)
        val events = collectBankEvents(engine)
        val emissions = mutableListOf<GameSession>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.state.collect { snapshot -> emissions += snapshot }
        }
        runCurrent()

        val depositResult = engine.bank(BankOperation.OpenDeposit(BigDecimal("500.01")))
        val loanResult = engine.bank(BankOperation.TakeLoan(BigDecimal("1000.01")))
        val nonPositiveResult = engine.bank(BankOperation.OpenDeposit(BigDecimal("0.00")))
        runCurrent()

        assertEquals(
            BankOperationResult.Rejected(BankOperationRejectionReason.INSUFFICIENT_FUNDS),
            depositResult,
        )
        assertEquals(
            BankOperationResult.Rejected(BankOperationRejectionReason.LOAN_LIMIT_EXCEEDED),
            loanResult,
        )
        assertEquals(
            BankOperationResult.Rejected(BankOperationRejectionReason.NON_POSITIVE_AMOUNT),
            nonPositiveResult,
        )
        assertEquals(session, engine.state.value)
        assertEquals(listOf(session), emissions)
        assertEquals(emptyList(), events)
    }

    // Критерии 4-5: банковский интент не сдвигает месячное закрытие и его публикацию

    @Test
    fun `bank operation does not shift month closed sequence on next advance`() = runTest {
        val session = bankSession(date = APRIL_30, debtInterest = 20)
        val random = ScriptedBankRandomSource(1, 1, 1, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75)
        val engine = bankEngine(backgroundScope, session, random)

        val events = mutableListOf<GameEvent>()
        var snapshotAtEvent: GameSession? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                events += event
                snapshotAtEvent = engine.state.value
            }
        }
        runCurrent()

        assertEquals(
            BankOperationResult.Accepted,
            engine.bank(BankOperation.OpenDeposit(BigDecimal("400.00"))),
        )
        engine.advance(3_000)
        runCurrent()

        assertEquals(1, events.size)
        assertEquals(YearMonth.of(1999, 4), (events.single() as MonthClosed).closedMonth)
        assertEquals(MAY_1, engine.state.value.date)

        // Банковский интент не израсходовал ни одного розыгрыша: набор и порядок диапазонов
        // месячного расчёта — прежний (три начисления, доля земли апреля, clamp долговой).
        assertEquals(
            listOf(1..100_000, 1..100_000, 1..100_000, 0..6, 0..8),
            random.requestedBounds,
        )
        assertEquals(0, random.remaining)

        // Публикация «снапшот → событие» сохранена: в обработчике снапшот уже закрыт.
        val observed = snapshotAtEvent ?: error("event was not received")
        assertEquals(MAY_1, observed.date)
        assertEquals(observed, engine.state.value)

        // Следующее продвижение вне границы месяца не добавляет месячных событий.
        engine.advance(3_000)
        runCurrent()
        assertEquals(1, events.size)
        assertEquals(MAY_1.plusDays(1), engine.state.value.date)
    }
}
