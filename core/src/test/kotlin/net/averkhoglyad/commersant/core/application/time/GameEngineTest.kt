package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Подставной тикер: дельты в тестах движка подаются прямыми вызовами [GameEngine.advance]. */
private class TickerStub : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

private fun engine(scope: CoroutineScope, session: GameSession, config: GameTimeConfig = GameTimeConfig()) =
    GameEngine(scope = scope, session = session, config = config, ticker = TickerStub())

class GameEngineTest {

    // 2.1 Накопление дельт активного времени без дрейфа

    @Test
    fun `fractional deltas accumulate without drift and change day exactly on accumulated day`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(1_000)
        engine.advance(1_000)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(1_000)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `arbitrary splitting of a full day changes the day exactly once`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(700)
        engine.advance(1_200)
        engine.advance(1_100)

        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    // 2.2 Одна смена дня за дельту, избыток отбрасывается

    @Test
    fun `long idle delta changes only one day and starts new day from zero`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(500) // накопление внутри суток
        engine.advance(10_000) // несколько суток за одну дельту

        assertEquals(session.date.plusDays(1), engine.state.value.date)

        engine.advance(2_900) // избыток отброшен: новый день снова копит от нуля
        assertEquals(session.date.plusDays(1), engine.state.value.date)

        engine.advance(100)
        assertEquals(session.date.plusDays(2), engine.state.value.date)
    }

    // 2.3 Честные переходы календаря

    @Test
    fun `short month transition goes to may 1`() = runTest {
        val session = TestGameSessions.assembled(date = LocalDate.of(1999, 4, 30))
        val engine = engine(backgroundScope, session)

        engine.advance(3_000)

        assertEquals(LocalDate.of(1999, 5, 1), engine.state.value.date)
    }

    @Test
    fun `year transition goes to january 1 of next year`() = runTest {
        val session = TestGameSessions.assembled(date = LocalDate.of(1999, 12, 31))
        val engine = engine(backgroundScope, session)

        engine.advance(3_000)

        assertEquals(LocalDate.of(2000, 1, 1), engine.state.value.date)
    }

    // 2.4 Отсутствие обработки вне смены дня

    @Test
    fun `delta below day duration leaves session unchanged`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(2_999)

        assertEquals(session, engine.state.value)
    }

    // 2.5 Длительность дня в конфигурации и intent смены скорости

    @Test
    fun `default config changes day after three seconds`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(2_999)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(1)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `non-default config changes day after its duration`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session, GameTimeConfig(dayDurationMillis = 5_000))

        engine.advance(4_999)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(1)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `setDayDuration keeps accumulated time and day changes on next delta`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(1_500)
        engine.setDayDuration(1_000)

        engine.advance(100)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `setDayDuration does not reset accumulated time below new duration`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        engine.advance(1_500)
        engine.setDayDuration(2_000)

        engine.advance(400)
        assertEquals(session.date, engine.state.value.date)

        engine.advance(100)
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `rejects zero day duration in config and intent`() = runTest {
        val session = TestGameSessions.assembled()

        assertFailsWith<IllegalArgumentException> {
            GameEngine(scope = backgroundScope, session = session, config = GameTimeConfig(dayDurationMillis = 0), ticker = TickerStub())
        }

        val engine = engine(backgroundScope, session)
        assertFailsWith<IllegalArgumentException> { engine.setDayDuration(0) }
    }

    // 2.6 Публикация полных снапшотов

    @Test
    fun `equal snapshots are not re-emitted and day change emits exactly once`() = runTest {
        val session = TestGameSessions.assembled()
        val engine = engine(backgroundScope, session)

        val emissions = mutableListOf<GameSession>()
        backgroundScope.launch { engine.state.collect { emissions += it } }
        runCurrent()

        assertEquals(listOf(session), emissions)

        engine.advance(2_999)
        runCurrent()
        assertEquals(1, emissions.size)

        engine.advance(1)
        runCurrent()
        assertEquals(2, emissions.size)
        assertEquals(session.copy(date = session.date.plusDays(1)), emissions[1])
        assertEquals(session.date.plusDays(1), engine.state.value.date)
    }

    @Test
    fun `rejects negative delta`() = runTest {
        val engine = engine(backgroundScope, TestGameSessions.assembled())

        assertFailsWith<IllegalArgumentException> { engine.advance(-1) }
    }
}
