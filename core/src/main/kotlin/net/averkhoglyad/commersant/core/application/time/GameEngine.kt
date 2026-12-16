package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.application.bank.BankOperations
import net.averkhoglyad.commersant.core.application.estate.EstateTrade
import net.averkhoglyad.commersant.core.application.loop.TickAccumulator
import net.averkhoglyad.commersant.core.application.month.MonthClose
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.time.GameCalendar
import net.averkhoglyad.commersant.core.ports.random.RandomSource

/**
 * Движок: превращает дельты тикера в движение календарного времени партии (ADR 0004).
 *
 * Накопление дельт без дрейфа — [TickAccumulator]; при достижении длительности дня из
 * [config] день сменяется ровно один раз, избыток сверх одних суток отбрасывается.
 * Смена дня — [GameCalendar.nextDay]: дату и день недели гарантирует `LocalDate`.
 * Публикация — полный иммутабельный снапшот [state]: наблюдаемые поля меняются только
 * при смене дня и по intents, накопитель времени суток в снапшот не входит.
 * Рядом со снапшотом публикуется поток состояния имущества [estate]: он обновляется вместе
 * со снапшотом в той же смене дня и всегда равен полю [GameSession.estate] актуального
 * снапшота; источник истины — по-прежнему [state]
 * (`openspec/changes/add-estate-state/specs/game/estate/spec.md`).
 *
 * Месяц закрывается, когда наступившая дата — первое число: тогда [MonthClose] применяет
 * заглушечный месячный расчёт к снапшоту, и только после публикации обновлённого снапшота
 * в [events] отправляется [net.averkhoglyad.commersant.core.domain.event.MonthClosed]
 * (`openspec/changes/add-month-events/specs/game/month/spec.md`). Если наступивший день —
 * 1 января, следом за месяцем публикуется [net.averkhoglyad.commersant.core.domain.event.YearClosed]
 * с закрывшимся годом: декабрьская граница месяца и граница года совпадают, порядок пары
 * «месяц, затем год» — контракт потока (`openspec/changes/add-year-events/specs/game/year/spec.md`).
 * События — уведомления at-most-once: они не воспроизводятся позднему подписчику и теряются
 * без подписчика; источник истины — [state].
 *
 * [random] — единый источник случайности партии: движок его не создаёт и не
 * переинициализирует, поэтому месячные розыгрыши продолжают последовательность старта и
 * успешных покупок уровневых активов, а покупки — последовательность месяца.
 *
 * Интенты: [advance] (подача дельты; тесты и программные пути), [setDayDuration]
 * (смена скорости без перезапуска партии и без сброса накопленного времени), [bank]
 * (банковская операция игрока поверх чистой [BankOperations.apply], без событий)
 * и [trade] (сделка с имуществом поверх чистой [EstateTrade.apply], без событий).
 */
class GameEngine(
    scope: CoroutineScope,
    session: GameSession,
    private val random: RandomSource,
    config: GameTimeConfig = GameTimeConfig(),
    ticker: GameTicker,
) {

    private companion object {
        /** Размер буфера событий: месячные события редки, переполнение означает медленного подписчика. */
        const val EVENTS_BUFFER_CAPACITY = 16
    }

    private var accumulator = TickAccumulator(config.dayDurationMillis)
    private var current: GameSession = session

    private val mutableState = MutableStateFlow(session)
    private val mutableEstate = MutableStateFlow(session.estate)
    private val mutableEvents = MutableSharedFlow<GameEvent>(
        replay = 0,
        extraBufferCapacity = EVENTS_BUFFER_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Полный иммутабельный снапшот состояния партии. */
    val state: StateFlow<GameSession> = mutableState

    /**
     * Поток состояния имущества рядом со снапшотом.
     *
     * Новый подписчик получает текущее значение при подключении; значение всегда равно
     * полю имущества [GameSession.estate] актуального [state]. Имущество обновляется
     * движком вместе со снапшотом при смене дня и при применении торгового интента
     * [trade] — в одном синхронизированном блоке с внутренним снапшотом. Движок не
     * создаёт отдельного источника случайности для потока и не расходует на него
     * розыгрыши партии.
     */
    val estate: StateFlow<Estate> = mutableEstate

    /** Поток событий движка; at-most-once, без воспроизведения позднему подписчику. */
    val events: Flow<GameEvent> = mutableEvents.asSharedFlow()

    init {
        scope.launch {
            ticker.deltas.collect { delta -> advance(delta) }
        }
    }

    /**
     * Единая точка публикации снапшота и потока имущества (design D1
     * `openspec/changes/refactor-party-machinery/design.md`): внутренний [current] и оба
     * потока обновляются одним блоком, поэтому [estate] всегда равен
     * [GameSession.estate] актуального [state]. Поле [current] присваивается только здесь.
     */
    private fun publish(session: GameSession) {
        current = session
        mutableState.value = session
        mutableEstate.value = session.estate
    }

    /** Подача дельты активного времени, мс; одна смена дня за дельту, избыток отбрасывается. */
    @Synchronized
    fun advance(deltaMillis: Long) {
        require(deltaMillis >= 0) { "deltaMillis must be >= 0, was $deltaMillis" }

        if (accumulator.advance(deltaMillis) == 0) {
            return
        }

        accumulator.reset()

        val previousDate = current.date
        val nextDate = GameCalendar.nextDay(previousDate)

        if (nextDate.dayOfMonth != 1) {
            publish(current.copy(date = nextDate))
            return
        }

        val monthClose = MonthClose.close(
            session = current,
            previousDate = previousDate,
            nextDate = nextDate,
            random = random,
        )

        // Снапшот обновляется до события: подписчик в обработчике видит уже применённые эффекты.
        publish(monthClose.session.copy(date = nextDate))
        mutableEvents.tryEmit(monthClose.event)

        // Декабрьская граница месяца совпадает с границей года: наступившее 1 января —
        // единственный признак закрытия года. Пара публикуется согласованно, месяцем вперёд.
        if (nextDate.monthValue == 1 && nextDate.dayOfMonth == 1) {
            mutableEvents.tryEmit(YearClosed(closedYear = previousDate.year))
        }
    }

    /**
     * Intent смены длительности игрового дня на лету (мс).
     *
     * Накопленное время суток переносится в новый накопитель без сброса:
     * если оно превышает новую длительность, день сменяется следующей поданной дельтой.
     */
    @Synchronized
    fun setDayDuration(dayDurationMillis: Long) {
        require(dayDurationMillis > 0) { "dayDurationMillis must be > 0, was $dayDurationMillis" }

        accumulator = TickAccumulator(dayDurationMillis, initialRemainderMillis = accumulator.remainderMillis)
    }

    /**
     * Intent банковской операции игрока (вклад или заём) поверх чистой
     * [BankOperations.apply] (`openspec/changes/add-bank-mechanics/design.md`,
     * §«Интеграция операций с движком»).
     *
     * При [BankOperationResult.Accepted] снимок [state] обновляется применённой операцией
     * одним блоком с внутренним [current]; при [BankOperationResult.Rejected] состояние и
     * поток событий не трогаются. Банковские интенты события не публикуют: единственный
     * источник истины — [state]. Взаимная синхронизация с [advance] и [setDayDuration] —
     * тем же монитором экземпляра.
     */
    @Synchronized
    fun bank(operation: BankOperation): BankOperationResult {
        val outcome = BankOperations.apply(operation, current)
        if (outcome.result is BankOperationResult.Accepted) {
            publish(outcome.session)
        }
        return outcome.result
    }

    /**
     * Intent сделки с имуществом игрока поверх чистой [EstateTrade.apply]
     * (`openspec/changes/add-estate-market/specs/game/estate-trade/spec.md`,
     * design §«Интеграция с движком и потоком имущества»).
     *
     * Покупка уровневого актива и страховка вычисляются [EstateTrade.apply] целиком до
     * публикации в одном `@Synchronized` блоке: новый снимок публикуется ровно один раз
     * через [publish], поэтому частично применённого состояния (например, покупки без
     * страховки) не существует. При [EstateTradeResult.Accepted] снимок [state] и поток
     * [estate] обновляются одним блоком с внутренним [current]: значение потока имущества
     * всегда равно [GameSession.estate] актуального снапшота. При
     * [EstateTradeResult.Rejected] состояние и оба потока не трогаются. Сделки события
     * не публикуют и не создают отдельного источника случайности: успешная покупка
     * уровневого актива расходует ровно один `RandomReal` общего [random], остальные
     * интенты розыгрыши партии не расходуют; равные снимок и состояние [random] дают
     * равный результат.
     * Взаимная синхронизация с [advance], [setDayDuration] и [bank] — тем же монитором
     * экземпляра, поэтому публикации не содержат частично применённых состояний.
     */
    @Synchronized
    fun trade(intent: EstateTradeIntent): EstateTradeResult {
        val outcome = EstateTrade.apply(intent, current, random)
        if (outcome.result is EstateTradeResult.Accepted) {
            publish(outcome.session)
        }
        return outcome.result
    }
}
