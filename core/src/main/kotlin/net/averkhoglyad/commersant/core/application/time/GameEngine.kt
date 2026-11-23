package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.application.loop.TickAccumulator
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.time.GameCalendar

/**
 * Движок: превращает дельты тикера в движение календарного времени партии (ADR 0004).
 *
 * Накопление дельт без дрейфа — [TickAccumulator]; при достижении длительности дня из
 * [config] день сменяется ровно один раз, избыток сверх одних суток отбрасывается.
 * Смена дня — [GameCalendar.nextDay]: дату и день недели гарантирует `LocalDate`.
 * Публикация — полный иммутабельный снапшот [state]: наблюдаемые поля меняются только
 * при смене дня и по intents, накопитель времени суток в снапшот не входит.
 *
 * Интенты: [advance] (подача дельты; тесты и программные пути) и [setDayDuration]
 * (смена скорости без перезапуска партии и без сброса накопленного времени).
 */
class GameEngine(
    scope: CoroutineScope,
    session: GameSession,
    config: GameTimeConfig = GameTimeConfig(),
    ticker: GameTicker,
) {

    private var accumulator = TickAccumulator(config.dayDurationMillis)
    private var current: GameSession = session

    private val mutableState = MutableStateFlow(session)

    /** Полный иммутабельный снапшот состояния партии. */
    val state: StateFlow<GameSession> = mutableState

    init {
        scope.launch {
            ticker.deltas.collect { delta -> advance(delta) }
        }
    }

    /** Подача дельты активного времени, мс; одна смена дня за дельту, избыток отбрасывается. */
    @Synchronized
    fun advance(deltaMillis: Long) {
        require(deltaMillis >= 0) { "deltaMillis must be >= 0, was $deltaMillis" }

        if (accumulator.advance(deltaMillis) == 0) {
            return
        }

        accumulator.reset()
        current = current.copy(date = GameCalendar.nextDay(current.date))
        mutableState.value = current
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
}
