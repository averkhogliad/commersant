package net.averkhoglyad.commersant.ui.gui.startup

import kotlinx.coroutines.flow.StateFlow
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Состояние партии: живой движок и поток его полного снапшота.
 *
 * Движок создаётся точкой сборки при подтверждении имени (design `add-game-time`
 * §«Сборка: движок рождается при переходе в партию»).
 */
class PartyComponent(
    private val engine: GameEngine,
) {

    /** Наблюдаемое состояние партии: полный иммутабельный снапшот движка. */
    val state: StateFlow<GameSession> = engine.state
}
