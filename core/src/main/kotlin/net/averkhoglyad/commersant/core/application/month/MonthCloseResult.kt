package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Результат заглушечного месячного расчёта: новый снимок и уведомление о закрытии месяца.
 *
 * Снимок уже содержит применённые начисления, проценты банка и новые цены; событие лишь
 * описывает переход. Источник истины — [session], событие — at-most-once уведомление
 * (`openspec/changes/add-month-events/specs/game/month/spec.md`).
 *
 * @property session снимок после месячного расчёта
 * @property event событие закрытия месяца с закрытым месяцем и payload
 */
data class MonthCloseResult(
    val session: GameSession,
    val event: MonthClosed,
)
