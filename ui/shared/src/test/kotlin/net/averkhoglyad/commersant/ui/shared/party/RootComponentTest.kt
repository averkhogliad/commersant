package net.averkhoglyad.commersant.ui.shared.party

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.DecomposeSettings
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import net.averkhoglyad.commersant.core.application.month.MonthClose
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.application.time.GameTimeConfig
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.PlayerName
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Подставной тикер: в составных тестах сборки дельты не подаются. */
private class StubTicker : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

/** Тикер с управляемой подачей дельт: позволяет прокрутить партию до границы месяца. */
private class FlowTicker : GameTicker {
    private val mutableDeltas = MutableSharedFlow<Long>(extraBufferCapacity = 128)

    override val deltas: Flow<Long> = mutableDeltas
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)

    override fun pause() = Unit
    override fun resume() = Unit

    /** Подаёт дельту синхронно; движок на `Dispatchers.Unconfined` обрабатывает её сразу. */
    fun tick(deltaMillis: Long) {
        check(mutableDeltas.tryEmit(deltaMillis)) { "ticker delta buffer overflow" }
    }
}

class NameInputComponentTest {

    @Test
    fun `starts with default name`() {
        val component = NameInputComponent(onConfirm = {})

        assertEquals(PlayerNameDefaults.DEFAULT, component.state.value.value)
        assertTrue(component.state.value.isConfirmEnabled)
    }

    @Test
    fun `allows editing the name`() {
        val component = NameInputComponent(onConfirm = {})

        component.onNameChange("Пётр")

        assertEquals("Пётр", component.state.value.value)
        assertTrue(component.state.value.isConfirmEnabled)
    }

    @Test
    fun `limits name to maximum length`() {
        val component = NameInputComponent(onConfirm = {})

        component.onNameChange("a".repeat(PlayerName.MAX_LENGTH + 5))

        assertEquals(PlayerName.MAX_LENGTH, component.state.value.value.length)
    }

    @Test
    fun `blocks confirmation of empty name`() {
        val confirmed = mutableListOf<String>()
        val component = NameInputComponent(onConfirm = confirmed::add)

        component.onNameChange("")
        assertFalse(component.state.value.isConfirmEnabled)
        component.onConfirm()

        assertTrue(confirmed.isEmpty())
        assertEquals("", component.state.value.value)
    }

    @Test
    fun `blocks confirmation of blank name`() {
        val confirmed = mutableListOf<String>()
        val component = NameInputComponent(onConfirm = confirmed::add)

        component.onNameChange("   ")
        component.onConfirm()

        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun `confirms edited name`() {
        val confirmed = mutableListOf<String>()
        val component = NameInputComponent(onConfirm = confirmed::add)

        component.onNameChange("Пётр")
        component.onConfirm()

        assertEquals(listOf("Пётр"), confirmed)
    }
}

class RootComponentTest {

    @BeforeEach
    fun disableMainThreadCheck() {
        DecomposeSettings.settings = DecomposeSettings(mainThreadCheckEnabled = false)
    }

    @AfterEach
    fun restoreMainThreadCheck() {
        DecomposeSettings.settings = DecomposeSettings()
    }

    @Test
    fun `starts in menu state`() {
        val root = createRoot()

        assertEquals(RootConfiguration.Menu, root.activeConfiguration())
        assertEquals(RootChild.Menu, root.childStack.value.active.instance)
    }

    @Test
    fun `new party intent opens name input`() {
        val root = createRoot()

        root.newParty()

        assertEquals(RootConfiguration.NameInput, root.activeConfiguration())
        assertIs<RootChild.NameInput>(root.childStack.value.active.instance)
    }

    @Test
    fun `confirms default name and starts party`() {
        val startedNames = mutableListOf<String>()
        val root = createRoot(startGame = trackingStart(startedNames))

        root.newParty()
        root.nameInput().onConfirm()

        assertEquals(listOf(PlayerNameDefaults.DEFAULT), startedNames)
        val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)
        assertEquals(PlayerNameDefaults.DEFAULT, party.component.state.value.player.name)
    }

    @Test
    fun `confirms edited name and starts party`() {
        val startedNames = mutableListOf<String>()
        val root = createRoot(startGame = trackingStart(startedNames))

        root.newParty()
        with(root.nameInput()) {
            onNameChange("Пётр")
            onConfirm()
        }

        assertEquals(listOf("Пётр"), startedNames)
        val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)
        assertEquals("Пётр", party.component.state.value.player.name)
    }

    @Test
    fun `does not start party on empty name`() {
        val startedNames = mutableListOf<String>()
        val root = createRoot(startGame = trackingStart(startedNames))

        root.newParty()
        with(root.nameInput()) {
            onNameChange("")
            onConfirm()
        }

        assertTrue(startedNames.isEmpty())
        assertEquals(RootConfiguration.NameInput, root.activeConfiguration())
    }

    @Test
    fun `does not start party on invalid name passed directly`() {
        val startedNames = mutableListOf<String>()
        val root = createRoot(startGame = trackingStart(startedNames))

        root.newParty()
        root.confirmName("   ")

        assertTrue(startedNames.isEmpty())
        assertEquals(RootConfiguration.NameInput, root.activeConfiguration())
    }

    @Test
    fun `keeps the full stack after party started`() {
        val root = createRoot()

        root.newParty()
        root.nameInput().onConfirm()

        val items = root.childStack.value.items
        assertEquals(3, items.size)
        assertEquals(RootConfiguration.Menu, items[0].configuration)
        assertEquals(RootConfiguration.NameInput, items[1].configuration)
        assertIs<RootConfiguration.Party>(items[2].configuration)
    }

    @Test
    fun `exit intent exits application without starting party`() {
        var exitCalls = 0
        val root = createRoot(onExit = { exitCalls += 1 })

        root.exitApp()

        assertEquals(1, exitCalls)
        assertEquals(RootConfiguration.Menu, root.activeConfiguration())
    }

    // 5.1/5.2 Сборка: запуск движка после инициализации

    @Test
    fun `assembly activates engine with start date after name confirmation`() {
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val startedNames = mutableListOf<String>()
        val root = createRoot(startGame = trackingStart(startedNames), engineScope = engineScope)

        root.newParty()
        root.nameInput().onConfirm()

        assertEquals(listOf(PlayerNameDefaults.DEFAULT), startedNames)
        val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)

        // Поток состояния активен: снапшот доступен сразу, без дополнительного ввода игрока
        assertEquals(GameSession.START_DATE, party.component.state.value.date)
    }

    @Test
    fun `two starts with same seed give identical sessions and first snapshots`() {
        fun oneRun(): GameSession {
            val root = createRoot()
            root.newParty()
            root.nameInput().onConfirm()
            val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)
            return party.component.state.value
        }

        val first = oneRun()
        val second = oneRun()

        assertEquals(first, second)
        assertEquals(GameSession.START_DATE, first.date)
    }

    // 5.3 Единый поток случайности: точка сборки — один источник на старт и месяцы

    @Test
    fun `start and month close share one random source and continue its sequence`() {
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val ticker = FlowTicker()
        val random = SeededRandomSource(seed = 42)
        var factoryCalls = 0
        var startRandom: RandomSource? = null
        val root = createRoot(
            randomSourceFactory = {
                factoryCalls++
                random
            },
            startGame = { name, source ->
                startRandom = source
                startNewGame(name, StartGameConfig(), source)
            },
            tickerFactory = { ticker },
            engineScope = engineScope,
        )

        root.newParty()
        root.nameInput().onConfirm()

        // Точка сборки обратилась к фабрике ровно один раз: источник один на старт и месяцы.
        assertEquals(1, factoryCalls)

        // Старт получил именно тот экземпляр, который создала фабрика точки сборки.
        assertSame(random, startRandom)

        val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)

        // Январь 2000: 31 смена дня доводит дату до 1 февраля и закрывает месяц.
        repeat(JANUARY_DAYS) { ticker.tick(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS) }

        assertEquals(FEBRUARY_1, party.component.state.value.date)

        // Эталон: тот же сид, старт израсходовал те же розыгрыши, месяц — следующие.
        val referenceRandom = SeededRandomSource(seed = 42)
        val referenceStart = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), referenceRandom)
        val referenceMonth = MonthClose.close(
            session = referenceStart,
            previousDate = JANUARY_31,
            nextDate = FEBRUARY_1,
            random = referenceRandom,
        )

        // Совпадение с эталоном доказывает продолжение последовательности, а не новый источник.
        assertEquals(referenceMonth.session.copy(date = FEBRUARY_1), party.component.state.value)
    }

    // 5.2/5.3 Зерно RNG в точке сборки (design `validate-month-formulas`
    // §«Точка конфигурации зерна RNG»)

    @Test
    fun `default assembly with explicit seed uses seeded source and default start operation`() {
        val lifecycle = LifecycleRegistry(initialState = Lifecycle.State.RESUMED)
        val root = RootComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle),
            exitApplication = {},
            engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            tickerFactory = { StubTicker() },
            seed = EXPLICIT_SEED,
        )

        root.newParty()
        root.nameInput().onConfirm()

        val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)
        val expected = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = EXPLICIT_SEED),
        )

        assertEquals(expected, party.component.state.value)
    }

    @Test
    fun `two assembly runs with same explicit seed give identical sessions and month closings`() {
        fun oneRun(): List<GameSession> {
            val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val ticker = FlowTicker()
            val root = createRoot(
                randomSourceFactory = null,
                seed = EXPLICIT_SEED,
                engineScope = engineScope,
                tickerFactory = { ticker },
            )
            root.newParty()
            root.nameInput().onConfirm()
            val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)

            val snapshots = mutableListOf(party.component.state.value)
            repeat(JANUARY_DAYS) { ticker.tick(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS) }
            snapshots += party.component.state.value
            repeat(FEBRUARY_DAYS) { ticker.tick(GameTimeConfig.DEFAULT_DAY_DURATION_MILLIS) }
            snapshots += party.component.state.value
            return snapshots
        }

        val first = oneRun()
        val second = oneRun()

        // Два прогона с одним заданным зерном: совпадают стартовая сессия и снапшоты
        // на обеих границах месяцев.
        assertEquals(first, second)
        assertEquals(GameSession.START_DATE, first[0].date)
        assertEquals(FEBRUARY_1, first[1].date)
        assertEquals(MARCH_1, first[2].date)

        // Эталон того же зерна: движок публикует MonthClosed из MonthClose.close по этому
        // же снапшоту и потоку, поэтому совпадение снапшотов после закрытий означает
        // совпадение последовательности MonthClosed (январь, затем февраль).
        val referenceRandom = SeededRandomSource(seed = EXPLICIT_SEED)
        val referenceStart = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), referenceRandom)
        val january = MonthClose.close(
            session = referenceStart,
            previousDate = JANUARY_31,
            nextDate = FEBRUARY_1,
            random = referenceRandom,
        )
        val february = MonthClose.close(
            session = january.session.copy(date = FEBRUARY_28),
            previousDate = FEBRUARY_28,
            nextDate = MARCH_1,
            random = referenceRandom,
        )

        assertEquals(YearMonth.of(2000, 1), january.event.closedMonth)
        assertEquals(YearMonth.of(2000, 2), february.event.closedMonth)
        assertEquals(january.session.copy(date = FEBRUARY_1), first[1])
        assertEquals(february.session.copy(date = MARCH_1), first[2])
    }

    @Test
    fun `default assembly without seed draws a random seed`() {
        fun oneRun(): GameSession {
            val root = createRoot(randomSourceFactory = null)
            root.newParty()
            root.nameInput().onConfirm()
            return assertIs<RootChild.Party>(root.childStack.value.active.instance).component.state.value
        }

        val fixedSeedSession = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        )
        val first = oneRun()
        val second = oneRun()

        // Прод-дефолт больше не закреплён на сиде 42: два запуска без зерна расходятся.
        assertNotEquals(fixedSeedSession, first)
        assertNotEquals(first, second)
    }

    @Test
    fun `default random source uses the given seed without drawing a random one`() {
        var seedDraws = 0
        val source = RootComponent.defaultRandomSource(seed = EXPLICIT_SEED) {
            seedDraws += 1
            0L
        }

        assertEquals(0, seedDraws)
        assertSameDrawSequence(seed = EXPLICIT_SEED, source = source)
    }

    @Test
    fun `default random source draws a random seed when none is given`() {
        val source = RootComponent.defaultRandomSource(seed = null) { RANDOM_SEED_DRAW }

        assertSameDrawSequence(seed = RANDOM_SEED_DRAW, source = source)
    }

    @Test
    fun `injected factory wins over the seed parameter`() {
        val root = createRoot(
            randomSourceFactory = { SeededRandomSource(seed = 42) },
            seed = EXPLICIT_SEED,
        )

        root.newParty()
        root.nameInput().onConfirm()

        val party = assertIs<RootChild.Party>(root.childStack.value.active.instance)
        val factorySession = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        )
        val seedSession = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = EXPLICIT_SEED),
        )

        // Документированный приоритет: инъецированная фабрика определяет источник,
        // параметр зерна при этом игнорируется.
        assertEquals(factorySession, party.component.state.value)
        assertNotEquals(seedSession, party.component.state.value)
    }

    private fun assertSameDrawSequence(seed: Long, source: RandomSource) {
        val expected = SeededRandomSource(seed = seed)
        repeat(SEQUENCE_DRAWS) {
            assertEquals(expected.nextDouble(), source.nextDouble())
        }
        repeat(SEQUENCE_DRAWS) {
            assertEquals(expected.nextInt(0, 100), source.nextInt(0, 100))
        }
    }

    private fun createRoot(
        randomSourceFactory: (() -> RandomSource)? = { SeededRandomSource(seed = 42) },
        startGame: (String, RandomSource) -> GameSession = ::newSession,
        onExit: () -> Unit = {},
        engineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        tickerFactory: (CoroutineScope) -> GameTicker = { StubTicker() },
        seed: Long? = null,
    ): RootComponent {
        val lifecycle = LifecycleRegistry(initialState = Lifecycle.State.RESUMED)
        return RootComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle),
            randomSourceFactory = randomSourceFactory,
            startGame = startGame,
            exitApplication = onExit,
            engineScope = engineScope,
            tickerFactory = tickerFactory,
            seed = seed,
        )
    }

    private fun newSession(name: String, random: RandomSource): GameSession =
        startNewGame(name, StartGameConfig(), random)

    private fun trackingStart(startedNames: MutableList<String>): (String, RandomSource) -> GameSession =
        { name, random ->
            startedNames += name
            newSession(name, random)
        }

    private fun RootComponent.activeConfiguration(): RootConfiguration =
        childStack.value.active.configuration

    private fun RootComponent.nameInput(): NameInputComponent =
        assertIs<RootChild.NameInput>(childStack.value.active.instance).component

    private companion object {
        /** Дней от 1 января до 1 февраля 2000 года. */
        const val JANUARY_DAYS = 31

        /** Дней от 1 февраля до 1 марта 2000 года (2000-й — високосный). */
        const val FEBRUARY_DAYS = 29

        /** Зерно точки сборки в тестах зерна; отличается от сида тест-харнесса 42. */
        const val EXPLICIT_SEED = 7L

        /** Розыгрыш зерна в детерминированном тесте дефолтной фабрики. */
        const val RANDOM_SEED_DRAW = 123_456_789L

        /** Число сверяемых розыгрышей одной последовательности. */
        const val SEQUENCE_DRAWS = 8

        val JANUARY_31: LocalDate = LocalDate.of(2000, 1, 31)
        val FEBRUARY_1: LocalDate = LocalDate.of(2000, 2, 1)
        val FEBRUARY_28: LocalDate = LocalDate.of(2000, 2, 28)
        val MARCH_1: LocalDate = LocalDate.of(2000, 3, 1)
    }
}
