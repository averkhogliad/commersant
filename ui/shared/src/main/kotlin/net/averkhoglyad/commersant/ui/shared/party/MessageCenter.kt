package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Единая очередь сообщений партии (ADR 0007 §3.5, ADR 0009 §3.4).
 *
 * Компонент владеет только очередью: текущим сообщением [message] и ожидающими
 * сообщениями по порядку прибытия. Тикер, движок и интервал удержания ему неизвестны:
 * паузу синхронизирует координация партии через `PauseHoldComponent`
 * (design `refactor-party-machinery` D3).
 */
class MessageCenter {

    private val mutableMessage = MutableStateFlow<PartyMessage?>(null)

    /** Очередь сообщений, ожидающих подтверждения; первым показывается её начало. */
    private val pendingMessages = ArrayDeque<PartyMessage>()

    /** Текущее модальное сообщение; `null` — открытых сообщений нет. */
    val message: StateFlow<PartyMessage?> = mutableMessage.asStateFlow()

    /**
     * Есть открытое или ожидающее сообщение: сообщение — приоритетная модальная сцена.
     * Признак используется координацией для правил приоритета и синхронизации интервала
     * удержания; собственных флагов паузы у очереди нет.
     */
    val isOpen: Boolean
        get() = mutableMessage.value != null || pendingMessages.isNotEmpty()

    /**
     * Наполнение очереди по прибытию: [messages] встают в конец, текущим становится
     * первое сообщение, если открытого нет. Пустой вход — no-op: интервал удержания он
     * не открывает и текущее сообщение не меняет.
     */
    fun enqueue(messages: List<PartyMessage>) {
        if (messages.isEmpty()) {
            return
        }

        messages.forEach(pendingMessages::addLast)

        if (mutableMessage.value == null) {
            mutableMessage.value = pendingMessages.removeFirstOrNull()
        }
    }

    /**
     * Подтверждение текущего сообщения: открывает следующее из очереди, после
     * последнего — открытых сообщений не остаётся. Без открытого сообщения — no-op.
     */
    fun confirmCurrentMessage() {
        if (mutableMessage.value == null) {
            return
        }

        mutableMessage.value = pendingMessages.removeFirstOrNull()
    }
}
