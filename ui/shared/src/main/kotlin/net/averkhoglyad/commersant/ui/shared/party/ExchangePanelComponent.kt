package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.StockAsset

/**
 * Окно биржи партии (F3) — модальная сцена экрана партии
 * (`game/exchange-ui`, design `add-exchange-ui` §«Компонент окна»,
 * `refactor-party-machinery` D3).
 *
 * Компонент владеет состоянием окна: вход и выход с no-op правилами, проекция снимка
 * партии — таблица истории (срез последних до 12 записей полных рядов) и информационная
 * строка текущей цены, шаг покупки нефти/земли (выбор актива, ввод количества, отмена,
 * подтверждение) и результат сделки в единой очереди сообщений. Проекция строится при
 * открытии и пересобирается на каждой публикации снимка; история между публикациями не
 * хранится, а выбранный шаг и введённое количество переживают публикацию снимка и
 * очищаются при закрытии окна.
 *
 * Подтверждение шага ([confirmExchangeOperation]) вызывает [trade] ровно один раз с
 * построенным интентом [ExchangePanelState.toIntent] (`BuyStockAsset`), закрывает шаг и
 * оставляет окно открытым; сообщение результата строится переиспользуемой фабрикой
 * [EstateOperationMessages] (успех — хром, отказ — канонический «Простите») и
 * передаётся в [enqueue]. Баланс и достаточность средств UI не проверяет: правила
 * сделки остаются движку. Тикером и интервалом удержания компонент не управляет:
 * приоритет сообщения, единственность открытой панели/окна и паузу обеспечивает
 * координация партии ([PartyComponent]).
 *
 * @param snapshot опубликованный поток полного снимка партии; компонент только читает его
 * @param scope scope подписки на публикации снимка (жизненный цикл — как у координации)
 * @param trade вызов движка для подтверждённого интента сделки; ровно один на подтверждение
 * @param enqueue вход единой очереди сообщений координации: сообщение результата
 * встаёт в неё по прибытии
 */
class ExchangePanelComponent(
    private val snapshot: StateFlow<GameSession>,
    scope: CoroutineScope,
    private val trade: (EstateTradeIntent) -> EstateTradeResult,
    private val enqueue: (List<PartyMessage>) -> Unit,
) {

    private val mutablePanel = MutableStateFlow<ExchangePanelState?>(null)

    /** Окно биржи; `null` — окно закрыто. */
    val exchangePanel: StateFlow<ExchangePanelState?> = mutablePanel.asStateFlow()

    init {
        scope.launch {
            snapshot.collect { session ->
                val current = mutablePanel.value ?: return@collect
                mutablePanel.value = project(session, current)
            }
        }
    }

    /**
     * Открытие окна: состояние строится проекцией текущего снимка. Повторный вызов при
     * открытом окне — no-op.
     */
    fun openExchangePanel() {
        if (mutablePanel.value != null) {
            return
        }

        mutablePanel.value = ExchangePanelContent.state(snapshot.value)
    }

    /** Закрытие окна: состояние очищается; повторный вызов при закрытом окне — no-op. */
    fun closeExchangePanel() {
        if (mutablePanel.value == null) {
            return
        }

        mutablePanel.value = null
    }

    /**
     * Действие «Купить» у [asset] (`StockAsset.OIL`/`StockAsset.LAND`): открывает
     * единственный шаг покупки или заменяет уже открытый, количество очищается. Без
     * открытого окна — no-op; снимок и очередь сообщений не меняются.
     */
    fun selectExchangeAsset(asset: StockAsset) {
        val panel = mutablePanel.value ?: return
        mutablePanel.value = panel.copy(purchaseAsset = asset, amount = "")
    }

    /**
     * Ввод количества открытого шага покупки; текст сохраняется как его ввёл игрок.
     * Без открытого окна или шага — no-op.
     */
    fun updateExchangeAmount(text: String) {
        val panel = mutablePanel.value ?: return
        if (panel.purchaseAsset == null) {
            return
        }
        mutablePanel.value = panel.copy(amount = text)
    }

    /**
     * «Отмена» шага покупки: шаг закрывается, количество очищается, окно остаётся
     * открытым; движок не вызывается, снимок и очередь сообщений не меняются. Без
     * открытого шага — no-op.
     */
    fun cancelExchangeStep() {
        val panel = mutablePanel.value ?: return
        if (panel.purchaseAsset == null) {
            return
        }
        mutablePanel.value = panel.copy(purchaseAsset = null, amount = "")
    }

    /**
     * «Подтвердить» покупку. Пока интент не построен ([ExchangePanelState.toIntent]
     * равен `null`: шаг закрыт или количество не разобрано), [trade] не вызывается,
     * состояние окна, снимок и очередь не меняются. Иначе выполняется ровно один вызов
     * [trade] с `BuyStockAsset(asset, amount)`; сообщение результата строится из
     * результата и снимка после сделки ([EstateOperationMessages]), встаёт в единую
     * очередь [enqueue], шаг закрывается, а окно остаётся открытым. Отказ движка не
     * меняет снимок.
     */
    fun confirmExchangeOperation() {
        val panel = mutablePanel.value ?: return
        val intent = panel.toIntent() ?: return

        val result = trade(intent)
        val message = when (result) {
            is EstateTradeResult.Accepted -> EstateOperationMessages.accepted(intent, snapshot.value)
            is EstateTradeResult.Rejected -> EstateOperationMessages.rejected(intent, result.reason)
        }

        mutablePanel.value = ExchangePanelContent.state(snapshot.value)
        enqueue(listOf(message))
    }

    /**
     * Проекция нового снимка с сохранением шага покупки: таблица истории и текущая цена
     * пересобираются из снимка, а выбранный актив и введённое количество принадлежат
     * открытому шагу и не теряются при публикации.
     */
    private fun project(session: GameSession, current: ExchangePanelState): ExchangePanelState =
        ExchangePanelContent.state(session).copy(
            purchaseAsset = current.purchaseAsset,
            amount = current.amount,
        )
}
