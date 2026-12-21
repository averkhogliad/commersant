package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.AssetOffers
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import java.math.BigDecimal
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Подставной тикер: фиксирует intents паузы, их порядок и факт паузы для индикации. */
internal class PartyTestTicker : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()

    private val mutablePaused = MutableStateFlow(false)
    override val paused: StateFlow<Boolean> = mutablePaused

    /** Журнал intents в порядке вызова. */
    val calls: MutableList<TickerCall> = mutableListOf()

    /** Наблюдатель момента pause: проверка порядка «pause → сообщение». */
    var onPause: () -> Unit = {}

    /** Наблюдатель момента resume: проверка порядка «последнее сообщение → resume». */
    var onResume: () -> Unit = {}

    override fun pause() {
        calls += TickerCall.PAUSE
        mutablePaused.value = true
        onPause()
    }

    override fun resume() {
        calls += TickerCall.RESUME
        mutablePaused.value = false
        onResume()
    }
}

internal enum class TickerCall { PAUSE, RESUME }

/**
 * Управляемый жизненный цикл estate-trade кейсов `PartyComponentTest`:
 * владеет scope, [GameEngine] и [PartyComponent] одного кейса и гарантированно
 * останавливает их в [close] (design `polish-estate-trade-ui` §1).
 *
 * Scope — `CoroutineScope(SupervisorJob() + dispatcher)`. По умолчанию диспетчер
 * [Dispatchers.Unconfined]: кейсы остаются синхронными и детерминированными. Режим
 * `background = true` поднимает single-thread executor с daemon-потоком
 * `estate-trade-ui-test-<seq>` — он нужен только dedicated leak-кейсу.
 *
 * Конструктор возвращает управление после подписки компонента на [events]: готовность
 * подтверждается хуком подписки `onSubscription`, поэтому фоновый диспетчер не теряет
 * первое событие.
 *
 * Кейс использует harness через Kotlin `use`: [close] вызывается в `finally` при
 * любом исходе тела, а исключение очистки не подменяет исходную причину падения.
 */
internal class PartyTestHarness(
    engineFactory: (CoroutineScope) -> GameEngine = { scope -> createEstateEngine(scope) },
    val ticker: PartyTestTicker = PartyTestTicker(),
    val events: MutableSharedFlow<GameEvent> = MutableSharedFlow(extraBufferCapacity = EVENTS_BUFFER_CAPACITY),
    background: Boolean = false,
) : AutoCloseable {

    private val threadRef = AtomicReference<Thread?>(null)

    /** Executor фонового режима; `null` — кейс работает на [Dispatchers.Unconfined]. */
    val executor: ExecutorService? = if (background) {
        Executors.newSingleThreadExecutor(
            ThreadFactory { runnable ->
                Thread(runnable, "$THREAD_NAME_PREFIX-${THREAD_SEQUENCE.incrementAndGet()}").apply {
                    isDaemon = true
                    threadRef.set(this)
                }
            },
        )
    } else {
        null
    }

    private val dispatcher: CoroutineDispatcher =
        executor?.asCoroutineDispatcher() ?: Dispatchers.Unconfined

    private val scopeJob = SupervisorJob()

    /** Scope кейса: единственный владелец корутин компонента и движка. */
    val scope: CoroutineScope = CoroutineScope(scopeJob + dispatcher)

    /** Поток фонового режима; `null` без executor. */
    val thread: Thread?
        get() = threadRef.get()

    /** Движок кейса, созданный фабрикой на [scope]. */
    val engine: GameEngine = engineFactory(scope)

    private val subscribed = CountDownLatch(1)

    /** Компонент кейса: готовность подписки на [events] подтверждается ready-сигналом. */
    val component: PartyComponent = PartyComponent(
        engine = engine,
        ticker = ticker,
        scope = scope,
        events = events.onSubscription { subscribed.countDown() },
    )

    init {
        if (!subscribed.await(READY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            close()
            error("PartyComponent did not subscribe to events within $READY_TIMEOUT_SECONDS s")
        }
    }

    /** Подача события в поток кейса; переполнение буфера — ошибка кейса. */
    fun emitEvent(event: GameEvent) {
        check(events.tryEmit(event)) { "event buffer overflow" }
    }

    /**
     * Останавливает кейс: отменяет scope и ждёт его завершения не дольше
     * `JOIN_TIMEOUT_MILLIS`; далее в `finally` глушит executor, ждёт его завершения
     * и проверяет, что scope завершён и живого потока harness нет.
     *
     * Очистка выполняется на любом пути — после успешного `join`, после таймаута и
     * после исключения. Ошибка очистки не подменяет исходную: при наличии основной
     * ошибки она добавляется подавленной, иначе становится основной.
     */
    override fun close() {
        scope.cancel()

        var failure: Throwable? = null
        try {
            runBlocking {
                withTimeout(JOIN_TIMEOUT_MILLIS) {
                    scopeJob.join()
                }
            }
        } catch (throwable: Throwable) {
            failure = throwable
        } finally {
            val cleanupFailure = runCatching {
                stopExecutor()
                verifyStopped()
            }.exceptionOrNull()
            if (cleanupFailure != null) {
                if (failure == null) {
                    failure = cleanupFailure
                } else {
                    failure.addSuppressed(cleanupFailure)
                }
            }
        }

        failure?.let { throw it }
    }

    private fun stopExecutor() {
        val executor = executor ?: return
        executor.shutdown()
        check(executor.awaitTermination(EXECUTOR_TERMINATION_SECONDS, TimeUnit.SECONDS)) {
            "harness executor did not terminate within $EXECUTOR_TERMINATION_SECONDS s"
        }
    }

    /**
     * Проверки остановки выполняются все: на timeout-пути scope ещё не завершён, но
     * отсутствие живого потока harness всё равно должно быть установлено. Все нарушения
     * собираются в одно сообщение, чтобы очистка не теряла диагностику.
     */
    private fun verifyStopped() {
        val problems = buildList {
            if (!scopeJob.isCompleted) {
                add("party scope did not complete")
            }
            val leaked = Thread.getAllStackTraces().keys.filter { thread ->
                thread.isAlive && thread.name.startsWith(THREAD_NAME_PREFIX)
            }
            if (leaked.isNotEmpty()) {
                add("harness threads are still alive: ${leaked.map { it.name }}")
            }
        }
        check(problems.isEmpty()) { problems.joinToString("; ") }
    }

    internal companion object {
        /** Префикс имени фонового потока harness: `estate-trade-ui-test-<seq>`. */
        const val THREAD_NAME_PREFIX = "estate-trade-ui-test"

        /** Ожидание завершения scope после `cancel()`. */
        private const val JOIN_TIMEOUT_MILLIS = 2_000L

        /** Ожидание подписки компонента на поток событий. */
        private const val READY_TIMEOUT_SECONDS = 2L

        /** Ожидание завершения executor фонового режима. */
        private const val EXECUTOR_TERMINATION_SECONDS = 2L

        /** Размер буфера потока событий кейса: тесты подают не больше десятка событий. */
        private const val EVENTS_BUFFER_CAPACITY = 16

        private val THREAD_SEQUENCE = AtomicInteger()
    }
}

/**
 * Фикстура операций с имуществом: баланс, имущество с ключами и предложения снимка,
 * чтобы цены целевых предложений и рыночные цены были известны и не зависели от
 * розыгрышей старта. Авто игрока — `car.moskvich-412` стоимостью 2500, дом —
 * `property.03` стоимостью 8000; предложения — `car.moskvich-2141` за 3300 и
 * `property.02` за 6100; остальных позиций в снимке нет.
 */
internal fun createEstateEngine(
    scope: CoroutineScope,
    balance: String = "50000.00",
): GameEngine {
    val base = startNewGame(PlayerNameDefaults.DEFAULT, StartGameConfig(), SeededRandomSource(seed = 42))
    val session = base.copy(
        player = base.player.copy(balance = BigDecimal(balance)),
        estate = Estate(
            car = OwnedAsset(
                key = "car.moskvich-412",
                value = BigDecimal("2500.00"),
                insurance = AssetInsurance(insured = false, coveragePercent = 80),
            ),
            house = OwnedAsset(
                key = "property.03",
                value = BigDecimal("8000.00"),
                insurance = AssetInsurance(insured = false, coveragePercent = 70),
            ),
            oil = 200.0,
            land = 75.0,
        ),
        // Рыночные цены задаются ревизией ряда: фикстура не зависит от разыгранных
        // на старте значений и валидна при любом результате `startNewGame`.
        world = base.world.withPriceRevision(
            landPrice = BigDecimal("250.00"),
            oilPrice = BigDecimal("30.00"),
        ),
        assetOffers = AssetOffers(
            cars = listOf(AssetOffer(key = "car.moskvich-2141", price = BigDecimal("3300.00"))),
            houses = listOf(AssetOffer(key = "property.02", price = BigDecimal("6100.00"))),
        ),
    )
    return GameEngine(
        scope = scope,
        session = session,
        random = SeededRandomSource(seed = 42),
        ticker = PartyTestTicker(),
    )
}
