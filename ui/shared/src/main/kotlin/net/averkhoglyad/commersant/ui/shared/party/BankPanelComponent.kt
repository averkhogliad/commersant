package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.BankOperationResult

/**
 * Банковская панель партии — модальная сцена экрана партии (ADR 0009 §3.1–§3.2,
 * ADR 0010 §3.3, design `refactor-party-machinery` D3).
 *
 * Компонент владеет состоянием панели и шагом операции: открытие и закрытие панели,
 * выбор операции, ввод суммы, отмена шага и подтверждение. Подтверждение вызывает
 * движок ([GameEngine.bank]) только при построенном интенте [BankPanelState.toIntent]
 * и передаёт сообщение результата в общую очередь через [enqueue]; шаг закрывается,
 * панель остаётся открытой. Тикером и интервалом удержания компонент не управляет:
 * приоритет сообщения, единственность открытой панели и паузу обеспечивает
 * координация партии.
 *
 * @param engine движок партии — единственный источник изменения снапшота
 * @param enqueue вход единой очереди сообщений координации: сообщение результата
 * встаёт в неё по прибытии
 */
class BankPanelComponent(
    private val engine: GameEngine,
    private val enqueue: (List<PartyMessage>) -> Unit,
) {

    private val mutablePanel = MutableStateFlow<BankPanelState?>(null)

    /** Банковская панель; `null` — панель закрыта. */
    val bankPanel: StateFlow<BankPanelState?> = mutablePanel.asStateFlow()

    /**
     * Открытие панели в состоянии по умолчанию (операция не выбрана, сумма пуста).
     * Повторный вызов при открытой панели — no-op.
     */
    fun openBankPanel() {
        if (mutablePanel.value != null) {
            return
        }

        mutablePanel.value = BankPanelState()
    }

    /** Закрытие панели; повторный вызов при закрытой панели — no-op. */
    fun closeBankPanel() {
        if (mutablePanel.value == null) {
            return
        }

        mutablePanel.value = null
    }

    /**
     * Выбор операции панели: открывает шаг или заменяет уже открытый, сумма очищается.
     * Без открытой панели — no-op (design `polish-estate-bank-panels` §3).
     */
    fun selectBankOperation(kind: BankOperationKind) {
        val panel = mutablePanel.value ?: return
        mutablePanel.value = panel.copy(operation = kind, amount = "")
    }

    /** Ввод текста суммы; без открытой панели — no-op. */
    fun updateBankAmount(text: String) {
        val panel = mutablePanel.value ?: return
        mutablePanel.value = panel.copy(amount = text)
    }

    /**
     * Intent отмены шага банковской операции: операция и сумма очищаются, панель
     * остаётся открытой; движок не вызывается. Без открытого шага — no-op.
     */
    fun cancelBankStep() {
        val panel = mutablePanel.value ?: return
        if (panel.operation == null) {
            return
        }
        mutablePanel.value = panel.copy(operation = null, amount = "")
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
        val panel = mutablePanel.value ?: return
        val operation = panel.toIntent() ?: return

        val result = engine.bank(operation)
        val message = when (result) {
            is BankOperationResult.Accepted -> BankOperationMessages.accepted(operation)
            is BankOperationResult.Rejected -> BankOperationMessages.rejected(result.reason)
        }

        mutablePanel.value = panel.copy(operation = null, amount = "")
        enqueue(listOf(message))
    }
}
