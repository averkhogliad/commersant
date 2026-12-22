package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.YearGreeting

/**
 * Партия: живой движок, поток его полного снапшота и координация модальных сцен.
 *
 * Движок создаётся точкой сборки при подтверждении имени (design `add-game-time`
 * §«Сборка: движок рождается при переходе в партию»). Сцены разрезаны на компоненты
 * того же пакета (design `refactor-party-machinery` D3): очередь сообщений ведёт
 * [MessageCenter], банковскую панель — [BankPanelComponent], панель имущества —
 * [EstatePanelComponent], окно биржи — [ExchangePanelComponent], окно рынка —
 * [MarketPanelComponent], окно Секретаря — [SecretaryPanelComponent]. Координация
 * транслирует их intents, подписывается на события движка, применяет правила приоритета
 * (сообщение выше панелей, окна биржи, окна рынка и окна Секретаря, одновременно открыта
 * не более одной панели/окна) и синхронизирует единый интервал удержания
 * [PauseHoldComponent] после каждой мутации сцен.
 *
 * Подписка на [events] создаётся в [init] в переданном [scope]: `MonthClosed` кладёт
 * ровно одно сообщение-отчёт, собранное из payload, — пустой или полностью нулевой
 * отчёт не наполняет очередь и не открывает паузу; `YearClosed` — две сцены годовых
 * графиков из снимка (сначала нефть, затем земля) и затем одно поздравление с
 * баннером из контент-слоя общего UI-модуля; оба вида встают в одну очередь по порядку прибытия.
 * [message] отдаёт текущее сообщение единого типа [PartyMessage], [confirmCurrentMessage]
 * открывает следующее. Обработка события снапшот не меняет: [state] — единственный
 * источник истины. Жизнью подписки управляет точка сборки: scope партии отменяется
 * вместе с партией (design `add-month-events-ui` §«Потребитель событий в `PartyComponent`»).
 *
 * Ручная пауза: intent [togglePause] транслируется в [GameTicker.pause]/[GameTicker.resume];
 * факт паузы публикуется [paused] для индикации на верстке (design `add-gui-layout`
 * §«Клавиатурная карта»). Решения о движении времени остаются движку и тикеру.
 *
 * Пауза на время сообщений и панелей: интервал удержания ведёт [PauseHoldComponent] —
 * он открывается при первом удержании сцены и закрывается, когда удержаний не осталось;
 * в нём компонент ставит тикер на паузу и запоминает намерение ручной паузы. Пока
 * интервал открыт, [togglePause] переключает только это намерение, а тикер остаётся
 * на паузе. Интервал «сообщение, панель или окно» синхронизируется с состояниями сцен
 * после каждой мутации: он открывается при первом удержании и закрывается, когда
 * удержаний не осталось, с сохранением ручного намерения (design `add-month-events-ui`
 * §«Очередь сообщений и пауза», `add-bank-mechanics-ui` §1–§3).
 *
 * Приоритет модальных сцен: при открытом или ожидающем сообщении панели, окно биржи,
 * окно рынка и окно Секретаря не открываются; одновременно открыта не более одной
 * панели/окна; сообщение всегда показывается поверх панелей, окна биржи, окна рынка и
 * окна Секретаря (ADR 0009 §3.3, ADR 0010 §3, design `refactor-party-machinery` D3,
 * `add-secretary-ui` §«Компонент и GUI-хром», `add-exchange-ui` §«Компонент окна»,
 * `add-market-purchase-ui` §«Интеграция в движок партийного экрана»).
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

    /** Единственный держатель интервала удержания: поля инварианта живут в нём. */
    private val pauseHold = PauseHoldComponent(ticker)

    /** Единая очередь сообщений: текущее сообщение и ожидающие по прибытию. */
    private val messageCenter = MessageCenter()

    /** Банковская панель: шаг операции и вызов движка. */
    private val bankPanelComponent = BankPanelComponent(engine) { messages -> appendToQueue(messages) }

    /** Панель имущества: шаг продажи и торговая операция. */
    private val estatePanelComponent = EstatePanelComponent(engine) { messages -> appendToQueue(messages) }

    /** Окно биржи: вход/выход, проекция снимка, шаг покупки и результат сделки в очереди. */
    private val exchangePanelComponent = ExchangePanelComponent(
        snapshot = state,
        scope = scope,
        trade = engine::trade,
        enqueue = { messages -> appendToQueue(messages) },
    )

    /**
     * Окно рынка: вход/выход, проекция снимка, шаг-машина разделов, подтверждения и
     * страховки, единственный вызов движка по ответу страховочного шага и результат в
     * единой очереди сообщений.
     */
    private val marketPanelComponent = MarketPanelComponent(
        snapshot = state,
        scope = scope,
        trade = engine::trade,
        enqueue = { messages -> appendToQueue(messages) },
    )

    /** Текущее модальное сообщение; `null` — открытых сообщений нет. */
    val message: StateFlow<PartyMessage?> = messageCenter.message

    /** Банковская панель; `null` — панель закрыта. */
    val bankPanel: StateFlow<BankPanelState?> = bankPanelComponent.bankPanel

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
    val estatePanel: StateFlow<EstatePanelState?> = estatePanelComponent.estatePanel

    /**
     * Окно биржи (F3); `null` — окно закрыто.
     *
     * Открытое окно удерживает единый интервал паузы партии [pauseHold]: пока оно
     * открыто, время стоит, а намерение ручной паузы сохраняется после закрытия
     * (`game/exchange-ui` R1). Окно не открывается при другой панели/окне или
     * сообщении и не меняет снимок партии до подтверждения сделки (R2). Шаг покупки
     * нефти/земли ведёт сам компонент окна: подтверждение вызывает движок один раз
     * (`engine.trade(BuyStockAsset(asset, amount))`), результат встаёт в единую очередь
     * сообщений, отказ не меняет снимок, окно остаётся открытым (`game/exchange-ui`
     * «Шаг покупки», «Вызов сделки», «Сообщение результата сделки»).
     */
    val exchangePanel: StateFlow<ExchangePanelState?> = exchangePanelComponent.exchangePanel

    /**
     * Окно рынка (F2); `null` — окно закрыто.
     *
     * Открытое окно удерживает единый интервал паузы партии [pauseHold]: пока оно
     * открыто, время стоит, а намерение ручной паузы сохраняется после закрытия. Окно
     * не открывается при открытой банковской панели, панели имущества, окне биржи, окне
     * Секретаря или сообщении; банковская панель, панель имущества, окно биржи и окно
     * Секретаря не открываются при открытом окне рынка. Сообщение перехватывает ввод и
     * имеет приоритет над окном. Открытие и закрытие окна не меняют снимок партии;
     * шаг-машина разделов, подтверждения и страховки ведётся [MarketPanelComponent].
     * Ответ страховочного шага вызывает движок ровно один раз
     * (`engine.trade(BuyLevelAsset(key, insurance))`), результат встаёт в единую очередь
     * сообщений через [appendToQueue], закрывает шаги и оставляет окно открытым; отказ не
     * меняет снимок (`game/market-ui` «Страховка в операции покупки», «Сообщение
     * результата покупки»; design `refactor-level-asset-vo` §«Общий UI: рынок, имущество и
     * сообщения по ключу»).
     */
    val marketPanel: StateFlow<MarketPanelState?> = marketPanelComponent.marketPanel

    /**
     * Окно Секретаря: чистое окно снимка без шагов и операций. Держит тот же единый
     * интервал удержания [pauseHold]; при закрытии окна интервал остаётся открытым, если
     * другое удержание (сообщение, панель, окно биржи) ещё не закрыто, — предикат других
     * сцен передаётся координацией, а не дефолтом компонента (`game/secretary-ui` R10).
     */
    private val secretaryPanelComponent = SecretaryPanelComponent(
        snapshot = state,
        pauseHold = pauseHold,
        scope = scope,
        anyOtherSceneOpen = {
            messagesOpen ||
                bankPanel.value != null ||
                estatePanel.value != null ||
                exchangePanel.value != null ||
                marketPanel.value != null
        },
    )

    /**
     * Окно Секретаря; `null` — окно закрыто.
     *
     * Окно информационное: не имеет шагов и операций, не вызывает движок и не меняет
     * снимок, а только читает его (`game/secretary-ui` R6–R9, R10). Намерение ручной
     * паузы внутри открытого окна переключает общий [togglePause]; закрытие окна
     * возвращает фокус корню экрана (монтаж — GUI-адаптер).
     */
    val secretaryPanel: StateFlow<SecretaryPanelState?> = secretaryPanelComponent.secretaryPanel

    /** Открыто или ожидает ли сообщение: приоритетная модальная сцена. */
    private val messagesOpen: Boolean
        get() = messageCenter.isOpen

    /**
     * Открыта ли хотя бы одна модальная сцена: сообщение, банковская панель, панель
     * имущества, окно биржи, окно рынка или окно Секретаря. Значение вычисляется из
     * состояний сцен и передаётся [PauseHoldComponent.reconcile] после каждой мутации сцен; сам интервал
     * удержания и его поля принадлежат [PauseHoldComponent], координация лишь вызывает
     * синхронизацию — отдельных флагов паузы и счётчиков в ней нет
     * (design `add-bank-mechanics-ui` §3, `refactor-party-machinery` D2).
     */
    private val anySceneOpen: Boolean
        get() = messagesOpen ||
            bankPanel.value != null ||
            estatePanel.value != null ||
            exchangePanel.value != null ||
            marketPanel.value != null ||
            secretaryPanel.value != null

    init {
        scope.launch {
            events.collect { event ->
                when (event) {
                    is MonthClosed -> enqueueMonth(event)
                    is YearClosed -> enqueueYearClosed()
                }
            }
        }
    }

    /**
     * Intent паузы. Вне удержаний переключает тикер между pause и resume; пока открыт
     * единый интервал удержания (сообщение, панель, окно биржи, окно рынка или окно
     * Секретаря) — переключает только намерение ручной паузы, тикер остаётся на паузе
     * (время партии не движется, пока открыто любое сообщение или панель/окно).
     */
    fun togglePause() {
        if (pauseHold.isOpen) {
            pauseHold.toggleManualIntent()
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
     * сообщение — приоритетная модальная сцена. При открытой панели имущества, окне
     * биржи, окне рынка или окне Секретаря — no-op: одновременно открыта не более одной
     * панели/окна. Иначе панель открывается в состоянии по умолчанию и своим появлением
     * удерживает тикер на паузе. Повторный вызов при открытой панели — no-op.
     */
    fun openBankPanel() {
        if (messagesOpen ||
            bankPanel.value != null ||
            estatePanel.value != null ||
            exchangePanel.value != null ||
            marketPanel.value != null ||
            secretaryPanel.value != null
        ) {
            return
        }

        bankPanelComponent.openBankPanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Intent выхода из банковской панели. Закрывает панель; если других удержаний нет —
     * закрывает единый интервал и снимает паузу, когда ручного намерения не было.
     * При открытом сообщении удержание остаётся: сообщение продолжает показываться.
     */
    fun closeBankPanel() {
        if (bankPanel.value == null) {
            return
        }

        bankPanelComponent.closeBankPanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /** Трансляция выбора операции в компонент банковской панели. */
    fun selectBankOperation(kind: BankOperationKind) {
        bankPanelComponent.selectBankOperation(kind)
    }

    /** Трансляция отмены шага в компонент банковской панели. */
    fun cancelBankStep() {
        bankPanelComponent.cancelBankStep()
    }

    /** Трансляция ввода суммы в компонент банковской панели. */
    fun updateBankAmount(text: String) {
        bankPanelComponent.updateBankAmount(text)
    }

    /** Трансляция выбора срока операции в компонент банковской панели. */
    fun updateBankTerm(term: Int) {
        bankPanelComponent.updateBankTerm(term)
    }

    /** Трансляция шага контрола срока в компонент банковской панели. */
    fun stepBankTerm(delta: Int) {
        bankPanelComponent.stepBankTerm(delta)
    }

    /**
     * Трансляция подтверждения операции в компонент банковской панели: движок
     * вызывается только при построенном интенте, результат встаёт в единую очередь.
     */
    fun confirmBankOperation() {
        bankPanelComponent.confirmBankOperation()
    }

    /**
     * Intent входа в панель имущества. No-op при открытом или ожидающем сообщении
     * (сообщение — приоритетная модальная сцена), при открытой банковской панели, окне
     * биржи, окне рынка, окне Секретаря и при уже открытой панели имущества: одновременно
     * открыта не более одной панели/окна. Иначе панель открывается в состоянии по
     * умолчанию (актив не выбран) и своим появлением удерживает тикер на паузе (design
     * `add-estate-trade-ui` §1).
     */
    fun openEstatePanel() {
        if (messagesOpen ||
            bankPanel.value != null ||
            estatePanel.value != null ||
            exchangePanel.value != null ||
            marketPanel.value != null ||
            secretaryPanel.value != null
        ) {
            return
        }

        estatePanelComponent.openEstatePanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Intent выхода из панели имущества. Закрывает панель; если других удержаний нет —
     * закрывает единый интервал и снимает паузу, когда ручного намерения не было.
     * При открытом сообщении удержание остаётся: сообщение продолжает показываться.
     */
    fun closeEstatePanel() {
        if (estatePanel.value == null) {
            return
        }

        estatePanelComponent.closeEstatePanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /** Трансляция выбора актива в компонент панели имущества. */
    fun selectEstateAsset(asset: EstateAsset) {
        estatePanelComponent.selectEstateAsset(asset)
    }

    /** Трансляция отмены шага продажи в компонент панели имущества. */
    fun cancelEstateStep() {
        estatePanelComponent.cancelEstateStep()
    }

    /** Трансляция ввода количества в компонент панели имущества. */
    fun updateEstateAmount(text: String) {
        estatePanelComponent.updateEstateAmount(text)
    }

    /**
     * Трансляция подтверждения операции в компонент панели имущества: движок
     * вызывается только при построенном интенте, сообщение результата строится из
     * снапшота после сделки и встаёт в единую очередь.
     */
    fun confirmEstateOperation() {
        estatePanelComponent.confirmEstateOperation()
    }

    /**
     * Intent входа в окно биржи (F3 и кнопка «Биржа»). No-op при открытом или
     * ожидающем сообщении (сообщение — приоритетная модальная сцена), при открытой
     * банковской панели, панели имущества, окне рынка, окне Секретаря и при уже открытом
     * окне биржи: одновременно открыта не более одной панели/окна (`game/exchange-ui` R2).
     * Иначе окно открывается в состоянии по умолчанию и своим появлением удерживает
     * тикер на паузе.
     */
    fun openExchangePanel() {
        if (messagesOpen ||
            bankPanel.value != null ||
            estatePanel.value != null ||
            exchangePanel.value != null ||
            marketPanel.value != null ||
            secretaryPanel.value != null
        ) {
            return
        }

        exchangePanelComponent.openExchangePanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Intent выхода из окна биржи (Esc, «Закрыть»). Закрывает окно; если других
     * удержаний нет — закрывает единый интервал и снимает паузу, когда ручного
     * намерения не было. При открытом сообщении удержание остаётся: сообщение
     * перехватывает ввод и продолжает показываться, а время партии не возобновляется.
     */
    fun closeExchangePanel() {
        if (exchangePanel.value == null) {
            return
        }

        exchangePanelComponent.closeExchangePanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Трансляция выбора актива покупки: открывает или заменяет единственный шаг
     * покупки нефти/земли, количество очищается; без открытого окна — no-op.
     */
    fun selectExchangeAsset(asset: StockAsset) {
        exchangePanelComponent.selectExchangeAsset(asset)
    }

    /** Трансляция ввода количества в шаг покупки окна биржи. */
    fun updateExchangeAmount(text: String) {
        exchangePanelComponent.updateExchangeAmount(text)
    }

    /** Трансляция «Отмены» шага покупки: шаг закрыт, окно остаётся открытым. */
    fun cancelExchangeStep() {
        exchangePanelComponent.cancelExchangeStep()
    }

    /**
     * Трансляция подтверждения покупки: движок вызывается только при построенном
     * интенте, сообщение результата встаёт в единую очередь, окно остаётся открытым.
     */
    fun confirmExchangeOperation() {
        exchangePanelComponent.confirmExchangeOperation()
    }

    /**
     * Intent входа в окно Секретаря (F9 и кнопка «Секретарь»). No-op при открытом или
     * ожидающем сообщении (сообщение — приоритетная модальная сцена), при открытой
     * банковской панели, панели имущества, окне биржи, окне рынка и при уже открытом
     * окне: одновременно открыта не более одной панели/окна (`game/secretary-ui` R10,
     * `game/gui-layout` R11–R13). Иначе окно строится из текущего снимка и удерживает
     * тикер на паузе.
     */
    fun openSecretaryPanel() {
        if (messagesOpen ||
            bankPanel.value != null ||
            estatePanel.value != null ||
            exchangePanel.value != null ||
            marketPanel.value != null ||
            secretaryPanel.value != null
        ) {
            return
        }

        secretaryPanelComponent.openSecretaryPanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Intent выхода из окна Секретаря (Esc, «Закрыть»). Закрывает окно; если других
     * удержаний нет — закрывает единый интервал и снимает паузу, когда ручного
     * намерения не было. При открытом сообщении или другой сцене удержание остаётся:
     * приоритетная сцена продолжает показываться, а время партии не возобновляется.
     */
    fun closeSecretaryPanel() {
        if (secretaryPanel.value == null) {
            return
        }

        secretaryPanelComponent.closeSecretaryPanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Intent входа в окно рынка (F2 и кнопка «Рынок»). No-op при открытом или ожидающем
     * сообщении (сообщение — приоритетная модальная сцена), при открытой банковской
     * панели, панели имущества, окне биржи, окне Секретаря и при уже открытом окне рынка:
     * одновременно открыта не более одной панели/окна (`game/market-ui`, требования
     * «Вход в окно рынка и выход», «Эксклюзивность окна рынка и приоритет сообщения»).
     * Иначе окно открывается на разделах и своим появлением удерживает тикер на паузе;
     * снимок партии не меняется.
     */
    fun openMarketPanel() {
        if (messagesOpen ||
            bankPanel.value != null ||
            estatePanel.value != null ||
            exchangePanel.value != null ||
            marketPanel.value != null ||
            secretaryPanel.value != null
        ) {
            return
        }

        marketPanelComponent.openMarketPanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Intent выхода из окна рынка (кнопка «Закрыть», Esc на разделах). Закрывает окно в
     * любом состоянии и очищает открытый шаг; если других удержаний нет — закрывает
     * единый интервал и снимает паузу, когда ручного намерения не было. При открытом
     * сообщении удержание остаётся: сообщение перехватывает ввод и продолжает
     * показываться, а время партии не возобновляется.
     */
    fun closeMarketPanel() {
        if (marketPanel.value == null) {
            return
        }

        marketPanelComponent.closeMarketPanel()
        pauseHold.reconcile(anySceneOpen)
    }

    /**
     * Трансляция выбора предложения по ключу [key] на разделах: открывает шаг
     * подтверждения с активом, ключом и ценой выбранного предложения. При открытом шаге,
     * вне окна или для ключа, отсутствующего в предложениях снимка, — no-op (клавиши
     * выбора действуют только при отсутствии открытого шага); снимок не меняется.
     */
    fun selectMarketOffer(key: String) {
        marketPanelComponent.selectMarketOffer(key)
    }

    /**
     * Трансляция подтверждения текущего шага (Enter / «Подтвердить»): шаг подтверждения
     * переходит в страховочный шаг без вызова движка. На страховочном шаге подтверждение —
     * отказ от страховки: движку передаётся одна операция покупки без страховки, результат
     * встаёт в единую очередь, шаги закрываются, окно остаётся открытым. На разделах без
     * выбранного предложения — no-op, сделка не вызывается.
     */
    fun confirmMarketStep() {
        marketPanelComponent.confirmMarketStep()
    }

    /**
     * Трансляция ответа страховочного шага: `true` — «1 — да», `false` — отказ от
     * страховки. Действует только при открытом страховочном шаге; иначе — no-op. Ровно
     * один вызов движка `BuyLevelAsset(key, insured)`, сообщение результата в единой
     * очереди, шаги закрываются, окно остаётся открытым; при отказе движка снимок не
     * меняется.
     */
    fun answerMarketInsurance(insured: Boolean) {
        marketPanelComponent.answerMarketInsurance(insured)
    }

    /**
     * Трансляция отмены открытого шага (Esc на шаге / «Отмена»): окно остаётся открытым
     * на разделах, движок не вызывается. На разделах — no-op.
     */
    fun cancelMarketStep() {
        marketPanelComponent.cancelMarketStep()
    }

    /**
     * Intent подтверждения текущего сообщения: открывает следующее из очереди, после
     * последнего — открытых сообщений не остаётся. Без открытого сообщения — no-op.
     * Интервал закрывается, только если после подтверждения не осталось других удержаний
     * (например, открытой банковской панели, окна биржи, окна рынка или окна Секретаря).
     */
    fun confirmCurrentMessage() {
        if (message.value == null) {
            return
        }

        messageCenter.confirmCurrentMessage()
        pauseHold.reconcile(anySceneOpen)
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

    /**
     * `YearClosed` — две сцены годовых графиков из снимка (сначала нефть, затем
     * земля) и следом одно поздравление; payload года для текста не используется.
     * Сцены и поздравление встают одним списком в общую очередь: пауза открывается
     * до первой сцены и держится до закрытия поздравления.
     */
    private fun enqueueYearClosed() {
        appendToQueue(
            YearChartMessages.from(state.value) + PartyMessage(
                title = null,
                line = "",
                yearGreeting = YearGreetingBanner(
                    prefix = YearGreeting.BANNER_PREFIX,
                    suffix = YearGreeting.BANNER_SUFFIX,
                ),
            ),
        )
    }

    /**
     * Единая точка наполнения очереди: месячные начисления, поздравление и результат
     * банковской, имущественной операции или покупки в окне биржи встают в один поток
     * по порядку прибытия.
     * Пауза ставится при первом удержании, до показа первого сообщения: интервал
     * синхронизируется до того, как [MessageCenter.enqueue] выставит текущее сообщение;
     * если интервал уже открыт (сообщением или панелью), повторной паузы нет. Пустой
     * список интервал не открывает: инвариант «интервал открыт ⇔ есть удержание»
     * держится и на этом входе.
     */
    private fun appendToQueue(messages: List<PartyMessage>) {
        if (messages.isEmpty()) {
            return
        }

        // Порядок «pause → сообщение»: интервал открывается до показа первого сообщения.
        pauseHold.reconcile(anySceneOpen = true)
        messageCenter.enqueue(messages)
    }
}
