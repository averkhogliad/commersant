package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset

/**
 * Окно рынка партии (F2) — модальная сцена экрана партии (`game/market-ui`,
 * design `add-market-purchase-ui` §«Состав и сборка окна», §«Шаг-машина покупки и
 * страховки», §«Детерминированный показ на доме и в шагах», `refactor-party-machinery` D3).
 *
 * Компонент владеет состоянием окна и шагами: вход и выход с no-op правилами, проекция
 * разделов из полного снимка партии, выбор целевого уровня из разделов, переход
 * «подтверждение → страховка» по подтверждению, ответ страховочного шага, отмена шага и
 * запрет выбора уровня при открытом шаге. Проекция строится при открытии и пересобирается
 * на каждой публикации снимка с сохранением открытого шага: уровни 1..11 с ценами
 * `AssetPrices`, нулевая цена — прочерк и шаг не открывает, сломанная модель авто
 * помечена и остаётся выбираемой, текущие уровень/стоимость и признак страховки
 * (`carInsurance.insured` / `houseInsurance.insured`) актива проецируются из снимка,
 * шаг подтверждения показывает факты снимка отдельными строками ([MarketPanelContent]).
 * При повторном открытии окна проекция строится заново из актуального снимка. Снимок
 * компонент только читает.
 *
 * Ответ страховочного шага ([answerMarketInsurance]) собирает признак страховки и ровно
 * один раз вызывает [trade] с `BuyLevelAsset(asset, targetLevel, insurance)`; сообщение
 * результата строится [MarketOperationMessages] и передаётся в [enqueue] единой очереди.
 * Успех и отказ закрывают шаги возвратом к разделам, окно остаётся открытым; при отказе
 * снимок не меняется. Сумма премии не вычисляется и в сообщение не попадает. Тикером и
 * интервалом удержания компонент не управляет: приоритет сообщения, единственность
 * открытой панели/окна и паузу обеспечивает координация партии ([PartyComponent]).
 *
 * @param snapshot опубликованный поток полного снимка партии; компонент только читает его
 * @param scope scope подписки на публикации снимка (жизненный цикл — как у координации)
 * @param trade вызов движка для подтверждённого интента покупки; ровно один на ответ страховочного шага
 * @param enqueue вход единой очереди сообщений координации: сообщение результата встаёт в неё по прибытии
 */
class MarketPanelComponent(
    private val snapshot: StateFlow<GameSession>,
    scope: CoroutineScope,
    private val trade: (EstateTradeIntent) -> EstateTradeResult,
    private val enqueue: (List<PartyMessage>) -> Unit,
) {

    private val mutablePanel = MutableStateFlow<MarketPanelState?>(null)

    /** Окно рынка; `null` — окно закрыто. */
    val marketPanel: StateFlow<MarketPanelState?> = mutablePanel.asStateFlow()

    init {
        scope.launch {
            snapshot.collect { session ->
                val current = mutablePanel.value ?: return@collect
                mutablePanel.value = MarketPanelContent.state(session).copy(step = current.step)
            }
        }
    }

    /**
     * Открытие окна на разделах: состояние строится проекцией текущего снимка. Повторный
     * вызов при открытом окне — no-op.
     */
    fun openMarketPanel() {
        if (mutablePanel.value != null) {
            return
        }

        mutablePanel.value = MarketPanelContent.state(snapshot.value)
    }

    /**
     * Закрытие окна в любом состоянии: открытый шаг очищается вместе с окном. Повторный
     * вызов при закрытом окне — no-op.
     */
    fun closeMarketPanel() {
        if (mutablePanel.value == null) {
            return
        }

        mutablePanel.value = null
    }

    /**
     * Выбор целевого уровня [targetLevel] (1..11) актива [asset] на разделах открывает шаг
     * подтверждения. Клавиши выбора действуют только при отсутствии открытого шага: при
     * открытом шаге или вне окна — no-op. Уровень с нулевой ценой показан прочерком и шаг
     * не открывает; сломанная модель авто выбираема — отказ `BROKEN_CAR_MODEL` выносит
     * движок. Достаточность средств и доступность уровня не предугадываются: полномочие
     * остаётся движку.
     */
    fun selectMarketLevel(asset: LevelAsset, targetLevel: Int) {
        val panel = mutablePanel.value ?: return
        if (panel.hasOpenStep) {
            return
        }
        if (targetLevel !in MarketPanelState.LEVELS) {
            return
        }
        val level = panel.sections.section(asset).levels.firstOrNull { it.level == targetLevel }
            ?: return
        if (!level.selectable) {
            return
        }

        mutablePanel.value = panel.copy(
            step = MarketStep.Confirmation(asset = asset, targetLevel = targetLevel),
        )
    }

    /**
     * Подтверждение текущего шага (Enter / «Подтвердить»): шаг подтверждения переходит в
     * страховочный шаг, движок не вызывается. На страховочном шаге подтверждение — отказ
     * от страховки: движку передаётся одна операция покупки с `insurance = false`
     * ([answerMarketInsurance]); «1 — да» передаётся отдельным интентом
     * [answerMarketInsurance] с `insured = true`. На разделах без выбранного уровня —
     * no-op (сделка не вызывается).
     */
    fun confirmMarketStep() {
        val panel = mutablePanel.value ?: return
        when (val step = panel.step) {
            MarketStep.Sections -> return
            is MarketStep.Confirmation -> mutablePanel.value = panel.copy(
                step = MarketStep.Insurance(
                    asset = step.asset,
                    targetLevel = step.targetLevel,
                ),
            )
            is MarketStep.Insurance -> answerMarketInsurance(insured = false)
        }
    }

    /**
     * Ответ страховочного шага: `true` — «1 — да», `false` — отказ от страховки.
     * Действует только при открытом страховочном шаге; до открытия окна, на разделах и
     * на шаге подтверждения — no-op (движок не вызывается). Собирает признак страховки и
     * ровно один раз вызывает [trade] с `BuyLevelAsset(asset, targetLevel, insured)`.
     * Сообщение результата строится [MarketOperationMessages] и встаёт в единую очередь
     * через [enqueue]; успех и отказ закрывают шаги возвратом к разделам, окно остаётся
     * открытым. При успехе разделы пересобираются из нового снимка, включая признак
     * страховки текущего актива (`carInsurance.insured` / `houseInsurance.insured`); при
     * отказе снимок равен входному и признак не меняется. Сумма премии не вычисляется и
     * в сообщении не называется.
     */
    fun answerMarketInsurance(insured: Boolean) {
        val panel = mutablePanel.value ?: return
        val step = panel.step as? MarketStep.Insurance ?: return
        val intent = EstateTradeIntent.BuyLevelAsset(
            asset = step.asset,
            targetLevel = step.targetLevel,
            insurance = insured,
        )

        val result = trade(intent)
        val message = when (result) {
            is EstateTradeResult.Accepted -> MarketOperationMessages.accepted(intent, snapshot.value)
            is EstateTradeResult.Rejected -> MarketOperationMessages.rejected(result.reason)
        }

        mutablePanel.value = MarketPanelContent.state(snapshot.value)
        enqueue(listOf(message))
    }

    /**
     * Отмена открытого шага (Esc на шаге / «Отмена»): окно остаётся открытым на разделах,
     * движок не вызывается. На разделах — no-op: Esc на разделах закрывает окно отдельным
     * намерением выхода [closeMarketPanel].
     */
    fun cancelMarketStep() {
        val panel = mutablePanel.value ?: return
        if (!panel.hasOpenStep) {
            return
        }

        mutablePanel.value = panel.copy(step = MarketStep.Sections)
    }
}
