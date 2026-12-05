package net.averkhoglyad.commersant.ui.shared.startup

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.content.YearGreeting
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Состояние партии: живой движок и поток его полного снапшота.
 *
 * Движок создаётся точкой сборки при подтверждении имени (design `add-game-time`
 * §«Сборка: движок рождается при переходе в партию»).
 *
 * Подписка на [events] создаётся в [init] в переданном [scope]: `MonthClosed` кладёт
 * ровно одно сообщение-отчёт, собранное из payload, — пустой или полностью нулевой
 * отчёт не наполняет очередь и не открывает паузу; `YearClosed` — одно поздравление
 * с баннером из контента ядра;
 * оба вида встают в одну очередь по порядку прибытия. [message] отдаёт текущее
 * сообщение единого типа [PartyMessage], [confirmCurrentMessage] открывает следующее.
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
 *
 * Банковская панель — вторая модальная сцена того же интервала удержания: [bankPanel]
 * открывается intent [openBankPanel] и закрывается [closeBankPanel]; пока панель открыта,
 * время партии стоит. Интервал «сообщение или панель» определяется единственным свойством
 * [holdOpen]: он открывается при первом удержании и закрывается, когда удержаний не
 * осталось, с сохранением ручного намерения. Сообщение имеет приоритет: при открытом или
 * ожидающем сообщении панель не открывается; одновременно открыта не более одной панели
 * (design `add-bank-mechanics-ui` §1–§3, `add-estate-trade-ui` §1).
 *
 * Шаг банковской операции открывается выбором [selectBankOperation] и закрывается
 * [cancelBankStep] либо после подтверждения [confirmBankOperation]: операция и сумма
 * очищаются, панель остаётся открытой. Подтверждение вызывает [GameEngine.bank] только
 * при построенном интенте [BankPanelState.toIntent] и кладёт результат в ту же очередь
 * через [appendToQueue] (design `polish-estate-bank-panels` §2–§3).
 *
 * Панель имущества — третья модальная сцена того же интервала: [estatePanel] открывается
 * intent [openEstatePanel] и закрывается [closeEstatePanel]. Одновременно открыта не
 * более одной панели: открытие панели имущества запрещено при банковской панели и
 * наоборот, а сообщение имеет приоритет над обеими. Шаг продажи открывается или
 * заменяется [selectEstateAsset] и закрывается [cancelEstateStep]; подтверждение
 * [confirmEstateOperation] вызывает [GameEngine.trade] только при построенном интенте
 * [EstatePanelState.toIntent], строит сообщение результата из снапшота после сделки,
 * кладёт его в общую очередь и закрывает шаг; панель остаётся открытой
 * (design `polish-estate-bank-panels` §1, §3; `add-estate-trade-ui` §4).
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

    private val mutableMessage = MutableStateFlow<PartyMessage?>(null)

    /** Очередь сообщений, ожидающих подтверждения; первым показывается её начало. */
    private val pendingMessages = ArrayDeque<PartyMessage>()

    private val mutableBankPanel = MutableStateFlow<BankPanelState?>(null)

    private val mutableEstatePanel = MutableStateFlow<EstatePanelState?>(null)

    /**
     * Открыт ли интервал сообщений: есть открытое или ожидающее сообщение.
     * Приоритет сообщения над панелью: пока интервал сообщений открыт, панель не
     * открывается, а закрытие панели не снимает удержание.
     */
    private val messagesOpen: Boolean
        get() = mutableMessage.value != null || pendingMessages.isNotEmpty()

    /**
     * Открыт ли единый интервал удержания времени: сообщение, банковская панель или
     * панель имущества.
     * Единственное определение инварианта «тикер на паузе компонента ⇔ есть удержание»:
     * отдельных флагов паузы и счётчиков нет, чтобы они не разошлись с состоянием
     * сообщений и панелей (design `add-bank-mechanics-ui` §3).
     */
    private val holdOpen: Boolean
        get() = messagesOpen || mutableBankPanel.value != null || mutableEstatePanel.value != null

    /** Намерение ручной паузы, зафиксированное при открытии первого удержания. */
    private var manualPauseIntent = false

    /** Текущее модальное сообщение; `null` — открытых сообщений нет. */
    val message: StateFlow<PartyMessage?> = mutableMessage.asStateFlow()

    /** Банковская панель; `null` — панель закрыта. */
    val bankPanel: StateFlow<BankPanelState?> = mutableBankPanel.asStateFlow()

    /**
     * Панель имущества; `null` — панель закрыта.
     *
     * Панель удерживает единый интервал паузы партии: пока она открыта, время стоит.
     * Намерение ручной паузы фиксируется при открытии панели и восстанавливается после
     * закрытия, поэтому [togglePause] внутри интервала меняет только намерение, а тикер
     * остаётся на паузе. Результат операции попадает в единую очередь сообщений
     * (месячные, годовые и операционные) и показывается через [message]: отдельного
     * канала, оверлея и паузы у операций нет; сообщение имеет приоритет ввода над
     * панелью (design `add-estate-trade-ui` §1, §4).
     */
    val estatePanel: StateFlow<EstatePanelState?> = mutableEstatePanel.asStateFlow()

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
     * Intent паузы. Вне удержаний переключает тикер между pause и resume; пока открыт
     * единый интервал удержания (сообщение или панель) — переключает только
     * намерение ручной паузы, тикер остаётся на паузе (время партии не движется, пока
     * открыто любое сообщение или панель).
     */
    fun togglePause() {
        if (holdOpen) {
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
     * Intent входа в банковскую панель. При открытом или ожидающем сообщении — no-op:
     * сообщение — приоритетная модальная сцена. При открытой панели имущества — no-op:
     * одновременно открыта не более одной панели. Иначе панель открывается в состоянии
     * по умолчанию и единый интервал удержания ставит тикер на паузу до появления панели.
     * Повторный вызов при открытой панели — no-op.
     */
    fun openBankPanel() {
        if (messagesOpen || mutableBankPanel.value != null || mutableEstatePanel.value != null) {
            return
        }

        openHold()
        mutableBankPanel.value = BankPanelState()
    }

    /**
     * Intent выхода из банковской панели. Закрывает панель; если других удержаний нет —
     * закрывает единый интервал и снимает паузу, когда ручного намерения не было.
     * При открытом сообщении удержание остаётся: сообщение продолжает показываться.
     */
    fun closeBankPanel() {
        if (mutableBankPanel.value == null) {
            return
        }

        mutableBankPanel.value = null
        if (!holdOpen) {
            closeHold()
        }
    }

    /**
     * Выбор операции панели: открывает шаг или заменяет уже открытый, сумма очищается.
     * Без открытой панели — no-op (design `polish-estate-bank-panels` §3).
     */
    fun selectBankOperation(kind: BankOperationKind) {
        val panel = mutableBankPanel.value ?: return
        mutableBankPanel.value = panel.copy(operation = kind, amount = "")
    }

    /**
     * Intent отмены шага банковской операции: операция и сумма очищаются, панель
     * остаётся открытой; движок не вызывается. Без открытого шага — no-op.
     */
    fun cancelBankStep() {
        val panel = mutableBankPanel.value ?: return
        if (panel.operation == null) {
            return
        }
        mutableBankPanel.value = panel.copy(operation = null, amount = "")
    }

    /** Ввод текста суммы; без открытой панели — no-op. */
    fun updateBankAmount(text: String) {
        val panel = mutableBankPanel.value ?: return
        mutableBankPanel.value = panel.copy(amount = text)
    }

    /**
     * Intent подтверждения банковской операции. Пока интент не построен
     * ([BankPanelState.toIntent] равен `null`: операция не выбрана или сумма не разобрана),
     * движок не вызывается, снапшот и очередь не меняются. Иначе движку передаётся интент
     * вклада или заёма с нормализованной суммой, результат встаёт в единую очередь
     * сообщений, шаг закрывается (операция и сумма очищаются), а панель остаётся открытой:
     * успех виден по обновлённым значениям снапшота
     * (design `polish-estate-bank-panels` §2–§3).
     */
    fun confirmBankOperation() {
        val panel = mutableBankPanel.value ?: return
        val operation = panel.toIntent() ?: return

        val result = engine.bank(operation)
        val message = when (result) {
            is BankOperationResult.Accepted -> BankOperationMessages.accepted(operation)
            is BankOperationResult.Rejected -> BankOperationMessages.rejected(result.reason)
        }

        mutableBankPanel.value = panel.copy(operation = null, amount = "")
        appendToQueue(listOf(message))
    }

    /**
     * Intent входа в панель имущества. No-op при открытом или ожидающем сообщении
     * (сообщение — приоритетная модальная сцена), при открытой банковской панели и при
     * уже открытой панели имущества: одновременно открыта не более одной панели. Иначе
     * панель открывается в состоянии по умолчанию (актив не выбран), а единый интервал
     * удержания ставит тикер на паузу до появления панели
     * (design `add-estate-trade-ui` §1).
     */
    fun openEstatePanel() {
        if (messagesOpen || mutableBankPanel.value != null || mutableEstatePanel.value != null) {
            return
        }

        openHold()
        mutableEstatePanel.value = EstatePanelState()
    }

    /**
     * Intent выхода из панели имущества. Закрывает панель; если других удержаний нет —
     * закрывает единый интервал и снимает паузу, когда ручного намерения не было.
     * При открытом сообщении удержание остаётся: сообщение продолжает показываться.
     */
    fun closeEstatePanel() {
        if (mutableEstatePanel.value == null) {
            return
        }

        mutableEstatePanel.value = null
        if (!holdOpen) {
            closeHold()
        }
    }

    /**
     * Выбор актива панели: открывает шаг продажи или заменяет уже открытый, количество
     * очищается. Без открытой панели — no-op (design `polish-estate-bank-panels` §3).
     */
    fun selectEstateAsset(asset: EstateAsset) {
        val panel = mutableEstatePanel.value ?: return
        mutableEstatePanel.value = panel.copy(asset = asset, amount = "")
    }

    /**
     * Intent отмены шага продажи: актив и количество очищаются, панель остаётся
     * открытой; движок не вызывается. Без открытого шага — no-op.
     */
    fun cancelEstateStep() {
        val panel = mutableEstatePanel.value ?: return
        if (panel.asset == null) {
            return
        }
        mutableEstatePanel.value = panel.copy(asset = null, amount = "")
    }

    /** Ввод количества запасов; без открытой панели — no-op. */
    fun updateEstateAmount(text: String) {
        val panel = mutableEstatePanel.value ?: return
        mutableEstatePanel.value = panel.copy(amount = text)
    }

    /**
     * Intent подтверждения операции с имуществом. Пока интент не построен
     * ([EstatePanelState.toIntent] равен `null`: шаг закрыт или количество запасного
     * актива не разобрано), движок не вызывается, снапшот и очередь не меняются. Иначе
     * движку передаётся интент продажи, сообщение результата строится из снапшота после
     * сделки и встаёт в единую очередь, шаг закрывается (актив и количество очищаются),
     * а панель остаётся открытой (design `polish-estate-bank-panels` §1, §3;
     * `add-estate-trade-ui` §4).
     */
    fun confirmEstateOperation() {
        val panel = mutableEstatePanel.value ?: return
        val intent = panel.toIntent() ?: return

        val result = engine.trade(intent)
        val message = when (result) {
            is EstateTradeResult.Accepted -> EstateOperationMessages.accepted(intent, state.value)
            is EstateTradeResult.Rejected -> EstateOperationMessages.rejected(intent, result.reason)
        }

        mutableEstatePanel.value = panel.copy(asset = null, amount = "")
        appendToQueue(listOf(message))
    }

    /**
     * Intent подтверждения текущего сообщения: открывает следующее из очереди, после
     * последнего — открытых сообщений не остаётся. Без открытого сообщения — no-op.
     * Интервал закрывается, только если после подтверждения не осталось других удержаний
     * (например, открытой банковской панели).
     */
    fun confirmCurrentMessage() {
        if (mutableMessage.value == null) {
            return
        }

        val next = pendingMessages.removeFirstOrNull()
        mutableMessage.value = next

        if (!holdOpen) {
            closeHold()
        }
    }

    /**
     * Месяц закрыт: ровно одно сообщение-отчёт из `payoutReport`; пустой или
     * полностью нулевой (округлённо) отчёт — молчание без очереди и паузы. Прежние
     * поля события не разворачиваются в отдельные сообщения: пункты не додумываются
     * из `taxes`/`bankUpdate` (spec `game/month-messages`, ADDED «Единственное
     * сообщение из payload закрытия месяца»).
     */
    private fun enqueueMonth(event: MonthClosed) {
        val message = PayoutReportMessages.from(event.payoutReport) ?: return
        appendToQueue(listOf(message))
    }

    /** `YearClosed` — ровно одно поздравление; payload года для текста не используется. */
    private fun enqueueYearGreeting() {
        appendToQueue(
            listOf(
                PartyMessage(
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
     * Единая точка наполнения очереди: месячные начисления, поздравление и результат
     * банковской или имущественной операции встают в один поток по порядку прибытия. Пауза ставится при
     * первом удержании, до показа первого сообщения; если интервал уже открыт (сообщением
     * или панелью), повторной паузы нет. Пустой список интервал не открывает: инвариант
     * «интервал открыт ⇔ есть удержание» держится и на этом входе.
     */
    private fun appendToQueue(messages: List<PartyMessage>) {
        if (messages.isEmpty()) {
            return
        }

        // Порядок «pause → сообщение»: первое сообщение открывается уже на паузе.
        if (!holdOpen) {
            openHold()
        }

        messages.forEach(pendingMessages::addLast)

        if (mutableMessage.value == null) {
            mutableMessage.value = pendingMessages.removeFirstOrNull()
        }
    }

    /** Открытие единого интервала удержания: пауза и запоминание ручного намерения. */
    private fun openHold() {
        manualPauseIntent = ticker.paused.value
        ticker.pause()
    }

    /** Закрытие единого интервала: снять паузу, если ручного намерения не было. */
    private fun closeHold() {
        if (!manualPauseIntent) {
            ticker.resume()
        }
        manualPauseIntent = false
    }
}
