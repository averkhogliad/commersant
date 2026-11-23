package net.averkhoglyad.commersant.ui.shared.startup

import kotlinx.coroutines.flow.StateFlow
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.application.time.GameTicker
import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Состояние партии: живой движок и поток его полного снапшота.
 *
 * Движок создаётся точкой сборки при подтверждении имени (design `add-game-time`
 * §«Сборка: движок рождается при переходе в партию»).
 *
 * Ручная пауза: intent [togglePause] транслируется в [GameTicker.pause]/[GameTicker.resume];
 * факт паузы публикуется [paused] для индикации на верстке (design `add-gui-layout`
 * §«Клавиатурная карта»). Решения о движении времени остаются движку и тикеру.
 */
class PartyComponent(
    private val engine: GameEngine,
    private val ticker: GameTicker,
) {

    /** Наблюдаемое состояние партии: полный иммутабельный снапшот движка. */
    val state: StateFlow<GameSession> = engine.state

    /** Ручная пауза: источник правды — тикер, компонент не дублирует состояние. */
    val paused: StateFlow<Boolean> = ticker.paused

    /** Intent паузы: переключает тикер между pause и resume; факт читается из [paused]. */
    fun togglePause() {
        if (ticker.paused.value) {
            ticker.resume()
        } else {
            ticker.pause()
        }
    }
}
