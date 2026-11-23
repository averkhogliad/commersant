package net.averkhoglyad.commersant.ui.shared.startup

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

/**
 * Корневой компонент запуска: стек состояний «Меню → Ввод имени → Партия».
 *
 * Intents: [newParty], [confirmName], [exitApp].
 *
 * Точка сборки (design `add-game-time` §«Сборка: движок рождается при переходе в партию»):
 * по подтверждению имени выполняется операция старта (сидированный источник —
 * [startGame]; дефолт — [defaultStartGame]) и в [engineScope] создаются тикер
 * ([tickerFactory]) и движок. Между получением движком сессии и активным потоком
 * состояния нет дополнительного ввода игрока.
 *
 * Источник: design `add-game-startup` §«FSM запуска».
 */
class RootComponent(
    private val componentContext: ComponentContext,
    private val startGame: (name: String) -> GameSession = defaultStartGame,
    private val exitApplication: () -> Unit,
    private val engineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    private val tickerFactory: (CoroutineScope) -> GameTicker =
        { scope -> MonotonicGameTicker(clock = SystemClock, scope = scope) },
) {

    private val navigation = StackNavigation<RootConfiguration>()

    private var partyEngine: GameEngine? = null
    private var partyTicker: GameTicker? = null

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
     * движок и тикер удерживать не следует (review `add-gui-layout`, minor 4).
     */
    private fun cleanupExitedParty(newStack: List<RootConfiguration>, oldStack: List<RootConfiguration>) {
        if (newStack.none { it == RootConfiguration.Party }) {
            partyEngine = null
            partyTicker = null
        }
    }

    /**
     * Подтверждение имени: непустое имя длиной до [PlayerName.MAX_LENGTH] запускает
     * операцию старта, точка сборки создаёт тикер и движок над готовой сессией
     * и переводит стек в состояние партии.
     */
    fun confirmName(name: String) {
        if (!PlayerName.isValid(name)) {
            return
        }

        val session = startGame(name)
        val ticker = tickerFactory(engineScope)
        partyEngine = GameEngine(scope = engineScope, session = session, ticker = ticker)
        partyTicker = ticker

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
                ),
            )
        }

    companion object {

        /** Дефолтная операция старта: сидированный источник — детерминированный сид запуска. */
        private val defaultStartGame: (String) -> GameSession =
            { name ->
                val random: RandomSource = SeededRandomSource(seed = 42)
                startNewGame(
                    name = name,
                    config = StartGameConfig(),
                    random = random,
                )
            }
    }
}
