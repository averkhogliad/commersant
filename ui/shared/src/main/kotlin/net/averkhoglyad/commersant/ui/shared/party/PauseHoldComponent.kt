package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.application.time.GameTicker

/**
 * Единый интервал удержания времени партии (ADR 0007 §3.5, ADR 0009 §3.3).
 *
 * Компонент фреймворк-нейтрален: знает только [GameTicker] и не зависит от Decompose.
 * Составной компонент партии после каждой мутации модальных сцен вызывает [reconcile]
 * с признаком «есть открытое или ожидающее сообщение либо открытая панель»; сам интервал
 * хранит единственные в модуле поля инварианта и не заводит отдельных флагов или
 * счётчиков удержаний.
 *
 * Пока интервал открыт, тикер на паузе, а [toggleManualIntent] переключает только
 * намерение ручной паузы. При закрытии интервала пауза снимается, если намерения не было;
 * намерение сбрасывается (design `refactor-party-machinery` D2).
 */
class PauseHoldComponent(private val ticker: GameTicker) {

    /** Интервал открыт: время партии стоит из-за модальной сцены. */
    val isOpen: Boolean
        get() = holdOpen

    /** Открыт ли интервал удержания. */
    private var holdOpen = false

    /** Намерение ручной паузы, зафиксированное при открытии интервала. */
    private var manualPauseIntent = false

    /**
     * Синхронизация интервала с состояниями сцен: [anySceneOpen] `true` открывает интервал
     * при первом удержании, `false` закрывает его, когда удержаний не осталось. Повторный
     * вызов с тем же состоянием — no-op.
     */
    fun reconcile(anySceneOpen: Boolean) {
        if (anySceneOpen) {
            openHold()
        } else {
            closeHold()
        }
    }

    /**
     * Переключение намерения ручной паузы внутри открытого интервала: тикер не трогается,
     * факт паузы применяется при закрытии интервала. Вне интервала — no-op.
     */
    fun toggleManualIntent() {
        if (!holdOpen) {
            return
        }
        manualPauseIntent = !manualPauseIntent
    }

    /** Открытие интервала при первом удержании: пауза и запоминание ручного намерения. */
    private fun openHold() {
        if (holdOpen) {
            return
        }
        holdOpen = true
        manualPauseIntent = ticker.paused.value
        ticker.pause()
    }

    /** Закрытие интервала: снять паузу, если ручного намерения не было. */
    private fun closeHold() {
        if (!holdOpen) {
            return
        }
        holdOpen = false
        if (!manualPauseIntent) {
            ticker.resume()
        }
        manualPauseIntent = false
    }
}
