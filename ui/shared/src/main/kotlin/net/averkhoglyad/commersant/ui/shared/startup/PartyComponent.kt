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
import net.averkhoglyad.commersant.core.domain.content.YearGreeting
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Модальное сообщение партии: начисление месяца или годовое поздравление.
 *
 * Сообщение начисления собирается из контента ядра ([MonthMessages]) и payload события,
 * поздравление — из констант [YearGreeting] без чисел и сумм. Верстка получает строки
 * как есть и не хранит игровые тексты (ADR 0004 §3.4).
 *
 * @property title канонический заголовок вида начисления; `null` — заголовка в оригинале
 * нет либо это поздравление
 * @property line готовая строка сообщения: для начисления — с суммой целым числом
 * гроблей; для поздравления пустая — денежной строки у него нет
 * @property yearGreeting части годового баннера; `null` — сообщение начисления
 */
data class MonthMessage(
    val title: String?,
    val line: String,
    val yearGreeting: YearGreetingBanner? = null,
)

/**
 * Части годового баннера YearGreeting как есть из контента ядра.
 *
 * Склейка и верстка — дело GUI-оверлея (design `add-year-events-ui` §«Константы
 * годового баннера в ядре»); числа года в баннере нет.
 *
 * @property prefix ведущая строка «С Новым » с сохранённым завершающим пробелом
 * @property suffix завершающая строка « Годом!» с сохранённым ведущим пробелом
 */
data class YearGreetingBanner(
    val prefix: String,
    val suffix: String,
)

/**
 * Состояние партии: живой движок и поток его полного снапшота.
 *
 * Движок создаётся точкой сборки при подтверждении имени (design `add-game-time`
 * §«Сборка: движок рождается при переходе в партию»).
 *
 * Подписка на [events] создаётся в [init] в переданном [scope]: `MonthClosed` наполняет
 * очередь начислениями в порядке payload, `YearClosed` — одним поздравлением с баннером
 * из контента ядра; оба вида встают в одну очередь по порядку прибытия. [monthMessage]
 * отдаёт текущее сообщение, [confirmCurrentMessage] открывает следующее.
 * Обработка события снапшот не меняет: [state] — единственный источник истины.
 * Жизнью подписки управляет точка сборки: scope партии отменяется вместе с партией
 * (design `add-month-events-ui` §«Потребитель событий в `PartyComponent`»).
 *
 * Ручная пауза: intent [togglePause] транслируется в [GameTicker.pause]/[GameTicker.resume];
 * факт паузы публикуется [paused] для индикации на верстке (design `add-gui-layout`
 * §«Клавиатурная карта»). Решения о движении времени остаются движку и тикеру.
 *
 * Пауза на время сообщений: интервал открывается, когда сообщение появилось в пустой
 * очереди, и закрывается только после подтверждения последнего; в нём компонент ставит
 * тикер на паузу и запоминает намерение ручной паузы ([manualPauseIntent]). Пока интервал
 * открыт, [togglePause] переключает только это намерение, а тикер остаётся на паузе.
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

    /**
     * Открыт ли интервал сообщений: в нём тикер стоит на паузе компонента. Единственное
     * определение инварианта «интервал открыт ⇔ есть открытое или ожидающее сообщение»:
     * отдельного флага нет, чтобы он не разошёлся с содержимым очереди.
     */
    private val messagesOpen: Boolean
        get() = mutableMonthMessage.value != null || pendingMessages.isNotEmpty()

    /** Намерение ручной паузы, зафиксированное при открытии первого сообщения. */
    private var manualPauseIntent = false

    /** Текущее модальное сообщение; `null` — открытых сообщений нет. */
    val monthMessage: StateFlow<MonthMessage?> = mutableMonthMessage.asStateFlow()

    init {
        scope.launch {
            events.collect { event ->
                when (event) {
                    is MonthClosed -> enqueueMonth(event)
                    is YearClosed -> enqueueYearGreeting()
                }
            }
        }
    }

    /**
     * Intent паузы. Вне сообщений переключает тикер между pause и resume; пока открыт
     * интервал сообщений — переключает только намерение ручной паузы, тикер остаётся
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

        appendToQueue(
            event.taxes.map { charge ->
                MonthMessage(
                    title = MonthMessages.title(charge.kind),
                    line = MonthMessages.chargeLine(charge.amount),
                )
            },
        )
    }

    /** `YearClosed` — ровно одно поздравление; payload года для текста не используется. */
    private fun enqueueYearGreeting() {
        appendToQueue(
            listOf(
                MonthMessage(
                    title = null,
                    line = "",
                    yearGreeting = YearGreetingBanner(
                        prefix = YearGreeting.BANNER_PREFIX,
                        suffix = YearGreeting.BANNER_SUFFIX,
                    ),
                ),
            ),
        )
    }

    /**
     * Единая точка наполнения очереди: месячные начисления и поздравление встают в один
     * поток по порядку прибытия. Пауза ставится при наполнении пустой очереди, до показа
     * первого сообщения. Пустой список интервал не открывает: инвариант «интервал открыт ⇔
     * есть открытое или ожидающее сообщение» держится и на этом входе.
     */
    private fun appendToQueue(messages: List<MonthMessage>) {
        if (messages.isEmpty()) {
            return
        }

        // Порядок «pause → сообщение»: первое сообщение открывается уже на паузе.
        if (!messagesOpen) {
            manualPauseIntent = ticker.paused.value
            ticker.pause()
        }

        messages.forEach(pendingMessages::addLast)

        if (mutableMonthMessage.value == null) {
            mutableMonthMessage.value = pendingMessages.removeFirstOrNull()
        }
    }

    /** Последнее сообщение закрыто: снять паузу, если ручного намерения не было. */
    private fun closeMessages() {
        if (!manualPauseIntent) {
            ticker.resume()
        }
        manualPauseIntent = false
    }
}
