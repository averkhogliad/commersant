package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.ports.clock.Clock

/**
 * Монотонный тикер: дельты фактически прошедшего активного времени.
 *
 * Источник времени — инъекция [clock]; период подачи — квант [QUANTUM_MILLIS].
 * Подача конфлируется одним слотом: накапливается монотонный счётчик активного
 * времени, потребитель получает разницу до последнего полученного значения —
 * длительное отставание сжимается в одну дельту всего прошедшего времени,
 * очередь не накапливается (backpressure самокоррекция; design `add-game-time`
 * §«Тикер — подача фактически прошедшего времени с методами паузы»).
 *
 * [pause]/[resume] перезадают базу отсчёта: паузное время не попадает в дельты.
 */
class MonotonicGameTicker(
    private val clock: Clock,
    scope: CoroutineScope,
    private val periodMillis: Long = QUANTUM_MILLIS,
) : GameTicker {

    init {
        require(periodMillis > 0) { "periodMillis must be > 0, was $periodMillis" }
    }

    private var base = clock.monotonicMillis()

    /** Наблюдаемое состояние паузы; источник правды — тикер. */
    private val _paused = MutableStateFlow(false)

    override val paused: StateFlow<Boolean> = _paused

    /** Монотонный счётчик активного времени; подача — разница до полученного значения. */
    private val activeTotal = MutableStateFlow(0L)

    init {
        scope.launch {
            while (true) {
                delay(periodMillis)
                if (_paused.value) continue

                val now = clock.monotonicMillis()
                val elapsed = now - base
                base = now
                if (elapsed > 0) {
                    activeTotal.value += elapsed
                }
            }
        }
    }

    override val deltas: Flow<Long>
        get() {
            var delivered = activeTotal.value
            return activeTotal
                .map { total -> (total - delivered).also { delivered = total } }
                .filter { it > 0 }
        }

    override fun pause() {
        _paused.value = true
    }

    override fun resume() {
        base = clock.monotonicMillis()
        _paused.value = false
    }

    companion object {

        /** Квант подачи — гранулярность тикера, 25 мс. */
        const val QUANTUM_MILLIS: Long = 25
    }
}
