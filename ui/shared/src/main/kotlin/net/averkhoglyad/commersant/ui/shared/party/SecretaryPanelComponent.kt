package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.averkhoglyad.commersant.core.domain.secretary.ObligationJournal
import net.averkhoglyad.commersant.core.domain.secretary.ObligationJournalProjection
import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Окно Секретаря партии — модальная сцена экрана партии без шагов и операций
 * (`game/secretary-ui` R6–R9; design `add-secretary-ui` §«Компонент и GUI-хром»,
 * `refactor-party-machinery` D3).
 *
 * Компонент владеет состоянием окна и его журналом: вход и выход с no-op правилами,
 * проекция журнала ядра из текущего снимка при открытии и на каждой публикации
 * снимка. Окно информационное: оно не вызывает движок, не меняет снимок, не запускает
 * событий и не заводит шагов или операций. Зависимость только от опубликованного
 * потока снимка [snapshot] делает запрет «окно не вызывает движок» структурным.
 *
 * Пауза: окно держит единый интервал удержания партии через [pauseHold]. При открытии
 * интервал открывается (первое удержание ставит тикер на паузу), при закрытии —
 * синхронизируется с [anyOtherSceneOpen]: если другого удержания (сообщение, панель)
 * не осталось, интервал закрывается и пауза снимается, если ручного намерения не было.
 * Намерение ручной паузы фиксируется [PauseHoldComponent] при открытии интервала и
 * восстанавливается после закрытия; [togglePause] внутри открытого окна переключает
 * только намерение, тикер остаётся на паузе. Вне окна паузу ведёт координация партии.
 *
 * Журнал не хранится между публикациями: на каждой публикации проекция строится
 * заново из нового снимка. Фокус окно не забирает — шагов и полей ввода у него нет;
 * закрытое состояние ([secretaryPanel] равен `null`) — сигнал GUI вернуть фокус корню
 * экрана (монтаж — задача GUI-адаптера).
 *
 * @param snapshot опубликованный поток полного снимка партии; компонент только читает его
 * @param pauseHold единый интервал удержания партии (владелец — координация партии)
 * @param scope scope подписки на публикации снимка (жизненный цикл — как у координации)
 * @param projectJournal чистая проекция журнала ядра; параметр существует для
 *   подстановки синтетической пустой проекции в сценарии «Пустой журнал»
 * @param anyOtherSceneOpen другие удержания партии (сообщение, панели); при закрытии
 *   окна интервал закрывается, только когда их не осталось
 */
class SecretaryPanelComponent(
    private val snapshot: StateFlow<GameSession>,
    private val pauseHold: PauseHoldComponent,
    scope: CoroutineScope,
    private val projectJournal: (GameSession) -> ObligationJournal = ObligationJournalProjection::project,
    private val anyOtherSceneOpen: () -> Boolean = { false },
) {

    private val mutablePanel = MutableStateFlow<SecretaryPanelState?>(null)

    /** Окно Секретаря; `null` — окно закрыто. */
    val secretaryPanel: StateFlow<SecretaryPanelState?> = mutablePanel.asStateFlow()

    init {
        scope.launch {
            snapshot.collect { session ->
                if (mutablePanel.value != null) {
                    mutablePanel.value = state(session)
                }
            }
        }
    }

    /**
     * Открытие окна: состояние строится из текущего снимка, открытый интервал ставит
     * время партии на паузу. Повторный вызов при открытом окне — no-op.
     */
    fun openSecretaryPanel() {
        if (mutablePanel.value != null) {
            return
        }

        mutablePanel.value = state(snapshot.value)
        pauseHold.reconcile(true)
    }

    /**
     * Закрытие окна; повторный вызов при закрытом окне — no-op. Интервал удержания
     * закрывается, только если других модальных сцен не осталось: при открытом
     * сообщении пауза сохраняется.
     */
    fun closeSecretaryPanel() {
        if (mutablePanel.value == null) {
            return
        }

        mutablePanel.value = null
        pauseHold.reconcile(anyOtherSceneOpen())
    }

    /**
     * Intent паузы из окна (Space): внутри открытого окна переключает только намерение
     * ручной паузы, тикер не трогается. При закрытом окне — no-op: паузу вне окна
     * ведёт координация партии.
     */
    fun togglePause() {
        if (mutablePanel.value == null) {
            return
        }

        pauseHold.toggleManualIntent()
    }

    /** Готовое состояние окна: сводка снимка и строки журнала из чистой проекции. */
    private fun state(session: GameSession): SecretaryPanelState =
        SecretaryPanelContent.state(journal = projectJournal(session), session = session)
}
