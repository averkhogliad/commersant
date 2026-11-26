package net.averkhoglyad.commersant.ui.shared.startup

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.content.MonthMessages
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Модальное сообщение месяца: готовый заголовок и строка начисления.
 *
 * Текст собирается из контента ядра ([MonthMessages]) и payload события, поэтому
 * верстка получает строки как есть и не хранит игровые тексты (ADR 0004 §3.4).
 *
 * @property title канонический заголовок вида начисления; `null` — заголовка в оригинале нет
 * @property line строка начисления с суммой целым числом гроблей
 */
data class MonthMessage(
    val title: String?,
    val line: String,
)

/**
 * Состояние партии: живой движок и поток его полного снапшота.
 *
 * Движок создаётся точкой сборки при подтверждении имени (design `add-game-time`
 * §«Сборка: движок рождается при переходе в партию»).
 *
 * Подписка на [events] создаётся в [init] в переданном [scope]: `MonthClosed` наполняет
 * очередь начислениями в порядке payload, [monthMessage] отдаёт текущее сообщение,
 * [confirmCurrentMessage] открывает следующее. `YearClosed` сообщений не создаёт.
 * Обработка события снапшот не меняет: [state] — единственный источник истины.
 * Жизнью подписки управляет точка сборки: scope партии отменяется вместе с партией
 * (design `add-month-events-ui` §«Потребитель событий в `PartyComponent`»).
 *
 * Ручная пауза: intent [togglePause] транслируется в [GameTicker.pause]/[GameTicker.resume];
 * факт паузы публикуется [paused] для индикации на верстке (design `add-gui-layout`
 * §«Клавиатурная карта»). Решения о движении времени остаются движку и тикеру.
 *
 * Пауза на время сообщений: при открытии первого сообщения компонент ставит тикер на
 * паузу и запоминает намерение ручной паузы ([manualPauseIntent]); пока сообщения
 * открыты, [togglePause] переключает только это намерение, а тикер остаётся на паузе.
 * После подтверждения последнего сообщения пауза снимается, только если намерения
 * ручной паузы не было (design `add-month-events-ui` §«Очередь сообщений и пауза»).
 */
class PartyComponent(
    private val engine: GameEngine,
    private val ticker: GameTicker,
    scope: CoroutineScope,
    events: Flow<GameEvent> = engine.events,
) {

    /** Наблюдаемое состояние партии: полный иммутабельный снапшот движка. */
    val state: StateFlow<GameSession> = engine.state

    /** Ручная пауза: источник правды — тикер, компонент не дублирует состояние. */
    val paused: StateFlow<Boolean> = ticker.paused

    private val mutableMonthMessage = MutableStateFlow<MonthMessage?>(null)

    /** Очередь сообщений, ожидающих подтверждения; первым показывается её начало. */
    private val pendingMessages = ArrayDeque<MonthMessage>()

    /** Открыт ли интервал месячных сообщений: в нём тикер стоит на паузе компонента. */
    private var messagesOpen = false

    /** Намерение ручной паузы, зафиксированное при открытии первого сообщения. */
    private var manualPauseIntent = false

    /** Текущее модальное сообщение месяца; `null` — открытых сообщений нет. */
    val monthMessage: StateFlow<MonthMessage?> = mutableMonthMessage.asStateFlow()

    init {
        scope.launch {
            events.collect { event ->
                when (event) {
                    is MonthClosed -> enqueueMonth(event)
                    // Чистое уведомление: годовых сообщений в этом срезе нет.
                    is YearClosed -> Unit
                }
            }
        }
    }

    /**
     * Intent паузы. Вне сообщений переключает тикер между pause и resume; пока открыто
     * месячное сообщение — переключает только намерение ручной паузы, тикер остаётся
     * на паузе (время партии не движется, пока открыто любое сообщение).
     */
    fun togglePause() {
        if (messagesOpen) {
            manualPauseIntent = !manualPauseIntent
            return
        }

        if (ticker.paused.value) {
            ticker.resume()
        } else {
            ticker.pause()
        }
    }

    /**
     * Intent подтверждения текущего сообщения: открывает следующее из очереди, после
     * последнего — открытых сообщений не остаётся. Без открытого сообщения — no-op.
     */
    fun confirmCurrentMessage() {
        if (mutableMonthMessage.value == null) {
            return
        }

        val next = pendingMessages.removeFirstOrNull()
        mutableMonthMessage.value = next

        if (next == null) {
            closeMessages()
        }
    }

    /** Начисления месяца добавляются в очередь в порядке payload; пустой список — молчание. */
    private fun enqueueMonth(event: MonthClosed) {
        if (event.taxes.isEmpty()) {
            return
        }

        // Порядок «pause → сообщение»: первое сообщение открывается уже на паузе.
        if (!messagesOpen) {
            messagesOpen = true
            manualPauseIntent = ticker.paused.value
            ticker.pause()
        }

        event.taxes.forEach { charge ->
            pendingMessages.addLast(
                MonthMessage(
                    title = MonthMessages.title(charge.kind),
                    line = MonthMessages.chargeLine(charge.amount),
                ),
            )
        }

        if (mutableMonthMessage.value == null) {
            mutableMonthMessage.value = pendingMessages.removeFirstOrNull()
        }
    }

    /** Последнее сообщение закрыто: снять паузу, если ручного намерения не было. */
    private fun closeMessages() {
        messagesOpen = false
        if (!manualPauseIntent) {
            ticker.resume()
        }
        manualPauseIntent = false
    }
}
