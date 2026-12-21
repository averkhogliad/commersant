package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult

/**
 * Панель имущества партии — модальная сцена экрана партии (ADR 0010 §3.2, §3.4,
 * design `refactor-party-machinery` D3).
 *
 * Компонент владеет состоянием панели и шагом продажи: открытие и закрытие панели,
 * выбор актива, ввод количества, отмена шага и подтверждение. Подтверждение вызывает
 * движок ([GameEngine.trade]) только при построенном интенте [EstatePanelState.toIntent];
 * сообщение результата строится из снапшота после сделки и передаётся в общую очередь
 * через [enqueue], шаг закрывается, панель остаётся открытой. Тикером и интервалом
 * удержания компонент не управляет: приоритет сообщения, единственность открытой панели
 * и паузу обеспечивает координация партии.
 *
 * @param engine движок партии — единственный источник снапшота и торговой операции
 * @param enqueue вход единой очереди сообщений координации: сообщение результата
 * встаёт в неё по прибытии
 */
class EstatePanelComponent(
    private val engine: GameEngine,
    private val enqueue: (List<PartyMessage>) -> Unit,
) {

    private val mutablePanel = MutableStateFlow<EstatePanelState?>(null)

    /** Панель имущества; `null` — панель закрыта. */
    val estatePanel: StateFlow<EstatePanelState?> = mutablePanel.asStateFlow()

    /**
     * Открытие панели в состоянии по умолчанию (актив не выбран, количество пусто).
     * Повторный вызов при открытой панели — no-op.
     */
    fun openEstatePanel() {
        if (mutablePanel.value != null) {
            return
        }

        mutablePanel.value = EstatePanelState()
    }

    /** Закрытие панели; повторный вызов при закрытой панели — no-op. */
    fun closeEstatePanel() {
        if (mutablePanel.value == null) {
            return
        }

        mutablePanel.value = null
    }

    /**
     * Выбор актива панели: открывает шаг продажи или заменяет уже открытый, количество
     * очищается. Без открытой панели — no-op (design `polish-estate-bank-panels` §3).
     */
    fun selectEstateAsset(asset: EstateAsset) {
        val panel = mutablePanel.value ?: return
        mutablePanel.value = panel.copy(asset = asset, amount = "")
    }

    /** Ввод количества запасов; без открытой панели — no-op. */
    fun updateEstateAmount(text: String) {
        val panel = mutablePanel.value ?: return
        mutablePanel.value = panel.copy(amount = text)
    }

    /**
     * Intent отмены шага продажи: актив и количество очищаются, панель остаётся
     * открытой; движок не вызывается. Без открытого шага — no-op.
     */
    fun cancelEstateStep() {
        val panel = mutablePanel.value ?: return
        if (panel.asset == null) {
            return
        }
        mutablePanel.value = panel.copy(asset = null, amount = "")
    }

    /**
     * Intent подтверждения операции с имуществом. Пока интент не построен
     * ([EstatePanelState.toIntent] равен `null`: шаг закрыт или количество запасного
     * актива не разобрано), движок не вызывается, снапшот и очередь не меняются. Иначе
     * перед вызовом движка запоминается ключ продаваемого актива из текущего снимка,
     * движку передаётся интент продажи, сообщение результата строится из снапшота после
     * сделки и встаёт в единую очередь, шаг закрывается (актив и количество очищаются),
     * а панель остаётся открытой (design `polish-estate-bank-panels` §1, §3;
     * `refactor-level-asset-vo` §«Общий UI: рынок, имущество и сообщения по ключу»).
     */
    fun confirmEstateOperation() {
        val panel = mutablePanel.value ?: return
        val intent = panel.toIntent() ?: return

        val soldKey = soldAssetKey(panel)
        val result = engine.trade(intent)
        val message = when (result) {
            is EstateTradeResult.Accepted ->
                EstateOperationMessages.accepted(intent, engine.state.value, soldKey)
            is EstateTradeResult.Rejected ->
                EstateOperationMessages.rejected(intent, result.reason)
        }

        mutablePanel.value = panel.copy(asset = null, amount = "")
        enqueue(listOf(message))
    }

    /**
     * Ключ продаваемого актива из снимка до сделки; `null` — шаг не открыт или выбран
     * запасной актив. Ключ запоминается до `trade`, потому что успешная продажа очищает
     * ключ в новом снимке.
     */
    private fun soldAssetKey(panel: EstatePanelState): String? =
        when (panel.asset) {
            EstateAsset.CAR -> engine.state.value.estate.car.key
            EstateAsset.HOUSE -> engine.state.value.estate.house.key
            EstateAsset.OIL,
            EstateAsset.LAND,
            null,
            -> null
        }
}
