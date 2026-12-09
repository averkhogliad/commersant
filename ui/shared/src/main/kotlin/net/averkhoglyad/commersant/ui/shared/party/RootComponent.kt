package net.averkhoglyad.commersant.ui.shared.party

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.application.time.MonotonicGameTicker
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.PlayerName
import net.averkhoglyad.commersant.core.ports.clock.SystemClock
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import kotlin.random.Random

/**
 * Корневой компонент запуска: стек состояний «Меню → Ввод имени → Партия».
 *
 * Intents: [newParty], [confirmName], [exitApp].
 *
 * Точка сборки (design `add-game-time` §«Сборка: движок рождается при переходе в партию»,
 * design `add-month-events` §«Единый поток случайности и точка сборки»): по подтверждению
 * имени создаётся ОДИН источник случайности — явно инъецированная [randomSourceFactory]
 * либо [SeededRandomSource] из зерна [seed]; он передаётся в операцию старта [startGame]
 * (дефолт — [defaultStartGame]) и в [GameEngine], поэтому месячные расчёты продолжают
 * последовательность старта. В [engineScope] создаются тикер ([tickerFactory]) и движок.
 * Между получением движком сессии и активным потоком состояния нет дополнительного
 * ввода игрока.
 *
 * Зерно [seed] (design `validate-month-formulas` §«Точка конфигурации зерна RNG»):
 * заданное значение делает старт и месячные расчёты воспроизводимыми; `null`
 * (по умолчанию) — источник строится со случайным зерном `Random.nextLong()`, то есть
 * прод-запуск недетерминирован. При явной инъекции [randomSourceFactory] зерно
 * игнорируется: источник полностью определяет фабрика.
 *
 * Партия получает поток событий движка: для неё создаётся отдельный scope (дочерний к
 * [engineScope]), в котором [PartyComponent] подписывается на события; scope отменяется,
 * когда партия покидает стек.
 *
 * Источник: design `add-game-startup` §«FSM запуска».
 *
 * Scope движка подаётся точкой сборки явно (design `refactor-party-machinery` §D4):
 * фреймворк-нейтральный модуль не знает о диспетчере платформы; выбор диспетчера —
 * забота адаптера.
 */
class RootComponent(
    private val componentContext: ComponentContext,
    private val randomSourceFactory: (() -> RandomSource)? = null,
    private val startGame: (name: String, random: RandomSource) -> GameSession = defaultStartGame,
    private val exitApplication: () -> Unit,
    private val engineScope: CoroutineScope,
    private val tickerFactory: (CoroutineScope) -> GameTicker =
        { scope -> MonotonicGameTicker(clock = SystemClock, scope = scope) },
    private val seed: Long? = null,
) {

    private val navigation = StackNavigation<RootConfiguration>()

    private var partyEngine: GameEngine? = null
    private var partyTicker: GameTicker? = null
    private var partyScope: CoroutineScope? = null

    private val stack: Value<ChildStack<RootConfiguration, RootChild>> =
        componentContext.childStack(
            source = navigation,
            serializer = null,
            initialConfiguration = RootConfiguration.Menu,
            childFactory = ::createChild,
        )

    /** Текущий стек состояний запуска. */
    val childStack: Value<ChildStack<RootConfiguration, RootChild>> = stack

    /** Intent «Новая партия»: переход к вводу имени. */
    fun newParty() {
        navigation.navigate(
            transformer = { stack -> stack + RootConfiguration.NameInput },
            onComplete = ::cleanupExitedParty,
        )
    }

    /** Intent «Выход»: завершение приложения без игрового процесса. */
    fun exitApp() {
        exitApplication()
    }

    /**
     * Intent «Назад» (Escape): возврат со ввода имени в меню; используется версткой
     * экрана имени, из партии навигация назад не выходит.
     */
    fun backToMenu() {
        navigation.navigate(
            transformer = { stack ->
                if (stack.lastOrNull() == RootConfiguration.NameInput) {
                    stack.dropLast(1)
                } else {
                    stack
                }
            },
            onComplete = ::cleanupExitedParty,
        )
    }

    /**
     * Очистка ресурсов партии: если стек больше не содержит состояние партии,
     * движок и тикер удерживать не следует (review `add-gui-layout`, minor 4), а scope
     * партии отменяется — подписка [PartyComponent] на события прекращается вместе с партией.
     */
    private fun cleanupExitedParty(newStack: List<RootConfiguration>, oldStack: List<RootConfiguration>) {
        if (newStack.none { it == RootConfiguration.Party }) {
            partyScope?.cancel()
            partyScope = null
            partyEngine = null
            partyTicker = null
        }
    }

    /**
     * Подтверждение имени: непустое имя длиной до [PlayerName.MAX_LENGTH] запускает
     * операцию старта, точка сборки создаёт один источник случайности, тикер, движок
     * над готовой сессией и scope партии для подписки на события движка, затем переводит
     * стек в состояние партии.
     */
    fun confirmName(name: String) {
        if (!PlayerName.isValid(name)) {
            return
        }

        val random = randomSourceFactory?.invoke() ?: defaultRandomSource(seed)
        val session = startGame(name, random)
        val ticker = tickerFactory(engineScope)
        partyEngine = GameEngine(scope = engineScope, session = session, random = random, ticker = ticker)
        partyTicker = ticker
        partyScope = CoroutineScope(
            engineScope.coroutineContext + SupervisorJob(engineScope.coroutineContext[Job]),
        )

        navigation.navigate(
            transformer = { stack -> stack + RootConfiguration.Party },
            onComplete = ::cleanupExitedParty,
        )
    }

    private fun createChild(
        configuration: RootConfiguration,
        componentContext: ComponentContext,
    ): RootChild =
        when (configuration) {
            RootConfiguration.Menu -> RootChild.Menu
            RootConfiguration.NameInput -> RootChild.NameInput(NameInputComponent(onConfirm = ::confirmName))
            RootConfiguration.Party -> RootChild.Party(
                PartyComponent(
                    engine = partyEngine
                        ?: error("party engine must be created before Party configuration"),
                    ticker = partyTicker
                        ?: error("party ticker must be created before Party configuration"),
                    scope = partyScope
                        ?: error("party scope must be created before Party configuration"),
                ),
            )
        }

    companion object {

        /**
         * Источник случайности точки сборки: заданное [seed] — детерминированный запуск;
         * `null` — зерно разыгрывается [nextSeed], по умолчанию `Random.nextLong()`.
         *
         * [nextSeed] — точка подмены розыгрыша зерна в тестах: при заданном зерне
         * не вызывается.
         */
        internal fun defaultRandomSource(
            seed: Long?,
            nextSeed: () -> Long = { Random.nextLong() },
        ): RandomSource =
            SeededRandomSource(seed = seed ?: nextSeed())

        /** Дефолтная операция старта: тот же источник случайности, что получит движок. */
        private val defaultStartGame: (String, RandomSource) -> GameSession =
            { name, random ->
                startNewGame(
                    name = name,
                    config = StartGameConfig(),
                    random = random,
                )
            }
    }
}
